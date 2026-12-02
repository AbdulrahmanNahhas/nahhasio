//! Private native byte-range gateway. No browser access, paths, URLs or execution.
use axum::{
    Router,
    body::Body,
    extract::{Path, State},
    http::{HeaderMap, Method, StatusCode, header},
    response::Response,
    routing::get,
};
use media_transfer::{Cancellation, Engine, File, PlaybackLease, TorrentId, http::VerifiedStream};
use std::io;
use subtle::ConstantTimeEq;
use tokio::sync::oneshot;

#[derive(Clone)]
struct Target {
    stream: VerifiedStream,
    token: String,
    host: String,
    #[cfg(feature = "native-diagnostics")]
    trace: bool,
}

pub struct Gateway {
    pub id: TorrentId,
    pub file: File,
    endpoint: String,
    cancel: Cancellation,
    shutdown: Option<oneshot::Sender<()>>,
    lease: Option<PlaybackLease>,
    runtime: tokio::runtime::Handle,
}

impl Gateway {
    pub async fn start(
        engine: Engine,
        id: TorrentId,
        file: File,
        lease: PlaybackLease,
    ) -> io::Result<Self> {
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0)).await?;
        let host = listener.local_addr()?.to_string();
        let mut entropy = [0u8; 32];
        getrandom::fill(&mut entropy)
            .map_err(|_| io::Error::other("Could not create native stream capability"))?;
        let token = hex::encode(entropy);
        let endpoint = format!("http://{host}/video/{token}");
        let cancel = Cancellation::default();
        let trace = cfg!(feature = "native-diagnostics")
            && std::env::args_os().any(|arg| arg == "--torrent-smoke");
        let target = Target {
            stream: VerifiedStream::new(engine, id.clone(), file.clone(), cancel.clone(), 8, trace),
            token,
            host,
            #[cfg(feature = "native-diagnostics")]
            trace,
        };
        let router = Router::new()
            .route("/video/{capability}", get(serve))
            .with_state(target);
        let (shutdown, stopped) = oneshot::channel();
        tokio::spawn(async move {
            let _ = axum::serve(listener, router)
                .with_graceful_shutdown(async {
                    let _ = stopped.await;
                })
                .await;
        });
        Ok(Self {
            id,
            file,
            endpoint,
            cancel,
            shutdown: Some(shutdown),
            lease: Some(lease),
            runtime: tokio::runtime::Handle::current(),
        })
    }
    pub fn endpoint(&self) -> &str {
        &self.endpoint
    }
}
impl Drop for Gateway {
    fn drop(&mut self) {
        self.cancel.cancel();
        if let Some(shutdown) = self.shutdown.take() {
            let _ = shutdown.send(());
        }
        // Releasing a lease can wait on the bounded engine queue; never do that on GTK.
        if let Some(lease) = self.lease.take() {
            self.runtime.spawn_blocking(move || drop(lease));
        }
    }
}

async fn serve(
    State(target): State<Target>,
    Path(token): Path<String>,
    method: Method,
    headers: HeaderMap,
) -> Response {
    if headers.contains_key(header::ORIGIN)
        || headers
            .get(header::HOST)
            .and_then(|value| value.to_str().ok())
            != Some(target.host.as_str())
        || token.len() != target.token.len()
        || !bool::from(token.as_bytes().ct_eq(target.token.as_bytes()))
    {
        #[cfg(feature = "native-diagnostics")]
        if target.trace {
            eprintln!("torrent-smoke: gateway rejected request");
        }
        return response(StatusCode::FORBIDDEN, Body::empty());
    }
    target.stream.serve(method, headers, ())
}

fn response(status: StatusCode, body: Body) -> Response {
    let mut response = Response::new(body);
    *response.status_mut() = status;
    response
}
