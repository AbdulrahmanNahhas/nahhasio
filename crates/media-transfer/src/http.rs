//! Bounded HTTP delivery of verified pieces; callers own listener and authorization.
use crate::{Cancellation, Engine, File, TorrentId};
use axum::{
    body::Body,
    http::{HeaderMap, Method, StatusCode, header},
    response::Response,
};
use nahhasio_client_core::media_range::{self, ByteRange};
use std::{
    io,
    pin::Pin,
    sync::Arc,
    task::{Context, Poll},
    time::{Duration, Instant},
};
use tokio::sync::{OwnedSemaphorePermit, Semaphore, mpsc};
use tokio_stream::{Stream, wrappers::ReceiverStream};

const RANGE_WAIT: Duration = Duration::from_secs(15);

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
        let Ok(range) = self.requested_range(&headers) else {
            return unsatisfiable(self.file.size);
        };
        self.serve_stream(method, range, hold)
    }

    /// Small decoder reads are atomic: a caller gets a complete verified range or
    /// a retryable timeout, not a successful header and a truncated video body.
    pub async fn serve_decoder<Hold>(
        &self,
        method: Method,
        headers: HeaderMap,
        hold: Hold,
    ) -> Response
    where
        Hold: Clone + Send + 'static,
    {
        let Ok(range) = self.requested_range(&headers) else {
            return unsatisfiable(self.file.size);
        };
        if method != Method::GET || !range.partial || range.length > crate::MAX_RANGE as u64 {
            return self.serve_stream(method, range, hold);
        }
        self.read_decoder_range(range, hold, RANGE_WAIT).await
    }

    async fn read_decoder_range<Hold: Send + 'static>(
        &self,
        range: ByteRange,
        hold: Hold,
        wait: Duration,
    ) -> Response {
        if self.cancel.is_cancelled() {
            return response(StatusCode::GONE, Body::empty());
        }
        let Ok(permit) = self.readers.clone().try_acquire_owned() else {
            return response(StatusCode::SERVICE_UNAVAILABLE, Body::empty());
        };
        let cancel = Cancellation::child_of(&self.cancel);
        let guard = CancelReadOnDrop(cancel.clone());
        let engine = self.engine.clone();
        let id = self.id.clone();
        let file = self.file.index;
        let trace = self.trace;
        let result = tokio::task::spawn_blocking(move || {
            let _guard = (hold, permit);
            let started = trace.then(Instant::now);
            let result = engine.read_range(
                &id,
                file,
                range.offset,
                range.length as usize,
                wait,
                &cancel,
            );
            if let Some(started) = started {
                let elapsed = started.elapsed();
                if range.offset == 0 || elapsed >= Duration::from_millis(500) || result.is_err() {
                    let outcome = match &result {
                        Ok(_) => "complete",
                        Err(crate::Error::Timeout) => "timeout",
                        Err(crate::Error::Cancelled) => "cancelled",
                        _ => "failed",
                    };
                    let peers = if matches!(&result, Err(crate::Error::Timeout)) {
                        engine.status(&id).ok().map(|status| status.peers)
                    } else {
                        None
                    };
                    eprintln!(
                        "torrent-decoder: offset={} length={} elapsed_ms={} outcome={outcome} connected_peers={}",
                        range.offset,
                        range.length,
                        elapsed.as_millis(),
                        peers.map_or_else(|| "-".into(), |count| count.to_string()),
                    );
                }
            }
            result
        })
        .await;
        if self.cancel.is_cancelled() {
            return response(StatusCode::GONE, Body::empty());
        }
        drop(guard);
        match result {
            Ok(Ok(bytes)) if bytes.len() as u64 == range.length => {
                self.range_response(range, Body::from(bytes))
            }
            Ok(Err(crate::Error::Timeout)) => response(StatusCode::GATEWAY_TIMEOUT, Body::empty()),
            _ => response(StatusCode::SERVICE_UNAVAILABLE, Body::empty()),
        }
    }

    fn requested_range(
        &self,
        headers: &HeaderMap,
    ) -> Result<ByteRange, media_range::Unsatisfiable> {
        let raw = headers
            .get(header::RANGE)
            .map(|value| value.to_str())
            .transpose()
            .map_err(|_| media_range::Unsatisfiable)?;
        media_range::parse(raw, self.file.size)
    }

    fn serve_stream<Hold>(&self, method: Method, range: ByteRange, hold: Hold) -> Response
    where
        Hold: Clone + Send + 'static,
    {
        let target = self;
        if target.cancel.is_cancelled() {
            return response(StatusCode::GONE, Body::empty());
        }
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
                                RANGE_WAIT,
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
        self.range_response(range, body)
    }

    fn range_response(&self, range: ByteRange, body: Body) -> Response {
        let mut builder = Response::builder()
            .status(if range.partial {
                StatusCode::PARTIAL_CONTENT
            } else {
                StatusCode::OK
            })
            .header(header::ACCEPT_RANGES, "bytes")
            .header(header::CONTENT_LENGTH, range.length)
            .header(header::CONTENT_TYPE, "application/octet-stream")
            .header(header::CACHE_CONTROL, "no-store")
            .header("X-Content-Type-Options", "nosniff");
        if let Some(content_range) = range.content_range(self.file.size) {
            builder = builder.header(header::CONTENT_RANGE, content_range);
        }
        builder
            .body(body)
            .unwrap_or_else(|_| response(StatusCode::INTERNAL_SERVER_ERROR, Body::empty()))
    }
}

