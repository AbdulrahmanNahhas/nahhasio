//! Explicit diagnostic feature: real loopback-only peers and native gateway, no catalog writes.
use crate::{
    media::ResolvedTarget, media_gateway::Gateway, media_range, player::Player,
    player_protocol::Command, torrent_addon,
};
use adw::prelude::*;
use axum::{
    Router,
    body::{Body, Bytes},
    extract::State,
    http::{HeaderMap, Method, StatusCode, header},
    response::Response,
    routing::get,
};
use gtk::{gdk, gio, glib, graphene};
use media_transfer::{Engine, File, NetworkPolicy, TorrentId};
use std::{
    cell::Cell,
    path::{Path, PathBuf},
    rc::Rc,
    sync::Arc,
    time::{Duration, Instant},
};

struct Fixture {
    _seed: Engine,
    engine: Engine,
    id: TorrentId,
    file: File,
    _directories: Vec<tempfile::TempDir>,
}

pub fn run() -> glib::ExitCode {
    let Some(path) = std::env::var_os("NAHHASIO_PLAY_FILE").map(PathBuf::from) else {
        eprintln!("torrent-smoke: NAHHASIO_PLAY_FILE must name a generated local fixture");
        return glib::ExitCode::FAILURE;
    };
    let Ok(runtime) = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
    else {
        eprintln!("torrent-smoke: Could not start fixture workers");
        return glib::ExitCode::FAILURE;
    };
    let runtime = Arc::new(runtime);
    let app = adw::Application::builder()
        .application_id("io.nahhasio.TorrentSmoke")
        .flags(gio::ApplicationFlags::NON_UNIQUE)
        .build();
    let passed = Rc::new(Cell::new(false));
    app.connect_activate({
        let passed = passed.clone();
        move |app| {
            let surface = gtk::Fixed::new();
            let window = adw::ApplicationWindow::builder()
                .application(app)
                .title("Nahhasio · torrent playback diagnostic")
                .content(&surface)
                .default_width(960)
                .default_height(600)
                .build();
            let player = Player::new(&window, &surface);
            window.present();
            let app = app.clone();
            let path = path.clone();
            let runtime = runtime.clone();
            let passed = passed.clone();
            glib::MainContext::default().spawn_local(async move {
                match compare(&player, &window, &surface, &runtime, path).await {
                    Ok(()) => {
                        passed.set(true);
                        eprintln!("torrent-smoke: PASS");
                    }
                    Err(error) => eprintln!("torrent-smoke: FAIL {error}"),
                }
                player.close();
                app.quit();
            });
        }
    });
    app.run_with_args(&["nahhasio-torrent-smoke"]);
    if passed.get() {
        glib::ExitCode::SUCCESS
    } else {
        glib::ExitCode::FAILURE
    }
}

async fn compare(
    player: &Rc<Player>,
    window: &adw::ApplicationWindow,
    surface: &gtk::Fixed,
    runtime: &tokio::runtime::Runtime,
    path: PathBuf,
) -> Result<(), String> {
    let (endpoint, http_task) = runtime
        .spawn({
            let path = path.clone();
            async move { start_http_fixture(&path).await }
        })
        .await
        .map_err(|_| "HTTP fixture task failed")??;
    let paintable = gtk::WidgetPaintable::new(Some(surface));
    let renderer = window.renderer().ok_or("GTK renderer is unavailable")?;

    let started = Instant::now();
    player.open_local(&path).map_err(|error| error.message)?;
    let local = check_startup(player, &paintable, &renderer, "local", started).await;
    player.close();

    let started = Instant::now();
    player
        .open_http_fixture(&endpoint)
        .map_err(|error| error.message)?;
    let http = check_startup(player, &paintable, &renderer, "http", started).await;
    player.close();
    drop(http_task);

    let fixture = runtime
        .spawn_blocking(move || prepare(&path))
        .await
        .map_err(|_| "Torrent fixture task failed")??;
    for label in ["torrent-cold", "torrent-reopen"] {
        let started = play_torrent(player, runtime, &fixture).await?;
        let result = check_startup(player, &paintable, &renderer, label, started).await;
        let result = match result {
            Ok(()) => check_seek(player, label).await,
            Err(error) => Err(error),
        };
        player.close();
        result?;
    }
    local.and(http)
}

