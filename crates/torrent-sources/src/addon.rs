//! Stremio stream requests, response parsing, and the private transfer projection.
use crate::Error;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::{collections::BTreeSet, sync::OnceLock, time::Duration};

const BODY_LIMIT: usize = 2 * 1024 * 1024;

#[derive(Clone, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Search {
    pub imdb_id: String,
    pub kind: Kind,
    pub season: Option<u32>,
    pub episode: Option<u32>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Kind {
    Movie,
    Series,
}

impl Search {
    pub fn movie(imdb_id: String) -> Result<Self, Error> {
        let value = Self {
            imdb_id,
            kind: Kind::Movie,
            season: None,
            episode: None,
        };
        value.identifier()?;
        Ok(value)
    }

    pub fn episode(imdb_id: String, season: u32, episode: &str) -> Result<Self, Error> {
        let episode = standard_episode_number(episode).ok_or_else(mapping_error)?;
        let value = Self {
            imdb_id,
            kind: Kind::Series,
            season: Some(season),
            episode: Some(episode),
        };
        value.identifier()?;
        Ok(value)
    }

    fn identifier(&self) -> Result<String, Error> {
        let digits = self.imdb_id.strip_prefix("tt").ok_or_else(mapping_error)?;
        if !(7..=12).contains(&digits.len()) || !digits.bytes().all(|byte| byte.is_ascii_digit()) {
            return Err(mapping_error());
        }
        match self.kind {
            Kind::Movie if self.season.is_none() && self.episode.is_none() => {
                Ok(self.imdb_id.clone())
            }
            Kind::Series => {
                let (Some(season), Some(episode)) = (self.season, self.episode) else {
                    return Err(mapping_error());
                };
                if season > 10000 || episode == 0 || episode > 100000 {
                    return Err(mapping_error());
                }
                Ok(format!("{}:{season}:{episode}", self.imdb_id))
            }
            _ => Err(mapping_error()),
        }
    }
}

/// Catalog episode numbers are decimal strings; fractional specials are never rounded.
pub fn standard_episode_number(number: &str) -> Option<u32> {
    let (whole, fraction) = number.split_once('.').unwrap_or((number, "0"));
    if whole.is_empty()
        || !whole.bytes().all(|byte| byte.is_ascii_digit())
        || fraction.is_empty()
        || !fraction.bytes().all(|byte| byte == b'0')
    {
        return None;
    }
    whole.parse::<u32>().ok().filter(|number| *number > 0)
}

// Deliberately not serializable: clients send the summary, not the engine input.
#[derive(Clone)]
pub struct Candidate {
    pub id: String,
    provider: String,
    label: String,
    release: String,
    resolution: Option<u16>,
    codec: Option<String>,
    hdr: bool,
    size_bytes: Option<u64>,
    seeders: Option<u32>,
    reported_languages: Vec<String>,
    info_hash: Option<String>,
    pub file_index: Option<u32>,
    trackers: Vec<String>,
}

impl Candidate {
    /// Release tags are hints, not verified playback track metadata.
    pub fn audio_hints(&self) -> (Option<&'static str>, bool) {
        static TAGS: OnceLock<Regex> = OnceLock::new();
        static NEGATED: OnceLock<Regex> = OnceLock::new();
        static FOREIGN: OnceLock<Regex> = OnceLock::new();
        let text = format!("{} {}", self.label, self.release).replace(['.', '_', '-'], " ");
        if NEGATED.get_or_init(|| Regex::new(r"(?i)\b(?:no|not|without)\s+(?:english\s+)?(?:dub(?:bed)?|dual\s+audio)\b|\bdub(?:bed)?\s+(?:not\s+available|unavailable)\b").unwrap()).is_match(&text) {
            return (None, false);
        }
        let tags = TAGS.get_or_init(|| Regex::new(r"(?i)\b(dual\s+audio|dub(?:bed)?)\b").unwrap());
        let mut matches = tags.find_iter(&text);
        let tag = matches.next().map(|tag| {
            if tag.as_str().to_lowercase().starts_with("dual")
                || matches.any(|next| next.as_str().to_lowercase().starts_with("dual"))
            {
                "dual-audio"
            } else {
                "dubbed"
            }
        });
        let foreign = FOREIGN.get_or_init(|| {
            let names = "arabic|french|german|spanish|italian|portuguese|russian|korean|chinese|hindi|tamil|telugu|turkish|persian|japanese";
            Regex::new(&format!(r"(?i)\b(?:{names})\s+dub(?:bed)?\b|\bdub(?:bed)?\s*(?::|in)?\s*(?:{names})\b")).unwrap()
        });
        (
            tag,
            tag.is_some()
                && !self.reported_languages.iter().any(|code| code == "en")
                && !foreign.is_match(&text),
        )
    }