struct CancelReadOnDrop(Cancellation);
impl Drop for CancelReadOnDrop {
    fn drop(&mut self) {
        self.0.cancel();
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

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{NetworkPolicy, ffi};
    use std::fs;

    #[tokio::test]
    async fn decoder_range_times_out_before_headers_then_retries_successfully() {
        let root = tempfile::tempdir().unwrap();
        let input = root.path().join("input");
        fs::create_dir_all(input.join("fixture")).unwrap();
        let bytes = vec![37; 64 * 1024];
        fs::write(input.join("fixture/movie.mp4"), &bytes).unwrap();
        fs::write(input.join("fixture/readme.txt"), [0; 32]).unwrap();
        let meta = ffi::fixture(input.to_str().unwrap(), 1).unwrap();
        let open = |name| {
            let dir = root.path().join(name);
            Engine::open_with_network(
                dir.join("state"),
                dir.join("payload"),
                NetworkPolicy::LoopbackOnly,
            )
            .unwrap()
        };
        let reader = open("reader");
        let id = reader.import_torrent(meta.clone()).unwrap();
        let file = reader
            .files(&id)
            .unwrap()
            .into_iter()
            .find(|file| file.path == "fixture/movie.mp4")
            .unwrap();
        let _lease = reader.playback_lease(&id, vec![file.index]).unwrap();
        reader.start(&id).unwrap();
        let stream = VerifiedStream::new(
            reader.clone(),
            id.clone(),
            file.clone(),
            Cancellation::default(),
            1,
            false,
        );
        let range = media_range::parse(Some("bytes=7-4102"), file.size).unwrap();
        let stalled = stream
            .read_decoder_range(range, (), Duration::from_millis(100))
            .await;
        assert_eq!(stalled.status(), StatusCode::GATEWAY_TIMEOUT);
        assert!(!stalled.headers().contains_key(header::CONTENT_RANGE));

        let seed = open("seed");
        seed.import_torrent(meta).unwrap();
        let destination = root
            .path()
            .join("seed/payload")
            .join(&id.0)
            .join(&file.path);
        fs::create_dir_all(destination.parent().unwrap()).unwrap();
        fs::write(destination, &bytes).unwrap();
        drop(seed);
        let seed = open("seed");
        seed.select_download(&id, vec![file.index]).unwrap();
        seed.start(&id).unwrap();
        reader
            .connect_loopback_peer(&id, seed.listen_port().unwrap())
            .unwrap();
        let mut headers = HeaderMap::new();
        headers.insert(header::RANGE, "bytes=7-4102".parse().unwrap());
        let ready = stream.serve_decoder(Method::GET, headers, ()).await;
        assert_eq!(ready.status(), StatusCode::PARTIAL_CONTENT);
        assert_eq!(ready.headers()[header::CONTENT_RANGE], "bytes 7-4102/65536");
        let body = axum::body::to_bytes(ready.into_body(), 4096).await.unwrap();
        assert_eq!(&body[..], &bytes[7..4103]);
    }
}
