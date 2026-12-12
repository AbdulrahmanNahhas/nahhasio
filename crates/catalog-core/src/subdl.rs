use crate::opensubtitles::{Error, LIMIT, Search, validate_subtitle};
use reqwest::{Client, Response, StatusCode};
use serde_json::{Value, json};
use std::collections::BTreeSet;
use std::time::Duration;
use tokio::sync::OnceCell;

const API: &str = "https://api.subdl.com/api/v1/subtitles";
const DOWNLOAD: &str = "https://dl.subdl.com/subtitle";

#[derive(Default)]
pub struct Service {
    client: OnceCell<Client>,
}

fn invalid() -> Error {
    Error::new("bad_request", "طلب ترجمة غير صالح.")
}

fn unavailable() -> Error {
    Error::new("subtitle_disconnected", "SubDL غير متاح لهذا الحساب الآن.")
}

fn key(account: &str) -> Option<String> {
    let owner = std::env::var("NAHHASIO_SUBDL_ACCOUNT_ID").ok()?;
    if !owner.eq_ignore_ascii_case(account) {
        return None;
    }
    let value = std::env::var("NAHHASIO_SUBDL_API_KEY").ok()?;
    let value = value.trim();
    (!value.is_empty() && value.len() <= 256 && value.bytes().all(|b| b.is_ascii_graphic()))
        .then(|| value.to_owned())
}

async fn bounded(mut response: Response) -> Result<Vec<u8>, Error> {
    if response.status() == StatusCode::TOO_MANY_REQUESTS {
        return Err(Error::new(
            "subtitle_quota",
            "بلغت حصة طلبات SubDL أو تنزيلاته.",
        ));
    }
    if !response.status().is_success()
        || response
            .content_length()
            .is_some_and(|size| size > LIMIT as u64)
    {
        return Err(unavailable());
    }
    let mut bytes = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(|_| unavailable())? {
        if chunk.len() > LIMIT - bytes.len() {
            return Err(unavailable());
        }
        bytes.extend_from_slice(&chunk);
    }
    Ok(bytes)
}

impl Service {
    async fn client(&self) -> Result<&Client, Error> {
        self.client
            .get_or_try_init(|| async {
                Client::builder()
                    .https_only(true)
                    .redirect(reqwest::redirect::Policy::none())
                    .timeout(Duration::from_secs(22))
                    .build()
                    .map_err(|_| unavailable())
            })
            .await
    }

    pub async fn search(&self, account: &str, search: Search) -> Result<Value, Error> {
        let api_key = key(account).ok_or_else(unavailable)?;
        let language = match search.language.as_str() {
            "ar" => "AR",
            "en" => "EN",
            "fr" => "FR",
            "es" => "ES",
            _ => return Err(invalid()),
        };
        let term = search.query.trim();
        if term.is_empty()
            || term.chars().count() > 200
            || search.page != 1
            || search.season.is_some_and(|season| season > 1000)
            || search.episode.is_some_and(|episode| episode > 10000)
            || search
                .year
                .is_some_and(|year| !(1880..=2200).contains(&year))
            || search
                .tmdb_id
                .is_some_and(|id| id == 0 || id > i32::MAX as u64)
        {
            return Err(invalid());
        }
        let mut params = vec![
            ("api_key", api_key),
            ("languages", language.to_owned()),
            ("unpack", "1".into()),
            ("subs_per_page", "20".into()),
            ("client", "custom_integration".into()),
        ];
        if let Some(imdb) = &search.imdb_id {
            let digits = imdb.strip_prefix("tt").unwrap_or(imdb);
            if digits.is_empty() || digits.len() > 12 || !digits.bytes().all(|b| b.is_ascii_digit())
            {
                return Err(invalid());
            }
            params.push(("imdb_id", format!("tt{digits}")));
        } else if let Some(tmdb) = search.tmdb_id {
            params.push(("tmdb_id", tmdb.to_string()));
        } else {
            params.push(("film_name", term.to_owned()));
        }
        if search.season.is_some() || search.episode.is_some() {
            params.push(("type", "tv".into()));
        }
        for (name, value) in [
            ("year", search.year),
            ("season_number", search.season),
            ("episode_number", search.episode),
        ] {
            if let Some(value) = value {
                params.push((name, value.to_string()));
            }
        }
        let reply = self
            .client()
            .await?
            .get(API)
            .query(&params)
            .send()
            .await
            .map_err(|_| unavailable())?;
        let data = serde_json::from_slice(&bounded(reply).await?).map_err(|_| unavailable())?;
        project(&data, &search)
    }