async fn check_startup(
    player: &Player,
    paintable: &gtk::WidgetPaintable,
    renderer: &gtk::gsk::Renderer,
    label: &str,
    started: Instant,
) -> Result<(), String> {
    let session = player
        .snapshot()
        .session_id
        .ok_or("Missing fixture session")?;
    let mut reported_loaded = false;
    let mut reported_tracks = false;
    let mut reported_render = false;
    let mut sampled_render = 0;
    let mut samples = Vec::new();
    loop {
        let state = player.snapshot();
        if state.session_id.as_deref() != Some(&session) || state.source_kind.is_none() {
            return Err(format!("{label}: player session closed before startup"));
        }
        if let Some(error) = state.error {
            return Err(format!("{label}: {error}"));
        }
        let render_count = player.render_count();
        let elapsed = started.elapsed().as_millis();
        if player.file_loaded() && !reported_loaded {
            eprintln!("torrent-smoke: {label} file-loaded={elapsed}ms");
            reported_loaded = true;
        }
        if !state.tracks.is_empty() && !reported_tracks {
            eprintln!(
                "torrent-smoke: {label} tracks={} at {elapsed}ms",
                state.tracks.len()
            );
            reported_tracks = true;
        }
        if render_count > 0 && !reported_render {
            eprintln!("torrent-smoke: {label} first-render-call={elapsed}ms");
            reported_render = true;
        }
        if reported_loaded && samples.len() < 3 && render_count > sampled_render {
            sampled_render = render_count;
            if let Some(sample) = frame_sample(paintable, renderer)
                && !samples.contains(&sample)
            {
                if samples.is_empty() {
                    eprintln!("torrent-smoke: {label} first-visible-sample={elapsed}ms");
                }
                samples.push(sample);
            }
        }
        if state.position > 0.3 && reported_tracks && samples.len() == 3 {
            eprintln!(
                "torrent-smoke: {label} advancing={elapsed}ms visible-samples=3 render-calls={render_count} hwdec={:?}",
                state.hwdec
            );
            return Ok(());
        }
        if started.elapsed() >= Duration::from_secs(15) {
            return Err(format!(
                "{label}: startup timed out: position={:.2} duration={:.2} buffering={} tracks={} render-calls={render_count} visible-samples={}",
                state.position,
                state.duration,
                state.buffering,
                state.tracks.len(),
                samples.len()
            ));
        }
        glib::timeout_future(Duration::from_millis(100)).await;
    }
}

fn frame_sample(
    paintable: &gtk::WidgetPaintable,
    renderer: &gtk::gsk::Renderer,
) -> Option<glib::Bytes> {
    const SAMPLE: f32 = 64.0;
    let width = paintable.intrinsic_width() as f32;
    let height = paintable.intrinsic_height() as f32;
    if width < SAMPLE || height < SAMPLE {
        return None;
    }
    let snapshot = gtk::Snapshot::new();
    paintable.snapshot(&snapshot, f64::from(width), f64::from(height));
    let node = snapshot.to_node()?;
    let center = graphene::Rect::new(
        (width - SAMPLE) / 2.0,
        (height - SAMPLE) / 2.0,
        SAMPLE,
        SAMPLE,
    );
    let texture = renderer.render_texture(&node, Some(&center));
    let mut downloader = gdk::TextureDownloader::new(&texture);
    downloader.set_format(gdk::MemoryFormat::R8g8b8);
    let (pixels, _) = downloader.download_bytes();
    pixels.iter().any(|&value| value > 0).then_some(pixels)
}

async fn check_seek(player: &Rc<Player>, label: &str) -> Result<(), String> {
    let state = player.snapshot();
    let session_id = state.session_id.ok_or("Missing fixture session")?;
    let seconds = state.duration * 0.65;
    if !state.seekable || seconds <= state.position + 1.0 {
        return Err(format!("{label}: fixture must allow a forward seek"));
    }
    player
        .execute(Command::Seek {
            session_id: session_id.clone(),
            seconds,
            relative: false,
        })
        .await
        .map_err(|error| error.message)?;
    let started = Instant::now();
    while started.elapsed() < Duration::from_secs(15) {
        let state = player.snapshot();
        if state.session_id.as_deref() != Some(&session_id) || state.error.is_some() {
            return Err(format!("{label}: playback ended during seek"));
        }
        if state.position > seconds + 0.1 && !state.buffering {
            eprintln!(
                "torrent-smoke: {label} seek-recovery={}ms",
                started.elapsed().as_millis()
            );
            return Ok(());
        }
        glib::timeout_future(Duration::from_millis(100)).await;
    }
    Err(format!("{label}: playback did not resume after seeking"))
}

