//! One ephemeral transfer, bound to the exact authenticated catalog selection.
use super::{
    Failure, INVALID, NOT_FOUND, STALE, Scope, Search, Selection, Service, UNAVAILABLE, mapping,
    selected,
};
use crate::auth;
use axum::{
    Extension, Json, Router,
    extract::{Path, State, rejection::JsonRejection},
    http::{HeaderMap, Method, StatusCode, header},
    response::{IntoResponse, Response},
    routing::{get, post},
};
use media_transfer::{
    Cancellation, Engine, NetworkPolicy, PlaybackLease, http::VerifiedStream, is_video,
};
use serde::Serialize;
use sha2::{Digest, Sha256};
use std::{
    fs::{self, File, OpenOptions},
    os::unix::fs::{DirBuilderExt, MetadataExt, OpenOptionsExt},
    path::PathBuf,
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
use tempfile::TempDir;
use tokio::sync::{Notify, OwnedSemaphorePermit, Semaphore};

const LEASE_AGE: Duration = Duration::from_secs(40);
const MAX_FILE: u64 = 8 * 1024 * 1024 * 1024;
const FREE_RESERVE: u64 = 512 * 1024 * 1024;
const METADATA_WAIT: Duration = Duration::from_secs(22);
const SCRATCH_PREFIX: &str = "playback-";
const GONE: Failure = Failure(StatusCode::GONE, "playback_expired");
const BUSY: Failure = Failure(StatusCode::CONFLICT, "playback_busy");

pub(super) fn routes(router: Router<Service>) -> Router<Service> {
    router
        .route("/api/v1/works/{work}/torrent-playback", post(start))
        .route(
            "/api/v1/torrent-playback/{id}",
            get(status).put(renew).delete(close),
        )
        .route("/api/v1/torrent-playback/{id}/content", get(content))
}

#[derive(Clone)]
pub(super) struct Playback {
    cache: Option<Arc<Cache>>,
    slot: Arc<Mutex<Option<Arc<Lease>>>>,
    transfers: Arc<Semaphore>,
}

struct Cache {
    root: PathBuf,
    _lock: File,
    #[cfg(feature = "torrent-playback-fixtures")]
    fixture_peer: Option<u16>,
}

impl Cache {
    fn open(root: PathBuf) -> std::io::Result<Self> {
        if !root.is_absolute() {
            return Err(std::io::Error::other("Torrent cache path must be absolute"));
        }
        match fs::DirBuilder::new().mode(0o700).create(&root) {
            Ok(()) => (),
            Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => (),
            Err(error) => return Err(error),
        }
        let metadata = fs::symlink_metadata(&root)?;
        if !metadata.is_dir()
            || metadata.mode() & 0o077 != 0
            || metadata.uid() != rustix::process::geteuid().as_raw()
        {
            return Err(std::io::Error::other(
                "Torrent cache must be a private owned directory",
            ));
        }
        let lock = OpenOptions::new()
            .read(true)
            .write(true)
            .create(true)
            .truncate(false)
            .mode(0o600)
            .custom_flags(rustix::fs::OFlags::NOFOLLOW.bits() as i32)
            .open(root.join(".owner"))?;
        lock.try_lock().map_err(std::io::Error::other)?;
        // Remove only this service's scratch directories, never a managed media path.
        for entry in fs::read_dir(&root)? {
            let entry = entry?;
            if entry.file_type()?.is_dir() && scratch_name(&entry.file_name()) {
                fs::remove_dir_all(entry.path())?;
            }
        }
        Ok(Self {
            root,
            _lock: lock,
            #[cfg(feature = "torrent-playback-fixtures")]
            fixture_peer: std::env::var("NAHHASIO_TORRENT_FIXTURE_PEER")
                .ok()
                .and_then(|port| port.parse().ok()),
        })
    }
}

fn scratch_name(name: &std::ffi::OsStr) -> bool {
    name.to_str()
        .and_then(|name| name.strip_prefix(SCRATCH_PREFIX))
        .is_some_and(|suffix| {
            suffix.len() == 16 && suffix.bytes().all(|byte| byte.is_ascii_alphanumeric())
        })
}

impl Playback {
    pub(super) fn from_environment() -> Self {
        let cache = std::env::var_os("NAHHASIO_TORRENT_CACHE_ROOT").and_then(|root| {
            match Cache::open(root.into()) {
                Ok(cache) => Some(Arc::new(cache)),
                Err(_) => {
                    tracing::warn!("Torrent playback cache could not be opened");
                    None
                }
            }
        });
        Self {
            cache,
            slot: Arc::default(),
            transfers: Arc::new(Semaphore::new(1)),
        }
    }

    fn lookup(
        &self,
        headers: &HeaderMap,
        viewer: &auth::User,
        id: &str,
    ) -> Result<Arc<Lease>, Failure> {
        let key = auth::bearer(headers).map_err(|_| NOT_FOUND)?;
        let digest: [u8; 32] = Sha256::digest(key.as_bytes()).into();
        let lease = self
            .slot
            .lock()
            .unwrap()
            .as_ref()
            .filter(|lease| {
                lease.id == id
                    && lease.scope.session == digest
                    && lease.scope.account == viewer.account_id
            })
            .cloned()
            .ok_or(NOT_FOUND)?;
        if !lease.alive() {
            return Err(GONE);
        }
        Ok(lease)
    }

    fn release(&self, lease: &Arc<Lease>) {
        lease.stop();
        let mut slot = self.slot.lock().unwrap();
        if slot
            .as_ref()
            .is_some_and(|current| Arc::ptr_eq(current, lease))
        {
            slot.take();
        }
    }
}

struct Lease {
    id: String,
    scope: Scope,
    mapping: Search,
    cancel: Cancellation,
    stopped: Notify,
    deadline: Mutex<Instant>,
    phase: Mutex<Phase>,
}
impl Lease {
    fn stop(&self) {
        self.cancel.cancel();
        self.stopped.notify_one();
    }

    fn alive(&self) -> bool {
        !self.cancel.is_cancelled() && *self.deadline.lock().unwrap() > Instant::now()
    }

    fn view(&self) -> View {
        let phase = self.phase.lock().unwrap();
        let (stage, size_bytes, error) = match &*phase {
            Phase::Preparing => ("preparing", None, None),
            Phase::Ready(payload) => ("ready", Some(payload.size), None),
            Phase::Failed(code) => ("failed", None, Some(*code)),
        };
        View {
            id: self.id.clone(),
            stage,
            size_bytes,
            error,
        }
    }
}

enum Phase {
    Preparing,
    Ready(Arc<Payload>),
    Failed(&'static str),
}

struct Payload {
    size: u64,
    stream: Option<VerifiedStream>,
    resources: Option<Resources>,
}

// Drop in this order on the blocking pool: native lease, engine, storage, then slot permit.
struct Resources {
    _lease: PlaybackLease,
    _engine: Engine,
    _directory: TempDir,
    _cache: Arc<Cache>,
    _permit: OwnedSemaphorePermit,
}
impl Drop for Payload {
    fn drop(&mut self) {
        let stream = self.stream.take();
        let resources = self.resources.take();
        tokio::task::spawn_blocking(move || {
            drop(stream);
            drop(resources);
        });
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct View {
    id: String,
    stage: &'static str,
    size_bytes: Option<u64>,
    error: Option<&'static str>,
}

fn reply(view: View) -> impl IntoResponse {
    ([(header::CACHE_CONTROL, "no-store")], Json(view))
}

async fn start(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(work): Path<String>,
    headers: HeaderMap,
    selection: Result<Json<Selection>, JsonRejection>,
) -> Result<impl IntoResponse, Failure> {
    let Json(selection) = selection.map_err(|_| INVALID)?;
    let key = auth::bearer(&headers).map_err(|_| NOT_FOUND)?;
    let scope = Scope::new(
        &headers,
        &viewer,
        work,
        super::Target {
            installment_id: selection.installment_id,
            episode_id: selection.episode_id,
        },
    )?;
    let current = mapping(&service.pool, &scope, &viewer).await?;
    let (magnet, index) = {
        let batches = service.batches.lock().await;
        let candidate = selected(
            &batches,
            &scope,
            &current,
            &selection.source_id,
            Instant::now(),
        )
        .ok_or(STALE)?;
        (
            candidate.public_peer_magnet().ok_or(STALE)?,
            candidate.file_index,
        )
    };
    let cache = service.playback.cache.clone().ok_or(UNAVAILABLE)?;
    let transfers = &service.playback.transfers;
    let permit = match transfers.clone().try_acquire_owned() {
        Ok(permit) => permit,
        Err(_) => {
            if service
                .playback
                .slot
                .lock()
                .unwrap()
                .as_ref()
                .is_some_and(|previous| previous.alive())
            {
                return Err(BUSY);
            }
            // A close acknowledgement revokes the old lease before native teardown finishes.
            // Wait briefly for that teardown, but never queue behind another live viewer.
            let _waiting = service.requests.try_acquire().map_err(|_| BUSY)?;
            let permit =
                tokio::time::timeout(Duration::from_secs(3), transfers.clone().acquire_owned())
                    .await
                    .map_err(|_| BUSY)?
                    .map_err(|_| BUSY)?;
            let viewer = auth::playback_viewer(&service.pool, &key)
                .await
                .map_err(|_| GONE)?;
            if viewer.account_id != scope.account
                || mapping(&service.pool, &scope, &viewer).await? != current
            {
                return Err(STALE);
            }
            permit
        }
    };
    let mut random = [0; 24];
    getrandom::fill(&mut random).map_err(|_| UNAVAILABLE)?;
    let lease = Arc::new(Lease {
        id: hex::encode(random),
        scope,
        mapping: current,
        deadline: Mutex::new(Instant::now() + LEASE_AGE),
        cancel: Cancellation::default(),
        stopped: Notify::new(),
        phase: Mutex::new(Phase::Preparing),
    });
    {
        let mut slot = service.playback.slot.lock().unwrap();
        if slot.as_ref().is_some_and(|previous| {
            previous.alive() && !matches!(*previous.phase.lock().unwrap(), Phase::Failed(_))
        }) {
            return Err(BUSY);
        }
        if let Some(previous) = slot.replace(lease.clone()) {
            previous.stop();
        }
    }
    let view = lease.view();
    tokio::spawn(supervise(service, lease, key, cache, permit, magnet, index));
    Ok(reply(view))
}

async fn authorize(service: &Service, lease: &Lease, viewer: &auth::User) -> Result<(), Failure> {
    if mapping(&service.pool, &lease.scope, viewer).await? != lease.mapping {
        return Err(STALE);
    }
    if !lease.alive() {
        return Err(GONE);
    }
    Ok(())
}

async fn supervise(
    service: Service,
    lease: Arc<Lease>,
    key: String,
    cache: Arc<Cache>,
    permit: OwnedSemaphorePermit,
    magnet: String,
    index: Option<u32>,
) {
    let cancel = lease.cancel.clone();
    let mut task =
        tokio::task::spawn_blocking(move || prepare(cache, permit, &magnet, index, cancel));
    let mut prepared = false;
    let mut timer = tokio::time::interval(Duration::from_secs(2));
    loop {
        tokio::select! {
            _ = lease.stopped.notified() => break,
            result = &mut task, if !prepared => {
                prepared = true;
                let phase = match result {
                    Ok(Ok(payload)) => Phase::Ready(Arc::new(payload)),
                    Ok(Err(code)) => Phase::Failed(code),
                    Err(_) => Phase::Failed("transfer_unavailable"),
                };
                *lease.phase.lock().unwrap() = phase;
            }
            _ = timer.tick() => {
                if !lease.alive() { break; }
                let verified = tokio::time::timeout(Duration::from_secs(2), async {
                    let viewer = auth::playback_viewer(&service.pool, &key).await.map_err(|_| GONE)?;
                    if viewer.account_id != lease.scope.account { return Err(GONE); }
                    authorize(&service, &lease, &viewer).await
                }).await;
                if !matches!(verified, Ok(Ok(()))) { break; }
            }
        }
    }
    service.playback.release(&lease);
    if !prepared {
        // Native work observes cancellation; still collect it before releasing ownership.
        drop(task.await);
    }
}

fn prepare(
    cache: Arc<Cache>,
    permit: OwnedSemaphorePermit,
    magnet: &str,
    index: Option<u32>,
    cancel: Cancellation,
) -> Result<Payload, &'static str> {
    const FAILED: &str = "transfer_unavailable";
    let directory = tempfile::Builder::new()
        .prefix(SCRATCH_PREFIX)
        .rand_bytes(16)
        .tempdir_in(&cache.root)
        .map_err(|_| "temporary_storage_unavailable")?;
    #[cfg(not(feature = "torrent-playback-fixtures"))]
    let policy = NetworkPolicy::PublicPeers;
    #[cfg(feature = "torrent-playback-fixtures")]
    let policy = NetworkPolicy::LoopbackOnly;
    let engine = Engine::open_with_network(
        directory.path().join("state"),
        directory.path().join("data"),
        policy,
    )
    .map_err(|_| FAILED)?;
    let id = engine
        .import_magnet(magnet.to_owned())
        .map_err(|_| FAILED)?;
    engine.start(&id).map_err(|_| FAILED)?;
    #[cfg(feature = "torrent-playback-fixtures")]
    if let Some(port) = cache.fixture_peer {
        engine
            .connect_loopback_peer(&id, port)
            .map_err(|_| FAILED)?;
    }
    let limit = Instant::now() + METADATA_WAIT;
    let files = loop {
        if cancel.is_cancelled() {
            return Err("playback_cancelled");
        }
        match engine.files(&id) {
            Ok(files) => break files,
            Err(media_transfer::Error::Native(message)) if message == "metadata pending" => (),
            Err(_) => return Err(FAILED),
        }
        if Instant::now() >= limit {
            return Err("peers_unavailable");
        }
        std::thread::sleep(Duration::from_millis(75));
    };
    let mut videos = files
        .into_iter()
        .filter(|file| file.size > 0 && is_video(&file.path));
    let file = match index {
        Some(index) => videos
            .find(|file| file.index == index)
            .ok_or("video_not_available")?,
        None => {
            let file = videos.next().ok_or("video_not_available")?;
            if videos.next().is_some() {
                return Err("file_selection_required");
            }
            file
        }
    };
    let capacity =
        rustix::fs::statvfs(directory.path()).map_err(|_| "temporary_storage_unavailable")?;
    let free = capacity.f_bavail.saturating_mul(capacity.f_frsize);
    if file.size > MAX_FILE || file.size > free.saturating_sub(FREE_RESERVE) {
        return Err("temporary_storage_limit");
    }
    if cancel.is_cancelled() {
        return Err("playback_cancelled");
    }
    let lease = engine
        .playback_lease(&id, vec![file.index])
        .map_err(|_| FAILED)?;
    let size = file.size;
    Ok(Payload {
        size,
        stream: Some(VerifiedStream::new(
            engine.clone(),
            id,
            file,
            cancel,
            2,
            false,
        )),
        resources: Some(Resources {
            _lease: lease,
            _engine: engine,
            _directory: directory,
            _cache: cache,
            _permit: permit,
        }),
    })
}

async fn status(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(id): Path<String>,
    headers: HeaderMap,
) -> Result<impl IntoResponse, Failure> {
    let lease = service.playback.lookup(&headers, &viewer, &id)?;
    authorize(&service, &lease, &viewer).await?;
    Ok(reply(lease.view()))
}

async fn renew(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(id): Path<String>,
    headers: HeaderMap,
) -> Result<impl IntoResponse, Failure> {
    let lease = service.playback.lookup(&headers, &viewer, &id)?;
    authorize(&service, &lease, &viewer).await?;
    let mut deadline = lease.deadline.lock().unwrap();
    let now = Instant::now();
    if *deadline <= now || lease.cancel.is_cancelled() {
        return Err(GONE);
    }
    *deadline = now + LEASE_AGE;
    drop(deadline);
    Ok(reply(lease.view()))
}

async fn close(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(id): Path<String>,
    headers: HeaderMap,
) -> Result<impl IntoResponse, Failure> {
    let lease = service.playback.lookup(&headers, &viewer, &id)?;
    service.playback.release(&lease);
    Ok((
        StatusCode::NO_CONTENT,
        [(header::CACHE_CONTROL, "no-store")],
    ))
}

async fn content(
    State(service): State<Service>,
    Extension(viewer): Extension<auth::User>,
    Path(id): Path<String>,
    method: Method,
    headers: HeaderMap,
) -> Result<Response, Failure> {
    let lease = service.playback.lookup(&headers, &viewer, &id)?;
    authorize(&service, &lease, &viewer).await?;
    let phase = lease.phase.lock().unwrap();
    match &*phase {
        Phase::Ready(payload) => {
            Ok(payload
                .stream
                .as_ref()
                .unwrap()
                .serve(method, headers, payload.clone()))
        }
        Phase::Preparing => Err(Failure(StatusCode::CONFLICT, "playback_preparing")),
        Phase::Failed(_) => Err(UNAVAILABLE),
    }
}