    pub async fn download(
        &self,
        account: &str,
        release: &str,
        file: &str,
    ) -> Result<Vec<u8>, Error> {
        if key(account).is_none() {
            return Err(unavailable());
        }
        if !valid_id(release) || !valid_id(file) {
            return Err(invalid());
        }
        // Public raw-file links are fixed to the provider's documented download origin.
        // Never follow a result-provided URL or forward the account key to the file host.
        let response = self
            .client()
            .await?
            .get(format!("{DOWNLOAD}/{release}/{file}"))
            .send()
            .await
            .map_err(|_| unavailable())?;
        let bytes = bounded(response).await?;
        validate_subtitle(&bytes)?;
        Ok(bytes)
    }
}

fn number(value: &Value) -> Option<u64> {
    value.as_u64().or_else(|| value.as_str()?.parse().ok())
}

fn valid_id(id: &str) -> bool {
    (1..=96).contains(&id.len())
        && id
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'_'))
}

fn file_ids(file: &Value) -> Option<(&str, &str)> {
    let url = file["url"].as_str()?;
    let path = url
        .strip_prefix("/subtitle/")
        .or_else(|| url.strip_prefix("https://dl.subdl.com/subtitle/"))?;
    let (release, id) = path.split_once('/')?;
    (valid_id(release) && valid_id(id) && file["file_n_id"].as_str() == Some(id))
        .then_some((release, id))
}

fn text<'a>(value: &'a Value) -> impl Iterator<Item = char> + 'a {
    value.as_str().unwrap_or("").trim().chars().take(200)
}

fn project(data: &Value, search: &Search) -> Result<Value, Error> {
    if data["status"].as_bool() != Some(true) {
        return Err(unavailable());
    }
    let rows = data["subtitles"].as_array().ok_or_else(unavailable)?;
    let mut items = Vec::new();
    let mut seen = BTreeSet::new();
    for row in rows.iter().take(20) {
        for file in row["unpack_files"]
            .as_array()
            .into_iter()
            .flatten()
            .take(100)
        {
            let Some((release, id)) = file_ids(file) else {
                continue;
            };
            if !file["format"]
                .as_str()
                .is_some_and(|ext| ext.eq_ignore_ascii_case("srt"))
                || search
                    .season
                    .is_some_and(|value| number(&file["season"]) != Some(value.into()))
                || search
                    .episode
                    .is_some_and(|value| number(&file["episode"]) != Some(value.into()))
                || !file["language"]
                    .as_str()
                    .is_some_and(|lang| lang.eq_ignore_ascii_case(&search.language))
                || !seen.insert((release, id))
            {
                continue;
            }
            items.push(json!({
                "releaseId": release, "fileId": id, "release": text(&row["release_name"]).collect::<String>(),
                "fileName": text(&file["name"]).collect::<String>(), "language": search.language,
            }));
            if items.len() >= 40 {
                break;
            }
        }
        if items.len() >= 40 {
            break;
        }
    }
    Ok(json!({"items":items,"page":1,"totalPages":1}))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn projects_only_raw_files_for_the_requested_episode_on_the_documented_host() {
        let search =
            serde_json::from_value(json!({"query":"Fixture","language":"ar","page":1,"episode":2}))
                .unwrap();
        let row = json!({
            "release_name": "Fixture release",
            "unpack_files": [
                {"file_n_id":"file123","name":"Episode2.srt","format":"srt","language":"AR","episode":2,"url":"/subtitle/parent_n_id/file123"},
                {"file_n_id":"file999","name":"Episode3.srt","format":"srt","language":"AR","episode":3,"url":"/subtitle/parent_n_id/file999"},
                {"file_n_id":"file456","name":"Bad.srt","format":"srt","language":"AR","episode":2,"url":"https://example.test/subtitle/parent_n_id/file456"}
            ],
        });
        let results = project(&json!({"status":true,"subtitles":[row]}), &search).unwrap();
        assert_eq!(results["items"].as_array().unwrap().len(), 1);
        assert_eq!(results["items"][0]["releaseId"], "parent_n_id");
        assert_eq!(results["items"][0]["fileId"], "file123");
    }
}
