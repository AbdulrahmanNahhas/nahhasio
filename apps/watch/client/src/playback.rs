use crate::{
    connection::Session,
    sources::{Input, PlaybackFailure, Source},
};
use rune::{
    NativeSurface, Waker,
    native_surface::{
        ByteFrame, Format, GpuFrame, PlaneRecycler,
        linux::{Dmabuf, DmabufBuffer, DmabufPlane},
    },
};
use std::{
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
        mpsc::{self, Receiver, SyncSender},
    },
    thread::{self, Thread},
    time::{Duration, Instant},
};
use watch_mpv::{Command, Frame, Player, Status};

#[derive(Clone, Copy, Default)]
pub enum Phase {
    #[default]
    Preparing,
    Playing(Status),
    Failed(PlaybackFailure),
}

pub struct Playback {
    pub target: Option<crate::sources::Target>,
    pub surface: NativeSurface,
    pub phase: Phase,
    pub scrub: Option<f32>,
    pending: Arc<Mutex<Option<Phase>>>,
    commands: SyncSender<Command>,
    stopped: Arc<AtomicBool>,
    thread: Thread,
}

impl Playback {
    pub fn start(
        source: Source,
        session: Option<Session>,
        wake: Waker,
        target: Option<crate::sources::Target>,
    ) -> Self {
        let surface = NativeSurface::new();
        surface.set_waker(wake.clone());
        let (commands, rx) = mpsc::sync_channel(16);
        let stopped = Arc::new(AtomicBool::new(false));
        let pending = Arc::new(Mutex::new(None));
        let started = Instant::now();
        let metrics = std::env::var_os("NAHHAS_PLAYER_METRICS").map(|_| {
            let stats = Arc::new(Mutex::new(FrameStats::default()));
            let observer = stats.clone();
            surface.set_observer(Arc::new(move |timing| {
                if let Some(end) = timing.completed_at {
                    observer
                        .lock()
                        .unwrap()
                        .complete(timing.frame_id, end.duration_since(started));
                }
            }));
            stats
        });
        let worker = Worker {
            surface: surface.clone(),
            stopped: stopped.clone(),
            rx,
            wake,
            pending: pending.clone(),
            started,
            metrics,
        };
        let handle = thread::spawn(move || {
            if let Err(failure) = worker.run(source, session)
                && !worker.cancelled()
            {
                worker.surface.clear();
                worker.report(Phase::Failed(failure));
            }
        });
        Self {
            target,
            surface,
            phase: Phase::Preparing,
            scrub: None,
            pending,
            commands,
            stopped,
            thread: handle.thread().clone(),
        }
    }

    pub fn send(&self, command: Command) {
        if self.commands.try_send(command).is_ok() {
            self.thread.unpark();
        }
    }

    pub fn poll(&mut self) -> bool {
        if let Some(update) = self.pending.lock().unwrap().take() {
            self.phase = update;
            true
        } else {
            // NativeSurface wakes the renderer independently of control updates.
            false
        }
    }
}

impl Drop for Playback {
    fn drop(&mut self) {
        self.stopped.store(true, Ordering::Release);
        self.thread.unpark();
        self.surface.clear();
    }
}

struct Worker {
    surface: NativeSurface,
    stopped: Arc<AtomicBool>,
    rx: Receiver<Command>,
    wake: Waker,
    pending: Arc<Mutex<Option<Phase>>>,
    started: Instant,
    metrics: Option<Arc<Mutex<FrameStats>>>,
}

#[derive(Default, Clone, Copy)]
struct FrameStats {
    last_id: u64,
    unique: u64,
    first: Duration,
    last: Duration,
    longest_gap: Duration,
}

impl FrameStats {
    fn complete(&mut self, id: u64, elapsed: Duration) {
        if id <= self.last_id {
            return;
        }
        if self.unique == 0 {
            self.first = elapsed;
        } else {
            self.longest_gap = self.longest_gap.max(elapsed.saturating_sub(self.last));
        }
        self.last_id = id;
        self.last = elapsed;
        self.unique += 1;
    }
}

#[test]
fn completion_counts_ignore_repaints_and_late_callbacks() {
    let mut stats = FrameStats::default();
    for (id, ms) in [(2, 80), (2, 92), (1, 104), (4, 113), (5, 139)] {
        stats.complete(id, Duration::from_millis(ms));
    }
    assert_eq!(stats.unique, 3);
    assert_eq!(stats.first.as_millis(), 80);
    assert_eq!(stats.longest_gap.as_millis(), 33);
}

fn render_node() -> Option<String> {
    if std::env::var_os("NAHHAS_PLAYER_SOFTWARE").is_some() {
        return None;
    }
    let entry = std::fs::read_dir("/sys/class/drm")
        .ok()?
        .flatten()
        .find(|e| {
            e.file_name().to_string_lossy().starts_with("renderD")
                && e.path()
                    .join("device/driver")
                    .canonicalize()
                    .is_ok_and(|p| {
                        p.ends_with("amdgpu") || p.ends_with("i915") || p.ends_with("xe")
                    })
        })?;
    Some(format!("/dev/dri/{}", entry.file_name().to_str()?))
}

struct Slot {
    id: u32,
    pool: SyncSender<(u32, Vec<u8>)>,
    owner: Thread,
}

impl Slot {
    fn release(&self, bytes: Vec<u8>) {
        let _ = self.pool.try_send((self.id, bytes));
        self.owner.unpark();
    }
}

impl PlaneRecycler for Slot {
    fn recycle(&self, [bytes, _]: [Vec<u8>; 2]) {
        self.release(bytes);
    }
}

impl Worker {
    fn cancelled(&self) -> bool {
        self.stopped.load(Ordering::Acquire)
    }