    pub fn playable(&self) -> bool {
        self.info_hash.is_some()
    }

    /// The transfer engine receives only a validated torrent identity and bounded trackers.
    pub fn magnet(&self) -> Option<String> {
        self.magnet_with_trackers(true)
    }

    /// Server playback may use the public swarm without sending requests to
    /// tracker endpoints supplied by an upstream provider.
    pub fn public_peer_magnet(&self) -> Option<String> {
        self.magnet_with_trackers(false)
    }

    fn magnet_with_trackers(&self, include_trackers: bool) -> Option<String> {
        let hash = self.info_hash.as_deref()?;
        if !hash.bytes().all(|byte| byte.is_ascii_hexdigit()) {
            return None;
        }
        let identity = match hash.len() {
            40 => format!("urn:btih:{hash}"),
            64 => format!("urn:btmh:1220{hash}"),
            _ => return None,
        };
        let mut magnet = url::Url::parse("magnet:?").expect("static magnet URI");
        {
            let mut query = magnet.query_pairs_mut();
            query.append_pair("xt", &identity);
            if include_trackers {
                for tracker in self.trackers.iter().take(16) {
                    query.append_pair("tr", tracker);
                }
            }
        }
        Some(magnet.into())
    }

    pub fn summary(&self) -> CandidateSummary {
        CandidateSummary {
            id: self.id.clone(),
            provider: self.provider.clone(),
            label: self.label.clone(),
            release: self.release.clone(),
            resolution: self.resolution,
            codec: self.codec.clone(),
            hdr: self.hdr,
            size_bytes: self.size_bytes,
            seeders: self.seeders,
            reported_languages: self.reported_languages.clone(),
            available: self.info_hash.is_some(),
            file_selection_known: self.file_index.is_some(),
            tracker_count: self.trackers.len(),
        }
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CandidateSummary {
    pub id: String,
    pub provider: String,
    pub label: String,
    pub release: String,
    pub resolution: Option<u16>,
    pub codec: Option<String>,
    pub hdr: bool,
    pub size_bytes: Option<u64>,
    pub seeders: Option<u32>,
    pub reported_languages: Vec<String>,
    pub available: bool,
    pub file_selection_known: bool,
    pub tracker_count: usize,
}

#[derive(Deserialize)]
struct Envelope {
    streams: Vec<Value>,
}

pub(crate) fn addon_url(base: &str) -> Result<url::Url, Error> {
    let url = url::Url::parse(base).map_err(|_| configuration_error())?;
    if !url.has_host()
        || !(url.scheme() == "https"
            || url.scheme() == "http" && url.host_str() == Some("127.0.0.1"))
        || !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(configuration_error());
    }
    Ok(url)
}

fn stream_url(input: &Search, base: &str, config: Option<&str>) -> Result<url::Url, Error> {
    let identifier = input.identifier()?;
    let mut url = addon_url(base)?;
    let kind = match input.kind {
        Kind::Movie => "movie",
        Kind::Series => "series",
    };
    let manifest = url
        .path_segments()
        .and_then(|mut segments| segments.rfind(|segment| !segment.is_empty()))
        == Some("manifest.json");
    {
        let mut segments = url.path_segments_mut().map_err(|_| configuration_error())?;
        segments.pop_if_empty();
        if manifest {
            segments.pop();
        }
        if let Some(config) = config.filter(|config| !config.is_empty()) {
            segments.push(config);
        }
        segments.extend(["stream", kind, &format!("{identifier}.json")]);
    }
    Ok(url)
}

pub(crate) async fn search_addon(
    input: Search,
    base: &str,
    config: Option<&str>,
    provider: &str,
) -> Result<Vec<Candidate>, Error> {
    let url = stream_url(&input, base, config)?;
    // Provider redirects may contain private configuration; don't follow or log them.
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(8))
        .redirect(reqwest::redirect::Policy::none())
        .user_agent("Nahhasio/0.1")
        .build()
        .map_err(|_| unavailable())?;
    let mut response = client
        .get(url)
        .header("Accept", "application/json")
        .send()
        .await
        .map_err(|error| {
            if error.is_timeout() {
                Error::new("source_timeout", "انتهت مهلة الاتصال بمصدر التورنت.")
            } else {
                unavailable()
            }
        })?;
    if !response.status().is_success() {
        return Err(unavailable());
    }
    if response
        .content_length()
        .is_some_and(|length| length > BODY_LIMIT as u64)
    {
        return Err(malformed());
    }
    let mut bytes = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(|_| unavailable())? {
        if bytes.len().saturating_add(chunk.len()) > BODY_LIMIT {
            return Err(malformed());
        }
        bytes.extend_from_slice(&chunk);
    }
    parse_provider(&bytes, provider)
}