struct HttpFixture(tokio::task::JoinHandle<()>);

impl Drop for HttpFixture {
    fn drop(&mut self) {
        self.0.abort();
    }
}

async fn start_http_fixture(path: &Path) -> Result<(String, HttpFixture), String> {
    let metadata = tokio::fs::metadata(path)
        .await
        .map_err(|_| "Cannot inspect generated fixture")?;
    if !metadata.is_file() || !(1..=32 * 1024 * 1024).contains(&metadata.len()) {
        return Err("Generated fixture must be a regular file of 1 byte to 32 MiB".into());
    }
    let bytes = tokio::fs::read(path)
        .await
        .map_err(|_| "Cannot read generated fixture")?;
    let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
        .await
        .map_err(|_| "Cannot bind HTTP fixture")?;
    let host = listener
        .local_addr()
        .map_err(|_| "Cannot inspect fixture socket")?;
    let app = Router::new()
        .route("/video/fixture", get(http_fixture))
        .with_state(Bytes::from(bytes));
    let task = tokio::spawn(async move {
        let _ = axum::serve(listener, app).await;
    });
    Ok((format!("http://{host}/video/fixture"), HttpFixture(task)))
}

async fn http_fixture(State(bytes): State<Bytes>, method: Method, headers: HeaderMap) -> Response {
    let size = bytes.len() as u64;
    let raw = headers
        .get(header::RANGE)
        .and_then(|value| value.to_str().ok());
    let Ok(range) = media_range::parse(raw, size) else {
        return Response::builder()
            .status(StatusCode::RANGE_NOT_SATISFIABLE)
            .header(header::CONTENT_RANGE, format!("bytes */{size}"))
            .body(Body::empty())
            .unwrap();
    };
    let status = if range.partial {
        StatusCode::PARTIAL_CONTENT
    } else {
        StatusCode::OK
    };
    eprintln!(
        "torrent-smoke: http request {method} status={} offset={} length={}",
        status.as_u16(),
        range.offset,
        range.length
    );
    let mut response = Response::builder()
        .status(status)
        .header(header::CONTENT_TYPE, "application/octet-stream")
        .header(header::ACCEPT_RANGES, "bytes")
        .header(header::CONTENT_LENGTH, range.length);
    if let Some(content_range) = range.content_range(size) {
        response = response.header(header::CONTENT_RANGE, content_range);
    }
    let body = if method == Method::HEAD {
        Body::empty()
    } else {
        Body::from(bytes.slice(range.offset as usize..(range.offset + range.length) as usize))
    };
    response.body(body).unwrap()
}

async fn play_torrent(
    player: &Rc<Player>,
    runtime: &tokio::runtime::Runtime,
    fixture: &Fixture,
) -> Result<Instant, String> {
    let title = "Native torrent diagnostic".to_owned();
    player
        .execute(Command::Preview {
            title: title.clone(),
        })
        .await
        .map_err(|error| error.message)?;
    let session = player
        .snapshot()
        .session_id
        .ok_or("Missing diagnostic player session")?;
    let engine = fixture.engine.clone();
    let id = fixture.id.clone();
    let file = fixture.file.clone();
    let gateway = runtime
        .spawn(async move {
            let lease_engine = engine.clone();
            let lease_id = id.clone();
            let index = file.index;
            let lease = tokio::task::spawn_blocking(move || {
                lease_engine.playback_lease(&lease_id, vec![index])
            })
            .await
            .map_err(|_| "Could not create diagnostic playback lease")?
            .map_err(|_| "Could not select diagnostic media")?;
            Gateway::start(engine, id, file, lease)
                .await
                .map_err(|_| "Could not bind diagnostic gateway")
        })
        .await
        .map_err(|_| "Could not start diagnostic gateway")??;
    let started = Instant::now();
    player
        .play_torrent(
            &session,
            ResolvedTarget {
                poster_id: None,
                work_id: "00000000-0000-4000-8000-000000000000".into(),
                installment_id: "00000000-0000-4000-8000-000000000001".into(),
                episode_id: None,
                work_title: title.clone(),
                title,
                search: torrent_addon::Search {
                    imdb_id: "tt0000000".into(),
                    kind: torrent_addon::Kind::Movie,
                    season: None,
                    episode: None,
                },
            },
            gateway,
        )
        .map_err(|error| error.message)?;
    Ok(started)
}

