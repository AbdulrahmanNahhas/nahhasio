//! Catalog-bound discovery and selection. Transfer input never crosses the HTTP boundary.
use crate::{auth, catalog::validate_id};
use axum::{
    Extension, Json, Router,
    extract::{
        Path, Query, State,
        rejection::{JsonRejection, QueryRejection},
    },
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Response},
    routing::get,
};
use nahhasio_torrent_sources::{
    self as sources,
    addon::{Candidate, Search},
};
use serde::{Deserialize, Serialize};
use serde_json::json;
use sha2::{Digest, Sha256};
use sqlx::PgPool;
use std::{
    collections::VecDeque,
    sync::Arc,
    time::{Duration, Instant},
};
use tokio::sync::{Mutex, Semaphore};
#[cfg(feature = "torrent-playback")]
mod playback;

const LIFETIME: Duration = Duration::from_secs(300);
const MAX_BATCHES: usize = 32;
const MAX_SOURCES: usize = 40;
const UNAVAILABLE: Failure = Failure(StatusCode::SERVICE_UNAVAILABLE, "source_unavailable");
const STALE: Failure = Failure(StatusCode::CONFLICT, "stale_source");
const NOT_FOUND: Failure = Failure(StatusCode::NOT_FOUND, "target_not_found");
const INVALID: Failure = Failure(StatusCode::BAD_REQUEST, "invalid_selection");

