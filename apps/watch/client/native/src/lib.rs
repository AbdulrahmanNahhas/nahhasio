//! Linux libmpv boundary. The owner and GL context stay on the playback thread.

use std::{
    ffi::{CString, c_char, c_void},
    os::fd::{FromRawFd, OwnedFd},
    ptr::NonNull,
    thread::{self, Thread},
};

pub type ReadAt = Box<dyn Fn(u64, usize) -> Option<Vec<u8>> + Send + Sync>;

struct Callbacks {
    reader: ReadAt,
    owner: Thread,
}

unsafe extern "C" fn read(ctx: *const c_void, offset: u64, out: *mut u8, len: usize) -> bool {
    // SAFETY: the callback box lives until mpv_terminate_destroy joins all readers.
    let cb = unsafe { &*ctx.cast::<Callbacks>() };
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let Some(bytes) = (cb.reader)(offset, len) else {
            return false;
        };
        if bytes.len() != len {
            return false;
        }
        // SAFETY: stream_read provides a writable buffer of at least len bytes.
        unsafe { std::ptr::copy_nonoverlapping(bytes.as_ptr(), out, len) };
        true
    }))
    .unwrap_or(false)
}

unsafe extern "C" fn wake(ctx: *const c_void) {
    // SAFETY: both callback registrations are removed before the box drops.
    unsafe { &*ctx.cast::<Callbacks>() }.owner.unpark();
}

#[repr(C)]
#[derive(Default, Clone, Copy, PartialEq)]
pub struct Status {
    pub position: f64,
    pub duration: f64,
    pub audio: i64,
    pub subtitle: i64,
    pub paused: i32,
    pub buffering: i32,
    pub ended: i32,
    pub hardware: i32,
    pub width: u32,
    pub height: u32,
}

#[derive(Clone, Copy)]
pub enum Command {
    Pause,
    Forward,
    Back,
    Audio,
    Subtitle,
    Replay,
    Mute,
    Seek(f64),
}

unsafe extern "C" {
    fn watch_open(
        ctx: *const c_void,
        size: i64,
        read: unsafe extern "C" fn(*const c_void, u64, *mut u8, usize) -> bool,
        wake: unsafe extern "C" fn(*const c_void),
        device: *const c_char,
        muted: bool,
    ) -> *mut c_void;
    fn watch_close(player: *mut c_void);
    fn watch_tick(player: *mut c_void, status: *mut Status) -> i32;
    fn watch_command(player: *mut c_void, command: i32, seconds: f64);
    fn watch_render(
        player: *mut c_void,
        slot: u32,
        pixels: *mut u8,
        capacity: usize,
        stride: *mut u32,
    ) -> i32;
}

pub struct Player {
    ptr: NonNull<c_void>,
    _callbacks: Box<Callbacks>,
    status: Status,
}

pub enum Frame {
    Dma(OwnedFd, u32),
    Bytes(Vec<u8>),
}

impl Player {
    pub fn open(size: u64, reader: ReadAt, device: Option<&str>, muted: bool) -> Option<Self> {
        let size = i64::try_from(size).ok().filter(|n| *n > 0)?;
        let callbacks = Box::new(Callbacks {
            reader,
            owner: thread::current(),
        });
        let device = CString::new(device.unwrap_or("")).ok()?;
        // SAFETY: watch_open only retains the stable callback allocation. On failure it
        // tears down the handle synchronously. NonNull keeps the owner thread-affine.
        let ptr = unsafe {
            watch_open(
                (&*callbacks as *const Callbacks).cast(),
                size,
                read,
                wake,
                device.as_ptr(),
                muted,
            )
        };
        Some(Self {
            ptr: NonNull::new(ptr)?,
            _callbacks: callbacks,
            status: Status::default(),
        })
    }

    pub fn command(&mut self, command: Command) {
        let (command, seconds) = match command {
            Command::Pause => (0, 0.0),
            Command::Forward => (1, 0.0),
            Command::Back => (2, 0.0),
            Command::Audio => (3, 0.0),
            Command::Subtitle => (4, 0.0),
            Command::Replay => (5, 0.0),
            Command::Mute => (6, 0.0),
            Command::Seek(seconds) => (7, seconds),
        };
        // SAFETY: self exclusively owns the live player.
        unsafe { watch_command(self.ptr.as_ptr(), command, seconds) }
    }

    pub fn tick(&mut self) -> Option<(Status, bool)> {
        // SAFETY: status mirrors struct status, borrowed for this call only.
        let result = unsafe { watch_tick(self.ptr.as_ptr(), &mut self.status) };
        (result >= 0).then_some((self.status, result > 0))
    }

    pub fn render(&mut self, slot: u32, mut pixels: Vec<u8>) -> Option<Frame> {
        let mut stride = 0;
        let len = self.status.width as usize * self.status.height as usize * 4;
        if slot >= 3 || len == 0 || len > 1920 * 1080 * 4 {
            return None;
        }
        // SAFETY: watch_render checks capacity before writing. It returns -2 to request
        // a CPU buffer, -1 on failure, or transfers an owned descriptor on GPU success.
        let fd = unsafe {
            watch_render(
                self.ptr.as_ptr(),
                slot,
                std::ptr::null_mut(),
                0,
                &mut stride,
            )
        };
        if fd >= 0 {
            // SAFETY: gbm_bo_get_fd returns a new descriptor on every successful call.
            return Some(Frame::Dma(unsafe { OwnedFd::from_raw_fd(fd) }, stride));
        }
        if fd != -2 {
            return None;
        }
        pixels.resize(len, 0);
        // SAFETY: the mutable buffer is valid for len bytes until the call returns.
        let result = unsafe {
            watch_render(
                self.ptr.as_ptr(),
                slot,
                pixels.as_mut_ptr(),
                len,
                &mut stride,
            )
        };
        (result == -3).then_some(Frame::Bytes(pixels))
    }
}

impl Drop for Player {
    fn drop(&mut self) {
        // SAFETY: exactly one owner, with callbacks still alive throughout shutdown.
        unsafe { watch_close(self.ptr.as_ptr()) }
    }
}