fn prepare(path: &Path) -> Result<Fixture, String> {
    let directories: Vec<tempfile::TempDir> = (0..5)
        .map(|_| tempfile::tempdir())
        .collect::<Result<_, _>>()
        .map_err(|_| "Could not create private fixture directories")?;
    let input = directories[0].path().join("fixture");
    std::fs::create_dir(&input).map_err(|_| "Fixture directory is unavailable")?;
    std::fs::copy(path, input.join("movie.mp4")).map_err(|_| "Generated fixture is unavailable")?;
    std::fs::write(input.join("readme.txt"), [b'x'; 32])
        .map_err(|_| "Fixture sidecar is unavailable")?;
    let meta = media_transfer::fixture_metainfo(directories[0].path(), 3)
        .map_err(|_| "Could not encode hybrid fixture")?;
    let seed = Engine::open_with_network(
        directories[1].path(),
        directories[2].path(),
        NetworkPolicy::LoopbackOnly,
    )
    .map_err(|_| "Could not start loopback seeder")?;
    let id = seed
        .import_torrent(meta)
        .map_err(|_| "Could not import fixture")?;
    let payload = directories[2].path().join(&id.0).join("fixture");
    std::fs::create_dir_all(&payload).map_err(|_| "Seeder storage is unavailable")?;
    std::fs::copy(input.join("movie.mp4"), payload.join("movie.mp4"))
        .map_err(|_| "Could not stage seeder media")?;
    std::fs::copy(input.join("readme.txt"), payload.join("readme.txt"))
        .map_err(|_| "Could not stage seeder sidecar")?;
    // Restore only after staging so the engine's asynchronous storage check sees all bytes.
    drop(seed);
    let seed = Engine::open_with_network(
        directories[1].path(),
        directories[2].path(),
        NetworkPolicy::LoopbackOnly,
    )
    .map_err(|_| "Could not restore loopback seeder")?;
    let files = seed
        .files(&id)
        .map_err(|_| "Could not validate fixture files")?;
    seed.select_download(
        &id,
        files
            .iter()
            .filter(|file| media_transfer::is_video(&file.path))
            .map(|file| file.index)
            .collect(),
    )
    .map_err(|_| "Could not select fixture")?;
    seed.start(&id)
        .map_err(|_| "Could not start fixture verification")?;
    let deadline = Instant::now() + Duration::from_secs(15);
    loop {
        if seed
            .status(&id)
            .map_err(|_| "Could not inspect fixture")?
            .complete
        {
            break;
        }
        if Instant::now() >= deadline {
            return Err("Seeder hash verification timed out".into());
        }
        std::thread::sleep(Duration::from_millis(50));
    }
    let engine = Engine::open_with_network(
        directories[3].path(),
        directories[4].path(),
        NetworkPolicy::LoopbackOnly,
    )
    .map_err(|_| "Could not start loopback leecher")?;
    let hash =
        id.0.strip_prefix("v2-")
            .ok_or("Hybrid fixture has no v2 hash")?;
    let magnet_started = Instant::now();
    let target_id = engine
        .import_magnet(format!("magnet:?xt=urn:btmh:1220{hash}"))
        .map_err(|_| "Could not import leecher magnet")?;
    engine
        .start(&target_id)
        .map_err(|_| "Could not start loopback transfer")?;
    engine
        .connect_loopback_peer(
            &target_id,
            seed.listen_port()
                .map_err(|_| "Seeder port is unavailable")?,
        )
        .map_err(|_| "Could not connect controlled peers")?;
    let files = loop {
        match engine.files(&target_id) {
            Ok(files) => break files,
            Err(media_transfer::Error::Native(message)) if message == "metadata pending" => {
                if magnet_started.elapsed() >= Duration::from_secs(30) {
                    return Err("Leecher magnet metadata timed out".into());
                }
                std::thread::sleep(Duration::from_millis(50));
            }
            Err(_) => return Err("Could not inspect leecher files".into()),
        }
    };
    eprintln!(
        "torrent-smoke: magnet-to-metadata={}ms",
        magnet_started.elapsed().as_millis()
    );
    let file = files
        .into_iter()
        .find(|file| file.path.ends_with("movie.mp4"))
        .ok_or("Fixture has no video")?;
    Ok(Fixture {
        _seed: seed,
        engine,
        id: target_id,
        file,
        _directories: directories,
    })
}