#[derive(Debug)]
struct Failure(StatusCode, &'static str);
impl IntoResponse for Failure {
    fn into_response(self) -> Response {
        (
            self.0,
            [(axum::http::header::CACHE_CONTROL, "no-store")],
            Json(json!({"code":self.1,"message":self.1})),
        )
            .into_response()
    }
}

#[derive(Clone)]
struct Service {
    pool: PgPool,
    // Loaded once by the server, not from an HTTP request or from GTK's private settings.
    configuration: Arc<str>,
    batches: Arc<Mutex<VecDeque<Batch>>>,
    requests: Arc<Semaphore>,
    #[cfg(feature = "torrent-playback")]
    playback: playback::Playback,
}

pub fn routes(pool: PgPool) -> (Router, bool) {
    let configuration = std::env::var("NAHHASIO_SERVER_TORRENT_ADDONS").unwrap_or_default();
    #[cfg(feature = "torrent-playback")]
    let playback = playback::Playback::from_environment();
    #[cfg(feature = "torrent-playback")]
    let available = playback.available() && sources::has_configured_addon(&configuration);
    #[cfg(not(feature = "torrent-playback"))]
    let available = false;
    let router = Router::new().route(
        "/api/v1/works/{work}/torrent-sources",
        get(discover).post(select),
    );
    #[cfg(feature = "torrent-playback")]
    let router = playback::routes(router);
    let router = router.with_state(Service {
        pool,
        configuration: configuration.into(),
        batches: Arc::default(),
        requests: Arc::new(Semaphore::new(4)),
        #[cfg(feature = "torrent-playback")]
        playback,
    });
    (router, available)
}

#[derive(Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Target {
    installment_id: String,
    episode_id: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Selection {
    installment_id: String,
    episode_id: Option<String>,
    source_id: String,
}

#[derive(PartialEq, Eq)]
struct Scope {
    account: String,
    session: [u8; 32],
    work: String,
    target: Target,
}
impl Scope {
    fn new(
        headers: &HeaderMap,
        viewer: &auth::User,
        work: String,
        mut target: Target,
    ) -> Result<Self, Failure> {
        let session = auth::bearer(headers)
            .map_err(|_| Failure(StatusCode::UNAUTHORIZED, "authentication_required"))?;
        for id in [&work, &target.installment_id]
            .into_iter()
            .chain(target.episode_id.iter())
        {
            validate_id(id).map_err(|_| Failure(StatusCode::BAD_REQUEST, "invalid_target"))?;
        }
        target.installment_id.make_ascii_lowercase();
        if let Some(episode) = target.episode_id.as_mut() {
            episode.make_ascii_lowercase();
        }
        Ok(Self {
            account: viewer.account_id.clone(),
            session: Sha256::digest(session).into(),
            work: work.to_ascii_lowercase(),
            target,
        })
    }
}

struct Batch {
    download: bool,
    scope: Scope,
    mapping: Search,
    expires: Instant,
    choices: Vec<(String, Candidate)>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Choice {
    id: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    download_key: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pack_key: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    file_key: Option<String>,
    provider: String,
    resolution: Option<u16>,
    codec: Option<String>,
    hdr: bool,
    size_bytes: Option<i64>,
    seeders: Option<u32>,
    reported_languages: Vec<String>,
    audio_tag: Option<&'static str>,
    english_inferred: bool,
}

async fn discover(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(work): Path<String>,
    target: Result<Query<Target>, QueryRejection>,
    headers: HeaderMap,
) -> Result<impl IntoResponse, Failure> {
    let preference = headers.get("prefer").and_then(|value| value.to_str().ok());
    let download = preference == Some("include=torrent-download");
    let with_keys = download || preference == Some("include=watch-actions");
    let Query(target) = target.map_err(|_| INVALID)?;
    let scope = Scope::new(&headers, &viewer, work, target)?;
    let mapping = mapping(&service.pool, &scope, &viewer).await?;
    let _permit = service.requests.try_acquire().map_err(|_| UNAVAILABLE)?;
    let result = sources::search(mapping.clone(), &service.configuration)
        .await
        .map_err(|_| UNAVAILABLE)?;
    if result
        .providers
        .iter()
        .all(|provider| provider.error.is_some())
    {
        return Err(UNAVAILABLE);
    }
    let partial = result
        .providers
        .iter()
        .any(|provider| provider.error.is_some());
    let mut choices = Vec::new();
    let mut response = Vec::new();
    for candidate in result
        .candidates
        .into_iter()
        .filter(Candidate::playable)
        .take(MAX_SOURCES)
    {
        let mut token = [0; 24];
        getrandom::fill(&mut token).map_err(|_| UNAVAILABLE)?;
        let id = hex::encode(token);
        let Some(magnet) = candidate.public_peer_magnet() else {
            continue;
        };
        let swarm = format!(
            "{}:{}:{}:{magnet}",
            scope.account, scope.work, scope.target.installment_id
        );
        let download_digest = Sha256::digest(format!(
            "download:{swarm}:{:?}:{:?}",
            scope.target.episode_id, candidate.file_index
        ));
        let mut bytes: [u8; 16] = download_digest[..16]
            .try_into()
            .expect("fixed digest length");
        // RFC 9562 custom UUID; this identifies local staging, never authorizes a transfer.
        bytes[6] = (bytes[6] & 15) | 0x80;
        bytes[8] = (bytes[8] & 63) | 0x80;
        let hex_id = hex::encode(bytes);
        let download_key = format!(
            "{}-{}-{}-{}-{}",
            &hex_id[..8],
            &hex_id[8..12],
            &hex_id[12..16],
            &hex_id[16..20],
            &hex_id[20..]
        );
        let summary = candidate.summary();
        let (audio_tag, english_inferred) = candidate.audio_hints();
        response.push(Choice {
            id: id.clone(),
            download_key: with_keys.then_some(download_key),
            pack_key: candidate
                .file_index
                .filter(|_| download)
                .map(|_| hex::encode(Sha256::digest(format!("pack:{swarm}")))),
            file_key: candidate
                .file_index
                .filter(|_| download)
                .map(|index| hex::encode(Sha256::digest(format!("file:{swarm}:{index}")))),
            provider: summary.provider,
            resolution: summary.resolution,
            codec: summary.codec,
            hdr: summary.hdr,
            size_bytes: summary.size_bytes.and_then(|size| size.try_into().ok()),
            seeders: summary.seeders,
            reported_languages: summary.reported_languages,
            audio_tag,
            english_inferred,
        });
        choices.push((id, candidate));
    }
    let now = Instant::now();
    let mut batches = service.batches.lock().await;
    batches.retain(|batch| {
        batch.expires > now && (batch.scope != scope || batch.download != download)
    });
    if batches.len() >= MAX_BATCHES {
        batches.pop_front();
    }
    batches.push_back(Batch {
        download,
        scope,
        mapping,
        expires: now + LIFETIME,
        choices,
    });
    Ok((
        [
            (axum::http::header::CACHE_CONTROL, "no-store"),
            (axum::http::header::VARY, "Prefer"),
        ],
        Json(json!({"sources":response,"partial":partial})),
    ))
}

async fn select(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(work): Path<String>,
    headers: HeaderMap,
    selection: Result<Json<Selection>, JsonRejection>,
) -> Result<impl IntoResponse, Failure> {
    let Json(selection) = selection.map_err(|_| INVALID)?;
    let scope = Scope::new(
        &headers,
        &viewer,
        work,
        Target {
            installment_id: selection.installment_id,
            episode_id: selection.episode_id,
        },
    )?;
    let current = mapping(&service.pool, &scope, &viewer).await?;
    let batches = service.batches.lock().await;
    let _candidate = selected(
        &batches,
        &scope,
        &current,
        &selection.source_id,
        false,
        Instant::now(),
    )
    .ok_or(STALE)?;
    Ok((
        StatusCode::NO_CONTENT,
        [(axum::http::header::CACHE_CONTROL, "no-store")],
    ))
}

fn selected<'a>(
    batches: &'a VecDeque<Batch>,
    scope: &Scope,
    mapping: &Search,
    token: &str,
    download: bool,
    now: Instant,
) -> Option<&'a Candidate> {
    if token.len() != 48 || !token.bytes().all(|byte| byte.is_ascii_hexdigit()) {
        return None;
    }
    batches
        .iter()
        .find(|batch| {
            &batch.scope == scope
                && &batch.mapping == mapping
                && batch.expires > now
                && batch.download == download
        })?
        .choices
        .iter()
        .find(|(id, _)| id == token)
        .map(|(_, candidate)| candidate)
}