fn parse_provider(bytes: &[u8], provider: &str) -> Result<Vec<Candidate>, Error> {
    if bytes.len() > BODY_LIMIT {
        return Err(malformed());
    }
    let envelope: Envelope = serde_json::from_slice(bytes).map_err(|_| malformed())?;
    let mut candidates = Vec::new();
    let mut seen = BTreeSet::new();
    for stream in envelope.streams.into_iter().take(200) {
        let Some(object) = stream.as_object() else {
            return Err(malformed());
        };
        let label = bounded(object.get("name"), 512).unwrap_or_else(|| provider.into());
        let release = bounded(
            object.get("title").or_else(|| object.get("description")),
            4096,
        )
        .unwrap_or_else(|| label.clone());
        let info_hash = object
            .get("infoHash")
            .and_then(Value::as_str)
            .filter(|hash| {
                [40, 64].contains(&hash.len()) && hash.bytes().all(|byte| byte.is_ascii_hexdigit())
            })
            .map(str::to_ascii_lowercase);
        let file_index = match object.get("fileIdx") {
            None | Some(Value::Null) => None,
            Some(value) => Some(
                value
                    .as_u64()
                    .and_then(|value| u32::try_from(value).ok())
                    .ok_or_else(malformed)?,
            ),
        };
        let direct = object.get("url").and_then(Value::as_str);
        if info_hash.is_none() && direct.is_none() {
            continue;
        }
        // Direct/debrid sources are displayed, but never handed to mpv as an untrusted URL.
        let identity = format!(
            "{provider}:{}:{file_index:?}",
            info_hash.as_deref().or(direct).unwrap_or("")
        );
        let id = hex::encode(Sha256::digest(identity.as_bytes()));
        if !seen.insert(id.clone()) {
            continue;
        }
        let upper = format!("{label} {release}").to_uppercase();
        let resolution = [2160, 1080, 720, 480]
            .into_iter()
            .find(|height| upper.contains(&format!("{height}P")))
            .or_else(|| upper.contains("4K").then_some(2160));
        let codec = [
            ("AV1", "AV1"),
            ("HEVC", "HEVC"),
            ("H265", "HEVC"),
            ("H.265", "HEVC"),
            ("X265", "HEVC"),
            ("H264", "H.264"),
            ("H.264", "H.264"),
            ("X264", "H.264"),
        ]
        .into_iter()
        .find_map(|(hint, codec)| upper.contains(hint).then(|| codec.to_owned()));
        let mut languages = Vec::new();
        for (code, hints) in [
            ("ar", ["🇸🇦", "🇪🇬", "ARABIC", "عربي"]),
            ("en", ["🇺🇸", "🇬🇧", "ENGLISH", "إنجليزي"]),
            ("es", ["🇪🇸", "🇲🇽", "SPANISH", "إسباني"]),
            ("ja", ["🇯🇵", "JAPANESE", "ياباني", "[JPN]"]),
            ("fr", ["🇫🇷", "FRENCH", "فرنسي", "[FRE]"]),
            ("de", ["🇩🇪", "GERMAN", "ألماني", "[GER]"]),
            ("ko", ["🇰🇷", "KOREAN", "كوري", "[KOR]"]),
            ("zh", ["🇨🇳", "MANDARIN", "صيني", "[CHI]"]),
            ("hi", ["🇮🇳", "HINDI", "هندي", "[HIN]"]),
        ] {
            if hints.iter().any(|hint| upper.contains(hint)) {
                languages.push(code.into());
            }
        }
        let trackers = object
            .get("sources")
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
            .take(64)
            .filter_map(Value::as_str)
            .filter_map(|source| source.strip_prefix("tracker:"))
            .filter(|tracker| tracker.len() <= 2048)
            .filter_map(|tracker| {
                let url = url::Url::parse(tracker).ok()?;
                matches!(url.scheme(), "http" | "https" | "udp").then(|| tracker.to_owned())
            })
            .collect();
        let size_bytes = object
            .get("behaviorHints")
            .and_then(|hints| hints.get("videoSize"))
            .and_then(Value::as_u64)
            .or_else(|| size(&release));
        candidates.push(Candidate {
            id,
            provider: provider.to_owned(),
            label,
            release,
            resolution,
            codec,
            hdr: upper.contains("HDR") || upper.contains("DOLBY VISION"),
            size_bytes,
            seeders: seeders(&upper),
            reported_languages: languages,
            info_hash,
            file_index,
            trackers,
        });
    }
    // Prefer a reasonable playback size; never silently select a source or pretend unknown seeds are zero.
    candidates.sort_by_key(|candidate| {
        (
            candidate.info_hash.is_none(),
            candidate.resolution.is_some_and(|height| height > 1080),
            std::cmp::Reverse(candidate.resolution.unwrap_or(0)),
            std::cmp::Reverse(candidate.seeders.unwrap_or(0)),
        )
    });
    Ok(candidates)
}

