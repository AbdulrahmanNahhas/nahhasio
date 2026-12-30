use crate::connection::{CheckError, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::{
    fs::File,
    os::unix::fs::FileExt,
    path::PathBuf,
    sync::{
        Arc,
        atomic::{AtomicBool, Ordering},
    },
    thread,
    time::{Duration, Instant},
};
use uuid::Uuid;
use watch_mpv::ReadAt;

#[derive(Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Target {
    #[serde(skip)]
    pub work: Uuid,
    pub installment_id: Uuid,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub episode_id: Option<Uuid>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Linked {
    id: Uuid,
    work_id: Uuid,
    installment_id: Uuid,
    episode_id: Option<Uuid>,
    availability: String,
    byte_size: Option<u64>,
    is_trashed: bool,
}

#[derive(Deserialize)]
struct Listings {
    sources: Vec<Candidate>,
}

#[derive(Deserialize)]
struct Candidate {
    id: String,
    resolution: Option<u32>,
}

#[derive(Clone)]
pub enum Source {
    Local(PathBuf),
    Linked(Uuid, u64),
    Torrent(Target, String),
}

#[derive(Clone, Copy)]
pub enum PlaybackFailure {
    LocalFile,
    Server,
    PeersUnavailable,
    TorrentFile,
    TorrentStorage,
    PreparationTimedOut,
    LeaseExpired,
    Video,
}

pub struct Choices {
    pub target: Target,
    pub items: Vec<(String, Source)>,
}

fn opaque(id: &str) -> bool {
    id.len() == 48
        && id
            .bytes()
            .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
}

impl Target {
    pub fn choices(self, session: &Session, torrents: bool) -> Result<Choices, CheckError> {
        let mut items = vec![];
        if torrents {
            let path = format!("/api/v1/works/{}/torrent-sources", self.work);
            let installment = self.installment_id.to_string();
            let episode = self.episode_id.map(|id| id.to_string());
            let mut query = vec![("installmentId", installment.as_str())];
            if let Some(id) = episode.as_deref() {
                query.push(("episodeId", id));
            }
            let response: Listings = session.get(&path, &query)?;
            if response.sources.len() > 40 {
                return Err(CheckError::InvalidResponse);
            }
            for item in response.sources {
                if !opaque(&item.id) {
                    return Err(CheckError::InvalidResponse);
                }
                let quality = item
                    .resolution
                    .map(|r| format!(" · {r}p"))
                    .unwrap_or_default();
                items.push((
                    format!("تورنت {}{quality}", items.len() + 1),
                    Source::Torrent(self, item.id),
                ));
            }
        } else {
            let files: Vec<Linked> =
                session.get(&format!("/api/v1/works/{}/media", self.work), &[])?;
            for file in files {
                if file.work_id == self.work
                    && file.installment_id == self.installment_id
                    && file.episode_id == self.episode_id
                    && file.availability == "present"
                    && !file.is_trashed
                    && let Some(size) = file.byte_size.filter(|n| *n > 0)
                {
                    items.push((
                        format!(
                            "تشغيل الملف {} · {} MiB",
                            items.len() + 1,
                            size.div_ceil(1024 * 1024)
                        ),
                        Source::Linked(file.id, size),
                    ));
                }
            }
        }
        Ok(Choices {
            target: self,
            items,
        })
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LeaseState {
    id: String,
    stage: String,
    size_bytes: Option<u64>,
    error: Option<String>,
}

impl LeaseState {
    fn failure(&self) -> PlaybackFailure {
        match (self.stage.as_str(), self.error.as_deref()) {
            ("preparing", _) => PlaybackFailure::PreparationTimedOut,
            (_, Some("peers_unavailable")) => PlaybackFailure::PeersUnavailable,
            (_, Some("video_not_available" | "file_selection_required")) => {
                PlaybackFailure::TorrentFile
            }
            (_, Some("temporary_storage_unavailable" | "temporary_storage_limit")) => {
                PlaybackFailure::TorrentStorage
            }
            _ => PlaybackFailure::Server,
        }
    }
}

pub struct Lease {
    session: Session,
    path: String,
    id: String,
}

impl Drop for Lease {
    fn drop(&mut self) {
        // Always dropped on a worker, including cancellation during preparation.
        let _ = self.session.request(Method::DELETE, &self.path).send();
    }
}

impl Lease {
    fn state(&self, method: Method) -> Option<LeaseState> {
        let next: LeaseState = self
            .session
            .media_json(self.session.request(method, &self.path))
            .ok()?;
        (next.id == self.id).then_some(next)
    }

    pub fn renew(&self, size: u64) -> bool {
        self.state(Method::PUT)
            .is_some_and(|s| s.stage == "ready" && s.size_bytes == Some(size))
    }
}

pub struct Input {
    pub read: Arc<ReadAt>,
    pub size: u64,
    pub lease: Option<Lease>,
}

impl Source {
    pub fn open(
        self,
        session: Option<Session>,
        stop: Arc<AtomicBool>,
    ) -> Result<Input, PlaybackFailure> {
        if let Source::Local(path) = self {
            if !path.is_file() {
                return Err(PlaybackFailure::LocalFile);
            }
            let file = File::open(path).map_err(|_| PlaybackFailure::LocalFile)?;
            let size = file
                .metadata()
                .map_err(|_| PlaybackFailure::LocalFile)?
                .len();
            let read: ReadAt = Box::new(move |offset, len| {
                let mut data = vec![0; len];
                file.read_exact_at(&mut data, offset).ok()?;
                Some(data)
            });
            return Ok(Input {
                read: Arc::new(read),
                size,
                lease: None,
            });
        }
        let session = session.ok_or(PlaybackFailure::Server)?;
        session
            .server
            .verify()
            .map_err(|_| PlaybackFailure::Server)?;
        let (path, size, lease) = match self {
            Source::Local(_) => unreachable!(),
            Source::Linked(id, size) => (format!("/api/v1/media/{id}/content"), size, None),
            Source::Torrent(target, id) => {
                let mut payload =
                    serde_json::to_value(target).map_err(|_| PlaybackFailure::Server)?;
                payload["sourceId"] = id.into();
                let path = format!("/api/v1/works/{}/torrent-playback", target.work);
                let mut state: LeaseState = session
                    .media_json(session.request(Method::POST, &path).json(&payload))
                    .map_err(|_| PlaybackFailure::Server)?;
                if !opaque(&state.id) {
                    return Err(PlaybackFailure::Server);
                }
                let lease = Lease {
                    session: session.clone(),
                    path: format!("/api/v1/torrent-playback/{}", state.id),
                    id: state.id.clone(),
                };
                let deadline = Instant::now() + Duration::from_secs(30);
                while state.stage == "preparing" && Instant::now() < deadline {
                    if stop.load(Ordering::Acquire) {
                        return Err(PlaybackFailure::Server);
                    }
                    thread::sleep(Duration::from_millis(250));
                    state = lease.state(Method::GET).ok_or(PlaybackFailure::Server)?;
                }
                if state.stage != "ready" {
                    return Err(state.failure());
                }
                (
                    format!("{}/content", lease.path),
                    state.size_bytes.ok_or(PlaybackFailure::Server)?,
                    Some(lease),
                )
            }
        };
        let read: ReadAt = Box::new(move |offset, len| {
            if stop.load(Ordering::Acquire) {
                return None;
            }
            session.range(&path, size, offset, len)
        });
        Ok(Input {
            read: Arc::new(read),
            size,
            lease,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn restrict_lease_paths_and_match_selection_contract() {
        assert!(opaque(&"af".repeat(24)));
        assert!(!opaque(&"../".repeat(16)));
        let target = Target {
            work: Uuid::nil(),
            installment_id: Uuid::nil(),
            episode_id: None,
        };
        assert_eq!(
            serde_json::to_value(target).unwrap(),
            serde_json::json!({"installmentId":Uuid::nil()})
        );
    }
}
