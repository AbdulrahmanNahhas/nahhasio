mod admin;
mod auth;
mod catalog;
mod database;
mod media;
mod subtitles;
mod torrent;
use axum::{
    Json, Router,
    extract::State,
    http::{HeaderMap, StatusCode, header},
    response::{IntoResponse, Response},
    routing::get,
};
pub use media::run_worker as run_media_worker;
use serde::Serialize;
use sqlx::PgPool;
use tower_http::trace::{DefaultOnFailure, DefaultOnRequest, DefaultOnResponse, TraceLayer};

/// Sessions default to read-only. Authorized mutation transactions explicitly opt into writes.
pub fn database_pool(database_url: &str) -> Result<PgPool, sqlx::Error> {
    nahhasio_catalog::database_pool(database_url, 5)
}

pub fn router(pool: PgPool) -> Router {
    router_with_admin(pool, None)
}

pub fn router_with_admin(pool: PgPool, token: Option<String>) -> Router {
    let catalog = database::routes(pool.clone(), token);
    let addons = torrent::settings::Addons::from_environment();
    let (torrent_routes, torrent_engine) = torrent::routes(pool.clone(), addons.clone());
    let addon_settings = torrent::settings::routes(pool.clone(), addons.clone());
    let client = catalog::routes(pool.clone())
        .merge(torrent_routes)
        .route_layer(axum::middleware::from_fn_with_state(
            pool.clone(),
            auth::require_viewer,
        ));
    let admin = admin::routes(pool.clone());
    let auth = auth::routes(pool.clone());
    Router::new()
        .route(
            "/api/v1/server/info",
            get(move |State(pool), headers| server_info(pool, headers, torrent_engine, addons)),
        )
        .route("/api/health/live", get(live))
        .route("/api/health/ready", get(ready))
        .with_state(pool.clone())
        .merge(catalog)
        .merge(client)
        .merge(catalog::search::routes(pool.clone()))
        .merge(auth)
        .merge(admin)
        .merge(addon_settings)
        .merge(media::routes(pool.clone()))
        .merge(subtitles::routes(pool))
        .layer(
            TraceLayer::new_for_http()
                .make_span_with(|request: &axum::extract::Request| {
                    let route = request
                        .extensions()
                        .get::<axum::extract::MatchedPath>()
                        .map_or("<unmatched>", axum::extract::MatchedPath::as_str);
                    tracing::info_span!("http.request", method = %request.method(), route)
                })
                .on_request(DefaultOnRequest::new().level(tracing::Level::DEBUG))
                .on_response(DefaultOnResponse::new().level(tracing::Level::DEBUG))
                .on_failure(DefaultOnFailure::new().level(tracing::Level::WARN)),
        )
}

async fn server_info(
    pool: PgPool,
    headers: HeaderMap,
    torrent_engine: bool,
    addons: torrent::settings::Addons,
) -> Result<Response, StatusCode> {
    let (id, name): (String, String) =
        sqlx::query_as("select id::text,name from server_instance where singleton")
            .fetch_one(&pool)
            .await
            .map_err(|_| StatusCode::SERVICE_UNAVAILABLE)?;
    let mut capabilities = serde_json::json!({
        "artworkVariants": true,
        "rememberedAccounts": true,
        "storedMedia": std::env::var_os("NAHHASIO_LIBRARY_ROOT").is_some(),
    });
    // Older React clients strictly parse the original capability object.
    if headers
        .get_all("prefer")
        .iter()
        .filter_map(|value| value.to_str().ok())
        .flat_map(|value| value.split(','))
        .any(|value| {
            value
                .trim()
                .eq_ignore_ascii_case("include=torrent-playback")
        })
    {
        let configured = torrent_engine
            && addons
                .configuration()
                .await
                .as_deref()
                .is_some_and(nahhasio_torrent_sources::has_configured_addon);
        capabilities["torrentPlayback"] = configured.into();
    }
    Ok((
        [(header::VARY, "Prefer")],
        Json(serde_json::json!({
            "product": "nahhasio",
            "serverId": id,
            "name": name,
            "version": env!("CARGO_PKG_VERSION"),
            "apiVersion": 1,
            "capabilities": capabilities,
        })),
    )
        .into_response())
}

#[derive(Serialize)]
struct Health {
    status: &'static str,
}

async fn live() -> Json<Health> {
    Json(Health { status: "alive" })
}