fn bounded(value: Option<&Value>, max: usize) -> Option<String> {
    value?
        .as_str()
        .filter(|value| value.chars().count() <= max)
        .map(|value| value.split_whitespace().collect::<Vec<_>>().join(" "))
}
fn size(label: &str) -> Option<u64> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let captures = RE
        .get_or_init(|| Regex::new(r"(?i)(\d+(?:\.\d+)?)\s*(TB|TiB|GB|GiB|MB|MiB)\b").unwrap())
        .captures(label)?;
    let amount: f64 = captures.get(1)?.as_str().parse().ok()?;
    let unit = captures.get(2)?.as_str().to_ascii_lowercase();
    let power = if unit.starts_with('t') {
        4
    } else if unit.starts_with('g') {
        3
    } else {
        2
    };
    let base: f64 = if unit.contains('i') { 1024.0 } else { 1000.0 };
    let bytes = amount * base.powi(power);
    (bytes.is_finite() && bytes > 0.0 && bytes <= 10.0 * 1024.0_f64.powi(4)).then_some(bytes as u64)
}
fn seeders(label: &str) -> Option<u32> {
    static RE: OnceLock<Regex> = OnceLock::new();
    let captures = RE
        .get_or_init(|| Regex::new(r"(?:👤\s*|SEEDERS?\s*[:=]?\s*)(\d+)").unwrap())
        .captures(label)?;
    captures.get(1)?.as_str().parse().ok()
}
fn mapping_error() -> Error {
    Error::new(
        "source_mapping",
        "اختر معرّف IMDb ورقم الموسم والحلقة الصحيحين للبحث.",
    )
}
fn configuration_error() -> Error {
    Error::new(
        "source_config",
        "إعداد مصدر التورنت غير صالح. تحقق من إعداد المزوّد.",
    )
}
fn malformed() -> Error {
    Error::new(
        "source_response",
        "استجابة مصدر التورنت غير صالحة أو أكبر من الحد المسموح.",
    )
}
fn unavailable() -> Error {
    Error::new(
        "source_unavailable",
        "تعذّر الوصول إلى مصدر التورنت. أعد المحاولة لاحقًا.",
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    fn parse(bytes: &[u8]) -> Result<Vec<Candidate>, Error> {
        parse_provider(bytes, "Fixture Addon")
    }
    #[test]
    fn source_ids_are_strict_and_series_needs_explicit_mapping() {
        let movie = Search {
            imdb_id: "tt1234567".into(),
            kind: Kind::Movie,
            season: None,
            episode: None,
        };
        assert_eq!(movie.identifier().unwrap(), "tt1234567");
        assert!(
            Search {
                kind: Kind::Series,
                ..movie.clone()
            }
            .identifier()
            .is_err()
        );
        assert_eq!(
            Search {
                kind: Kind::Series,
                season: Some(0),
                episode: Some(1),
                ..movie.clone()
            }
            .identifier()
            .unwrap(),
            "tt1234567:0:1"
        );
        assert!(
            Search {
                imdb_id: "../../secret".into(),
                ..movie
            }
            .identifier()
            .is_err()
        );
    }
    #[test]
    fn addon_accepts_a_manifest_or_base_url_without_exposing_config_in_errors() {
        let movie = Search {
            imdb_id: "tt1234567".into(),
            kind: Kind::Movie,
            season: None,
            episode: None,
        };
        assert_eq!(
            stream_url(
                &movie,
                "https://example.org/private/manifest.json",
                Some("")
            )
            .unwrap()
            .path(),
            "/private/stream/movie/tt1234567.json"
        );
        assert_eq!(
            stream_url(&movie, "https://example.org", Some("one/two"))
                .unwrap()
                .path(),
            "/one%2Ftwo/stream/movie/tt1234567.json"
        );
        let error =
            stream_url(&movie, "https://example.org?token=fixture-token", None).unwrap_err();
        assert_eq!(error.code, "source_config");
        assert!(!error.message.contains("fixture-token"));
    }

    #[test]
    fn parses_reported_hints_without_leaking_native_engine_data() {
        let input = serde_json::json!({"streams":[{
            "name":"Fixture Addon 1080p","title":"Release HEVC 🇸🇦 2.5 GB 👤 42",
            "infoHash":"a".repeat(40),"fileIdx":0,"sources":["tracker:https://tracker.example/announce"]
        }]});
        let candidates = parse(input.to_string().as_bytes()).unwrap();
        assert_eq!(candidates.len(), 1);
        assert_eq!(candidates[0].resolution, Some(1080));
        assert_eq!(candidates[0].seeders, Some(42));
        assert_eq!(candidates[0].reported_languages, vec!["ar"]);
        assert_eq!(candidates[0].size_bytes, Some(2_500_000_000));
        let view = serde_json::to_value(candidates[0].summary()).unwrap();
        assert_eq!(view["fileSelectionKnown"], true);
        assert_eq!(view["trackerCount"], 1);
        assert!(view.get("infoHash").is_none());
        assert!(view.get("trackers").is_none());
        assert!(view.get("fileIndex").is_none());
    }
    #[test]
    fn generic_dub_is_only_a_hint_and_foreign_or_negated_tags_do_not_imply_english() {
        for (release, expected) in [
            ("Dual.Audio", (Some("dual-audio"), true)),
            ("Arabic Dubbed", (Some("dubbed"), false)),
            ("DUB: German", (Some("dubbed"), false)),
            ("No English Dub", (None, false)),
            ("English Dubbed", (Some("dubbed"), false)),
        ] {
            let input = serde_json::json!({"streams":[{
                "title": release, "infoHash": "a".repeat(40)
            }]});
            let candidates = parse(input.to_string().as_bytes()).unwrap();
            assert_eq!(candidates[0].audio_hints(), expected, "{release}");
        }
    }

    #[test]
    fn empty_direct_and_malformed_responses_are_distinct() {
        assert!(parse(br#"{"streams":[]}"#).unwrap().is_empty());
        assert!(
            !parse(br#"{"streams":[{"url":"https://private.example/token"}]}"#).unwrap()[0]
                .summary()
                .available
        );
        assert!(parse(br#"{"streams":[{"infoHash":"a","fileIdx":-1}]}"#).is_err());
        assert!(parse(br#"{"streams":"not an array"}"#).is_err());
        assert!(parse(&vec![0; BODY_LIMIT + 1]).is_err());
    }
}