async fn mapping(pool: &PgPool, scope: &Scope, viewer: &auth::User) -> Result<Search, Failure> {
    // Compare canonical UUIDs directly and repeat the privacy predicate in SQL. The exact
    // installment/episode pair is required, with no first-episode or cross-work fallback.
    let row = sqlx::query_as::<_, (bool, bool, Option<String>, i64, Option<String>)>(
        "select t.playback_policy = 'torrents-allowed', i.kind = 'season',
            case when i.kind = 'season' then t.imdb_id
                 when nullif(i.imdb_id,'') is not null then i.imdb_id
                 when (select count(*) from installments f where f.title_id=t.id and f.kind<>'season')=1
                 then t.imdb_id end,
            1 + (select count(*) from installments p where p.title_id=t.id and p.kind='season' and p.position<i.position),
            e.number::text
         from titles t join installments i on i.title_id=t.id
         left join episodes e on e.installment_id=i.id and e.id=$3::uuid
         where t.id=$1::uuid and i.id=$2::uuid
           and ($4 or (not t.is_private and t.workflow_status in ('draft','published')))
           and i.status<>'announced' and (i.release_date is null or i.release_date<=current_date)
           and ((i.kind='season' and e.id is not null and (e.release_date is null or e.release_date<=current_date))
               or (i.kind<>'season' and $3::uuid is null))"
    )
    .bind(&scope.work).bind(&scope.target.installment_id).bind(&scope.target.episode_id)
    .bind(viewer.is_admin).fetch_optional(pool).await.map_err(|_| UNAVAILABLE)?.ok_or(NOT_FOUND)?;
    let (allowed, series, imdb_id, season, episode) = row;
    if !allowed {
        return Err(Failure(StatusCode::FORBIDDEN, "files_only"));
    }
    let imdb_id = imdb_id.ok_or(Failure(StatusCode::UNPROCESSABLE_ENTITY, "source_mapping"))?;
    let search = if series {
        Search::episode(
            imdb_id,
            season.try_into().unwrap_or(u32::MAX),
            episode.as_deref().unwrap_or(""),
        )
    } else {
        Search::movie(imdb_id)
    };
    search.map_err(|_| Failure(StatusCode::UNPROCESSABLE_ENTITY, "source_mapping"))
}
