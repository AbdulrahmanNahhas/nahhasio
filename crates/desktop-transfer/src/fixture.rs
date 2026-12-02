use media_transfer::{Engine, Error, NetworkPolicy, Result, TorrentId, fixture_metainfo};
use nahhasio_desktop_transfer::TorrentPlayback;
use std::{
    fs,
    path::{Path, PathBuf},
    thread,
    time::{Duration, Instant},
};
use tempfile::TempDir;

pub(super) struct LoopbackPlayback {
    pub playback: TorrentPlayback,
    _seed: Engine,
    _root: TempDir,
}

fn engine(root: &Path, name: &str) -> Result<Engine> {
    Engine::open_with_network(
        root.join(name).join("state"),
        root.join(name).join("payload"),
        NetworkPolicy::LoopbackOnly,
    )
}

struct Fixture {
    root: TempDir,
    meta: Vec<u8>,
    input: PathBuf,
}

impl Fixture {
    fn new(video: &Path) -> Result<Self> {
        if !fs::metadata(video)?.is_file() {
            return Err(Error::Invalid("fixture must be a regular file".into()));
        }
        let root = tempfile::tempdir()?;
        let source_root = root.path().join("source");
        let input = source_root.join("fixture");
        fs::create_dir_all(&input)?;
        fs::copy(video, input.join("movie.mp4"))?;
        fs::write(input.join("other.mp4"), [17; 32768])?;
        fs::write(input.join("readme.txt"), [33; 32])?;
        let meta = fixture_metainfo(&source_root, 3)?;
        Ok(Self { root, meta, input })
    }

    fn seed(&self) -> Result<(Engine, TorrentId)> {
        let seed = engine(self.root.path(), "seed")?;
        let id = seed.import_torrent(self.meta.clone())?;
        let payload = self
            .root
            .path()
            .join("seed/payload")
            .join(&id.0)
            .join("fixture");
        fs::create_dir_all(&payload)?;
        for entry in fs::read_dir(&self.input)? {
            let entry = entry?;
            fs::copy(entry.path(), payload.join(entry.file_name()))?;
        }
        // On reopen the engine verifies existing payload before it can serve pieces.
        drop(seed);
        let seed = engine(self.root.path(), "seed")?;
        seed.select_download(
            &id,
            seed.files(&id)?
                .into_iter()
                .filter(|file| media_transfer::is_video(&file.path))
                .map(|file| file.index)
                .collect(),
        )?;
        seed.start(&id)?;
        let deadline = Instant::now() + Duration::from_secs(15);
        while !seed.status(&id)?.complete {
            if Instant::now() >= deadline {
                return Err(Error::Timeout);
            }
            thread::sleep(Duration::from_millis(25));
        }
        Ok((seed, id))
    }

    fn leecher(&self) -> Result<(Engine, TorrentId)> {
        let leecher = engine(self.root.path(), "leecher")?;
        let id = leecher.import_torrent(self.meta.clone())?;
        Ok((leecher, id))
    }
}

pub(super) fn open(video: &Path) -> Result<LoopbackPlayback> {
    let fixture = Fixture::new(video)?;
    let (seed, _) = fixture.seed()?;
    let (leecher, id) = fixture.leecher()?;
    let index = leecher
        .files(&id)?
        .into_iter()
        .find(|file| file.path == "fixture/movie.mp4")
        .ok_or_else(|| Error::Invalid("selected fixture video is missing".into()))?
        .index;
    let playback = TorrentPlayback::open(leecher.clone(), id.clone(), index)?;
    leecher.connect_loopback_peer(&id, seed.listen_port()?)?;
    Ok(LoopbackPlayback {
        playback,
        _seed: seed,
        _root: fixture.root,
    })
}

pub(super) fn seed_until_stdin_closes(video: &Path) -> Result<()> {
    let fixture = Fixture::new(video)?;
    let (seed, id) = fixture.seed()?;
    let index = seed
        .files(&id)?
        .into_iter()
        .find(|file| file.path == "fixture/movie.mp4")
        .ok_or_else(|| Error::Invalid("fixture video is missing".into()))?
        .index;
    println!(
        "{} {} {}",
        seed.listen_port()?,
        id.0.trim_start_matches("v2-"),
        index
    );
    std::io::copy(&mut std::io::stdin().lock(), &mut std::io::sink())?;
    Ok(())
}
#[cfg(test)]
mod tests {
    use super::*;
    use media_transfer::Cancellation;

    #[test]
    fn selected_bytes_come_from_controlled_peer() {
        let root = tempfile::tempdir().unwrap();
        let video = root.path().join("input");
        let bytes: Vec<_> = (0..100_000).map(|i| (i % 251) as u8).collect();
        fs::write(&video, &bytes).unwrap();
        let fixture = open(&video).unwrap();
        assert_eq!(fixture.playback.size(), bytes.len() as u64);
        assert_eq!(
            fixture.playback.read(80_000, 20_000).unwrap(),
            bytes[80_000..]
        );
        assert_eq!(fixture.playback.read(100, 900).unwrap(), bytes[100..1000]);
    }

    #[test]
    fn blocked_read_can_be_cancelled_and_drop_releases_only_playback_interest() {
        let root = tempfile::tempdir().unwrap();
        let video = root.path().join("input");
        fs::write(&video, [48; 32768]).unwrap();
        let fixture = Fixture::new(&video).unwrap();
        let (engine, id) = fixture.leecher().unwrap();
        let files = engine.files(&id).unwrap();
        let index = |name| files.iter().find(|file| file.path == name).unwrap().index;
        let selected = index("fixture/movie.mp4");
        let durable = index("fixture/other.mp4");
        assert!(
            TorrentPlayback::open(engine.clone(), id.clone(), index("fixture/readme.txt")).is_err()
        );
        engine.select_download(&id, vec![durable]).unwrap();
        let playback = TorrentPlayback::open(engine.clone(), id.clone(), selected).unwrap();
        assert!(playback.read(0, 0).is_err());
        assert!(playback.read(32768, 1).is_err());
        thread::scope(|scope| {
            let (send, receive) = std::sync::mpsc::channel();
            let input = &playback;
            scope.spawn(move || send.send(input.read(0, 128)).unwrap());
            assert!(matches!(
                receive.recv_timeout(Duration::from_millis(150)),
                Err(std::sync::mpsc::RecvTimeoutError::Timeout)
            ));
            playback.cancel();
            assert!(matches!(
                receive.recv_timeout(Duration::from_secs(2)).unwrap(),
                Err(Error::Cancelled)
            ));
        });
        drop(playback);
        let read =
            |file| engine.read_range(&id, file, 0, 128, Duration::ZERO, &Cancellation::default());
        assert!(matches!(read(selected), Err(Error::Invalid(_))));
        assert!(matches!(read(durable), Err(Error::Timeout)));
        assert_eq!(engine.jobs().unwrap()[0].selected, [durable]);
    }
}