    fn report(&self, phase: Phase) {
        let mut pending = self.pending.lock().unwrap();
        if self.cancelled() {
            return;
        }
        *pending = Some(phase);
        drop(pending);
        (self.wake)();
    }

    fn run(&self, source: Source, session: Option<Session>) -> Result<(), PlaybackFailure> {
        let input = source.open(session, self.stopped.clone())?;
        if self.cancelled() {
            return Ok(());
        }
        let (finish, wait) = mpsc::channel::<()>();
        if let Some(lease) = input.lease.as_ref()
            && !lease.renew(input.size)
        {
            return Err(PlaybackFailure::LeaseExpired);
        }
        thread::scope(|scope| {
            if let Some(lease) = &input.lease {
                let owner = thread::current();
                let stopped = &self.stopped;
                let pending = &self.pending;
                let wake = &self.wake;
                let benchmark = self.metrics.is_some();
                scope.spawn(move || {
                    while wait.recv_timeout(Duration::from_secs(12))
                        == Err(mpsc::RecvTimeoutError::Timeout)
                    {
                        if stopped.load(Ordering::Acquire) {
                            break;
                        }
                        let renewed = lease.renew(input.size);
                        if benchmark {
                            eprintln!("watch-lease renewed={renewed}");
                        }
                        if !renewed {
                            stopped.store(true, Ordering::Release);
                            *pending.lock().unwrap() =
                                Some(Phase::Failed(PlaybackFailure::LeaseExpired));
                            wake();
                            owner.unpark();
                            break;
                        }
                    }
                });
            }
            let result = self.play(&input);
            drop(finish);
            self.surface.clear();
            result.ok_or(PlaybackFailure::Video)
        })
    }

    fn play(&self, input: &Input) -> Option<()> {
        let mut device = render_node();
        let mut count = 0u64;
        let muted = std::env::var_os("NAHHAS_PLAYER_MUTE").is_some();
        loop {
            let reader = input.read.clone();
            let Some(mut player) = Player::open(
                input.size,
                Box::new(move |offset, len| reader(offset, len)),
                device.as_deref(),
                muted,
            ) else {
                device.take()?;
                continue;
            };
            let (pool, available) = mpsc::sync_channel(3);
            for i in 0..3 {
                pool.send((i, Vec::new())).ok()?;
            }
            let mut pending_frame = false;
            let mut last = Status::default();
            let mut next_metric = 1;
            let opened = Instant::now();
            let mut ready = false;
            while !self.cancelled() {
                for command in self.rx.try_iter() {
                    player.command(command);
                }
                let (s, changed) = player.tick()?;
                pending_frame |= changed;
                if pending_frame && let Ok((id, bytes)) = available.try_recv() {
                    let slot = Slot {
                        id,
                        pool: pool.clone(),
                        owner: thread::current(),
                    };
                    if self.surface.last_error().is_some() && device.is_some() {
                        break;
                    }
                    let Some(frame) = player.render(id, bytes) else {
                        break;
                    };
                    count += 1;
                    if self.publish(frame, slot, s, count).is_err() {
                        break;
                    }
                    pending_frame = false;
                    ready = true;
                    if let Some(metrics) = &self.metrics
                        && count >= next_metric
                    {
                        let (submitted, completed) = self.surface.counts();
                        let stats = *metrics.lock().unwrap();
                        eprintln!(
                            "watch-frame ms={} produced={count} submitted={submitted} completed={completed} unique={} first_ms={} max_gap_ms={} path={:?} hw={} position={:.2} audio={} sub={}",
                            self.started.elapsed().as_millis(),
                            stats.unique,
                            stats.first.as_millis(),
                            stats.longest_gap.as_millis(),
                            self.surface.last_import_path(),
                            s.hardware,
                            s.position,
                            s.audio,
                            s.subtitle
                        );
                        next_metric = count + 29;
                    }
                }
                if ready
                    && (last.width == 0
                        || last.paused != s.paused
                        || last.ended != s.ended
                        || last.audio != s.audio
                        || last.subtitle != s.subtitle
                        || last.buffering != s.buffering
                        || last.duration != s.duration
                        || (last.position * 5.0) as u64 != (s.position * 5.0) as u64)
                {
                    self.report(Phase::Playing(s));
                    last = s;
                }
                if ready {
                    thread::park();
                } else {
                    // An audio-only file can open successfully without ever producing video.
                    let remaining = Duration::from_secs(30).checked_sub(opened.elapsed())?;
                    thread::park_timeout(remaining);
                }
            }
            if self.cancelled() {
                return Some(());
            }
            // Retry once through software on EGL or DMA-BUF failure.
            device.take()?;
            self.surface.clear();
            self.surface.set_error(None);
        }
    }

    fn publish(&self, frame: Frame, slot: Slot, s: Status, id: u64) -> Result<(), String> {
        match frame {
            Frame::Bytes(bytes) => {
                let frame = ByteFrame::new(
                    s.width,
                    s.height,
                    Format::Bgrx,
                    Default::default(),
                    [bytes, Vec::new()],
                );
                self.surface
                    .push_bytes_with_recycler(frame, id, Arc::new(slot))
            }
            Frame::Dma(fd, stride) => {
                let plane = DmabufPlane {
                    fd,
                    offset: 0,
                    stride,
                    modifier: 0,
                };
                let buffer =
                    DmabufBuffer::new(plane, [s.width, s.height], u32::from_le_bytes(*b"XR24"))?;
                let gpu = GpuFrame::from_dmabuf(Dmabuf::new(Arc::new(buffer)))
                    .on_release(move || slot.release(Vec::new()));
                self.surface.push_gpu_frame(gpu, id)
            }
        }
    }
}
