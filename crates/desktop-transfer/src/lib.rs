//! A single verified torrent file addressed as a bounded, seekable byte source.
use media_transfer::{Cancellation, Engine, Error, PlaybackLease, Result, TorrentId, is_video};
use std::time::Duration;

pub struct TorrentPlayback {
    _lease: PlaybackLease,
    engine: Engine,
    id: TorrentId,
    file: u32,
    size: u64,
    cancellation: Cancellation,
}

impl TorrentPlayback {
    /// The caller owns discovery and network policy; this source never imports a URL or magnet.
    pub fn open(engine: Engine, id: TorrentId, file: u32) -> Result<Self> {
        let entry = engine
            .files(&id)?
            .into_iter()
            .find(|entry| entry.index == file && entry.size > 0 && is_video(&entry.path))
            .ok_or_else(|| Error::Invalid("playback requires a non-empty video file".into()))?;
        let lease = engine.playback_lease(&id, vec![file])?;
        engine.start(&id)?;
        Ok(Self {
            _lease: lease,
            engine,
            id,
            file,
            size: entry.size,
            cancellation: Cancellation::default(),
        })
    }

    pub fn size(&self) -> u64 {
        self.size
    }

    pub fn read(&self, offset: u64, length: usize) -> Result<Vec<u8>> {
        if !(1..=256 * 1024).contains(&length) {
            return Err(Error::Invalid("playback range length".into()));
        }
        self.engine.read_range(
            &self.id,
            self.file,
            offset,
            length,
            Duration::from_secs(30),
            &self.cancellation,
        )
    }

    pub fn cancel(&self) {
        self.cancellation.cancel();
    }
}
