//! Bounded HTTP delivery of verified pieces; callers own listener and authorization.
use crate::{Cancellation, Engine, File, TorrentId};
use axum::{
    body::Body,
    http::{HeaderMap, Method, StatusCode, header},
    response::Response,
};
use nahhasio_client_core::media_range;
use std::{
    io,
    pin::Pin,
    sync::Arc,
    task::{Context, Poll},
    time::{Duration, Instant},
};
use tokio::sync::{OwnedSemaphorePermit, Semaphore, mpsc};
use tokio_stream::{Stream, wrappers::ReceiverStream};

#[derive(Clone)]
pub struct VerifiedStream {
    engine: Engine,
    id: TorrentId,
    file: File,
    cancel: Cancellation,
    readers: Arc<Semaphore>,
    trace: bool,
}

impl VerifiedStream {
    pub fn new(
        engine: Engine,
        id: TorrentId,
        file: File,
        cancel: Cancellation,
        readers: usize,
        trace: bool,
    ) -> Self {
        Self {
            engine,
            id,
            file,
            cancel,
            readers: Arc::new(Semaphore::new(readers)),
            trace,
        }
    }

    /// The caller authenticates before exposing headers and revokes through the
    /// cancellation token. Keep the payload owner alive even during a blocking read.
    pub fn serve<Hold>(&self, method: Method, headers: HeaderMap, hold: Hold) -> Response
    where
        Hold: Clone + Send + 'static,
    {
        let target = self;
        if target.cancel.is_cancelled() {
            return response(StatusCode::GONE, Body::empty());
        }
        let raw = match headers.get(header::RANGE) {
            Some(value) => match value.to_str() {
                Ok(value) => Some(value),
                Err(_) => return unsatisfiable(target.file.size),
            },
            None => None,
        };
        let range = match media_range::parse(raw, target.file.size) {
            Ok(range) => range,
            Err(_) => return unsatisfiable(target.file.size),
        };
        let status = if range.partial {
            StatusCode::PARTIAL_CONTENT
        } else {
            StatusCode::OK
        };
        if target.trace {
            eprintln!(
                "torrent-smoke: gateway request {method} status={} offset={} length={}",
                status.as_u16(),
                range.offset,
                range.length
            );
        }
        let body = if method == Method::HEAD || range.length == 0 {
            Body::empty()
        } else {
            let Ok(permit) = target.readers.clone().try_acquire_owned() else {
                return response(StatusCode::SERVICE_UNAVAILABLE, Body::empty());
            };
            let cancel = Cancellation::child_of(&target.cancel);
            let (send, receive) = mpsc::channel(2);
            tokio::spawn({
                let cancel = cancel.clone();
                let target = target.clone();
                async move {
                    let mut offset = range.offset;
                    let mut remaining = range.length;
                    while remaining > 0 && !cancel.is_cancelled() && !target.cancel.is_cancelled() {
                        let length = remaining.min(crate::MAX_RANGE as u64) as usize;
                        let engine = target.engine.clone();
                        let id = target.id.clone();
                        let file = target.file.index;
                        let read_cancel = cancel.clone();
                        let read_started = target.trace.then(Instant::now);
                        let guard = hold.clone();
                        let task = tokio::task::spawn_blocking(move || {
                            let result = engine.read_range(
                                &id,
                                file,
                                offset,
                                length,
                                Duration::from_secs(15),
                                &read_cancel,
                            );
                            drop(engine);
                            drop(guard);
                            result
                        });
                        let result = tokio::select! {
                            _ = send.closed() => { cancel.cancel(); break; }
                            result = task => result,
                        };
                        if let Some(started) = read_started {
                            eprintln!(
                                "torrent-smoke: gateway read offset={offset} length={length} time={}ms outcome={}",
                                started.elapsed().as_millis(),
                                match &result {
                                    Ok(Ok(bytes)) if bytes.len() == length => "complete",
                                    Ok(Err(crate::Error::Cancelled)) => "cancelled",
                                    Ok(Err(crate::Error::Timeout)) => "timeout",
                                    _ => "failed",
                                }
                            );
                        }
                        let bytes = match result {
                            Ok(Ok(bytes)) if bytes.len() == length && !cancel.is_cancelled() => {
                                bytes
                            }
                            _ => {
                                let _ = send
                                    .send(Err(io::Error::other(
                                        "Verified media range is unavailable",
                                    )))
                                    .await;
                                break;
                            }
                        };
                        if send.send(Ok(bytes)).await.is_err() {
                            cancel.cancel();
                            break;
                        }
                        offset += length as u64;
                        remaining -= length as u64;
                    }
                    drop(target);
                    drop(hold);
                }
            });
            Body::from_stream(ResponseStream {
                receiver: ReceiverStream::new(receive),
                cancel,
                cancelled: false,
                _permit: permit,
            })
        };
        let mut builder = Response::builder()
            .status(status)
            .header(header::ACCEPT_RANGES, "bytes")
            .header(header::CONTENT_LENGTH, range.length)
            .header(header::CONTENT_TYPE, "application/octet-stream")
            .header(header::CACHE_CONTROL, "no-store")
            .header("X-Content-Type-Options", "nosniff");
        if let Some(content_range) = range.content_range(target.file.size) {
            builder = builder.header(header::CONTENT_RANGE, content_range);
        }
        builder
            .body(body)
            .unwrap_or_else(|_| response(StatusCode::INTERNAL_SERVER_ERROR, Body::empty()))
    }
}

struct ResponseStream {
    receiver: ReceiverStream<Result<Vec<u8>, io::Error>>,
    cancel: Cancellation,
    cancelled: bool,
    _permit: OwnedSemaphorePermit,
}
impl Stream for ResponseStream {
    type Item = Result<Vec<u8>, io::Error>;
    fn poll_next(self: Pin<&mut Self>, context: &mut Context<'_>) -> Poll<Option<Self::Item>> {
        let stream = self.get_mut();
        if stream.cancel.is_cancelled() {
            if stream.cancelled {
                return Poll::Ready(None);
            }
            stream.cancelled = true;
            return Poll::Ready(Some(Err(io::Error::other("Playback ended"))));
        }
        Pin::new(&mut stream.receiver).poll_next(context)
    }
}
impl Drop for ResponseStream {
    fn drop(&mut self) {
        self.cancel.cancel();
    }
}

fn response(status: StatusCode, body: Body) -> Response {
    let mut response = Response::new(body);
    *response.status_mut() = status;
    response
}
fn unsatisfiable(length: u64) -> Response {
    Response::builder()
        .status(StatusCode::RANGE_NOT_SATISFIABLE)
        .header(header::CONTENT_RANGE, format!("bytes */{length}"))
        .body(Body::empty())
        .unwrap_or_else(|_| response(StatusCode::INTERNAL_SERVER_ERROR, Body::empty()))
}