async fn ready(State(pool): State<PgPool>) -> (StatusCode, Json<Health>) {
    let compatible = async {
        let mut connection = pool
            .acquire()
            .await
            .map_err(nahhasio_catalog::Error::from)?;
        let status = nahhasio_catalog::migrations::status(
            &mut connection,
            &nahhasio_catalog::migrations::bundled()?,
        )
        .await?;
        let identity: bool =
            sqlx::query_scalar("select exists(select 1 from server_instance where singleton)")
                .fetch_one(&mut *connection)
                .await?;
        Ok::<_, nahhasio_catalog::Error>(status.pending.is_empty() && identity)
    }
    .await;
    if matches!(compatible, Ok(true)) {
        (StatusCode::OK, Json(Health { status: "ready" }))
    } else {
        // Database diagnostics can include values; report only the readiness outcome.
        (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(Health {
                status: "unavailable",
            }),
        )
    }
}

#[cfg(test)]
mod tests {
    use axum::{body::Body, http::Request};
    use tower::ServiceExt;

    use super::*;

    fn unavailable_database() -> PgPool {
        database_pool("postgresql://127.0.0.1:1/nahhasio_test").expect("valid fixture URL")
    }

    #[tokio::test]
    async fn database_admin_requires_the_private_token() {
        for token in [None, Some("wrong")] {
            let mut request = Request::get("/api/database/schema");
            if let Some(value) = token {
                request = request.header("x-nahhasio-admin", value);
            }
            let response =
                router_with_admin(unavailable_database(), Some("fixture-private-token".into()))
                    .oneshot(request.body(Body::empty()).unwrap())
                    .await
                    .unwrap();
            assert_eq!(response.status(), StatusCode::FORBIDDEN);
        }
    }

    #[tokio::test]
    async fn subtitle_routes_require_a_viewer_session() {
        let app = router(unavailable_database());
        for (method, path) in [
            ("GET", "/api/v1/subtitles/status"),
            ("POST", "/api/v1/subtitles/search"),
            ("POST", "/api/v1/subtitles/42/download"),
            ("POST", "/api/v1/subtitles/subdl/search"),
            ("POST", "/api/v1/subtitles/subdl/42/18/download"),
        ] {
            let response = app
                .clone()
                .oneshot(
                    Request::builder()
                        .method(method)
                        .uri(path)
                        .body(Body::empty())
                        .unwrap(),
                )
                .await
                .unwrap();
            assert_eq!(response.status(), StatusCode::UNAUTHORIZED, "{path}");
        }
    }

    #[tokio::test]
    async fn liveness_does_not_depend_on_database_availability() {
        let response = router(unavailable_database())
            .oneshot(
                Request::get("/api/health/live")
                    .body(Body::empty())
                    .unwrap(),
            )
            .await
            .unwrap();
        assert_eq!(response.status(), StatusCode::OK);
    }

    #[tokio::test]
    async fn readiness_reports_unavailable_database() {
        let response = router(unavailable_database())
            .oneshot(
                Request::get("/api/health/ready")
                    .body(Body::empty())
                    .unwrap(),
            )
            .await
            .unwrap();
        assert_eq!(response.status(), StatusCode::SERVICE_UNAVAILABLE);
    }

    #[tokio::test]
    async fn catalog_requires_authentication() {
        for path in [
            "/api/v1/works",
            "/api/v1/catalog/home",
            "/api/v1/catalog/awards",
            "/api/v1/works/00112233-4455-6677-8899-aabbccddeeff/state",
            "/api/v1/works/00112233-4455-6677-8899-aabbccddeeff/activity",
        ] {
            let response = router(unavailable_database())
                .oneshot(Request::get(path).body(Body::empty()).unwrap())
                .await
                .unwrap();
            assert_eq!(response.status(), StatusCode::UNAUTHORIZED);
        }
        for (method, suffix) in [("PUT", "favorite"), ("PATCH", "watched")] {
            let response = router(unavailable_database())
                .oneshot(
                    Request::builder()
                        .method(method)
                        .uri(format!(
                            "/api/v1/works/00112233-4455-6677-8899-aabbccddeeff/{suffix}"
                        ))
                        .header("content-type", "application/json")
                        .body(Body::from("{}"))
                        .unwrap(),
                )
                .await
                .unwrap();
            assert_eq!(response.status(), StatusCode::UNAUTHORIZED);
        }
    }
}
