use media_transfer::{Engine, Error, NetworkPolicy, Result, TorrentId, fixture_metainfo};
use std::{
    fs,
    path::{Path, PathBuf},
    thread,
    time::{Duration, Instant},
};
use tempfile::TempDir;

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
}

fn seed_until_stdin_closes(video: &Path) -> Result<()> {
    let fixture = Fixture::new(video)?;
    let (seed, id) = fixture.seed()?;
    let files = seed.files(&id)?;
    let index = |name| {
        files
            .iter()
            .find(|file| file.path == name)
            .map(|file| file.index)
            .ok_or_else(|| Error::Invalid("fixture video is missing".into()))
    };
    println!(
        "{} {} {} {}",
        seed.listen_port()?,
        id.0.trim_start_matches("v2-"),
        index("fixture/movie.mp4")?,
        index("fixture/other.mp4")?,
    );
    std::io::copy(&mut std::io::stdin().lock(), &mut std::io::sink())?;
    Ok(())
}

fn main() -> Result<()> {
    let mut args = std::env::args_os().skip(1);
    let video = args
        .next()
        .ok_or_else(|| Error::Invalid("generated video path required".into()))?;
    if args.next().is_some() {
        return Err(Error::Invalid(
            "only a generated video path is accepted".into(),
        ));
    }
    seed_until_stdin_closes(Path::new(&video))
}
