//! Shared Stremio-compatible discovery. The host owns configuration and authorization.
pub mod addon;

use serde::{Deserialize, Serialize};

/// Safe to report to the viewer. Never includes provider URLs or private config.
#[derive(Clone, Debug, Serialize)]
pub struct Error {
    pub code: &'static str,
    pub message: &'static str,
}

impl Error {
    fn new(code: &'static str, message: &'static str) -> Self {
        Self { code, message }
    }
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
pub struct Addon {
    pub name: String,
    pub url: String,
    pub config: Option<String>,
}

#[derive(Serialize)]
pub struct ProviderStatus {
    pub id: String,
    pub count: usize,
    pub error: Option<Error>,
}

#[derive(Default)]
pub struct Discovery {
    pub candidates: Vec<addon::Candidate>,
    pub providers: Vec<ProviderStatus>,
}

pub fn configuration_error() -> Error {
    Error::new("source_config", "إعداد مزوّدي التورنت غير صالح.")
}

pub fn addons(value: &str) -> Result<Vec<Addon>, Error> {
    if value.trim().is_empty() {
        return Ok(Vec::new());
    }
    if value.len() > 16 * 1024 {
        return Err(configuration_error());
    }
    let addons: Vec<Addon> = serde_json::from_str(value).map_err(|_| configuration_error())?;
    if addons.len() > 2 {
        return Err(configuration_error());
    }
    let mut names = std::collections::BTreeSet::new();
    for addon in &addons {
        let name = &addon.name;
        if !valid_name(name) || !names.insert(name.to_lowercase()) {
            return Err(configuration_error());
        }
    }
    Ok(addons)
}

pub fn valid_name(name: &str) -> bool {
    !name.is_empty()
        && name.len() <= 40
        && name.trim() == name
        && name.chars().any(char::is_alphanumeric)
        && name
            .chars()
            .all(|character| character.is_alphanumeric() || matches!(character, ' ' | '-' | '_'))
}

pub fn endpoint(value: &str) -> Result<url::Url, Error> {
    addon::addon_url(value)
}

async fn search_one(input: addon::Search, addon: Addon) -> Discovery {
    let (candidates, error) =
        match addon::search_addon(input, &addon.url, addon.config.as_deref(), &addon.name).await {
            Ok(candidates) => (candidates, None),
            Err(error) => (Vec::new(), Some(error)),
        };
    Discovery {
        providers: vec![ProviderStatus {
            id: addon.name,
            count: candidates.len(),
            error,
        }],
        candidates,
    }
}

/// Local configuration only; does not assert provider reachability or available peers.
pub fn has_configured_addon(configuration: &str) -> bool {
    addons(configuration).is_ok_and(|entries| {
        entries
            .iter()
            .any(|entry| addon::addon_url(&entry.url).is_ok())
    })
}

pub async fn search(input: addon::Search, configuration: &str) -> Result<Discovery, Error> {
    let mut addons = addons(configuration)?.into_iter();
    let Some(first) = addons.next() else {
        return Err(Error::new("source_unconfigured", "لم يُضبط أي مزوّد تورنت."));
    };
    let Some(second) = addons.next() else {
        return Ok(search_one(input, first).await);
    };
    let (mut first, second) =
        tokio::join!(search_one(input.clone(), first), search_one(input, second));
    first.candidates.extend(second.candidates);
    first.providers.extend(second.providers);
    Ok(first)
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::{
        io::{AsyncReadExt, AsyncWriteExt},
        net::TcpListener,
        time::{Duration, timeout},
    };

    fn episode() -> addon::Search {
        addon::Search {
            imdb_id: "tt1234567".into(),
            kind: addon::Kind::Series,
            season: Some(2),
            episode: Some(3),
        }
    }

    async fn fixture(response: String) -> (String, tokio::task::JoinHandle<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let config = serde_json::json!([{
            "name": "Fixture",
            "url": format!("http://{}/manifest.json", listener.local_addr().unwrap()),
            "config": "fixture/scope",
        }]);
        let task = tokio::spawn(async move {
            let (mut socket, _) = timeout(Duration::from_secs(3), listener.accept())
                .await
                .unwrap()
                .unwrap();
            let mut request = Vec::new();
            while !request.ends_with(b"\r\n\r\n") {
                assert!(request.len() < 4096);
                request.push(socket.read_u8().await.unwrap());
            }
            socket.write_all(response.as_bytes()).await.unwrap();
            String::from_utf8(request).unwrap()
        });
        (config.to_string(), task)
    }

    #[tokio::test]
    async fn configured_lookup_requests_the_exact_episode_and_keeps_engine_input_private() {
        let body = serde_json::json!({"streams": [
            {"infoHash": "a".repeat(64), "fileIdx": 3},
            {"url": "https://example.invalid/private-source"}
        ]});
        let (config, request) = fixture(format!(
            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
            body.to_string().len()
        ))
        .await;
        let result = search(episode(), &config).await.unwrap();
        assert!(
            request
                .await
                .unwrap()
                .starts_with("GET /fixture%2Fscope/stream/series/tt1234567:2:3.json HTTP/1.1\r\n")
        );
        assert_eq!(result.providers[0].count, 2);
        assert_eq!(result.candidates[0].file_index, Some(3));
        assert_eq!(
            url::Url::parse(&result.candidates[0].magnet().unwrap())
                .unwrap()
                .query_pairs()
                .next()
                .unwrap(),
            (
                "xt".into(),
                format!("urn:btmh:1220{}", "a".repeat(64)).into()
            )
        );
        assert!(result.candidates[1].magnet().is_none());
        let summaries: Vec<_> = result
            .candidates
            .iter()
            .map(addon::Candidate::summary)
            .collect();
        let json = serde_json::to_string(&summaries).unwrap();
        for secret in ["infoHash", "private-source", "fixture/scope"] {
            assert!(!json.contains(secret));
        }
    }

    #[tokio::test]
    async fn rejects_redirects_and_oversized_provider_responses_without_echoing_urls() {
        let redirect = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let target = format!("http://{}/private-redirect", redirect.local_addr().unwrap());
        let observer = tokio::spawn(async move {
            if let Ok(Ok((mut socket, _))) =
                timeout(Duration::from_secs(2), redirect.accept()).await
            {
                let _ = socket.shutdown().await;
                true
            } else {
                false
            }
        });
        for (response, code) in [
            (
                format!(
                    "HTTP/1.1 302 Found\r\nLocation: {target}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                ),
                "source_unavailable",
            ),
            (
                "HTTP/1.1 200 OK\r\nContent-Length: 2097153\r\nConnection: close\r\n\r\n".into(),
                "source_response",
            ),
        ] {
            let (config, request) = fixture(response).await;
            let result = search(episode(), &config).await.unwrap();
            request.await.unwrap();
            assert!(result.candidates.is_empty());
            assert_eq!(result.providers[0].error.as_ref().unwrap().code, code);
            assert!(
                !serde_json::to_string(&result.providers)
                    .unwrap()
                    .contains("private-redirect")
            );
        }
        assert!(!observer.await.unwrap(), "provider redirect was followed");
    }

    #[test]
    fn capability_requires_a_valid_endpoint_not_a_network_probe() {
        assert!(!has_configured_addon(""));
        assert!(!has_configured_addon("[]"));
        assert!(!has_configured_addon("malformed"));
        assert!(!has_configured_addon(
            r#"[{"name":"Provider","url":"http://example.invalid"}]"#
        ));
        assert!(has_configured_addon(
            r#"[{"name":"Provider","url":"https://example.invalid"}]"#
        ));
    }

    #[test]
    fn addon_configuration_accepts_zero_one_or_two_named_endpoints() {
        assert!(addons("").unwrap().is_empty());
        assert!(addons("[]").unwrap().is_empty());
        let one = addons(r#"[{"name":"One","url":"https://one.example"}]"#).unwrap();
        assert!(one[0].config.is_none());
        let two = addons(
            r#"[{"name":"One","url":"https://one.example"},{"name":"Two","url":"https://two.example","config":"private-fixture"}]"#,
        )
        .unwrap();
        assert_eq!(two.len(), 2);
        assert_eq!(two[1].config.as_deref(), Some("private-fixture"));
    }

    #[test]
    fn configuration_rejects_duplicates_urls_as_names_and_oversized_lists() {
        for input in [
            r#"[{"name":"One","url":"https://one.example"},{"name":"one","url":"https://two.example"}]"#,
            r#"[{"name":"https://one.example/token","url":"https://one.example"}]"#,
            r#"[{"name":"One","url":"https://one.example"},{"name":"Two","url":"https://two.example"},{"name":"Three","url":"https://three.example"}]"#,
        ] {
            let result = addons(input);
            assert!(result.is_err());
        }
    }
}
