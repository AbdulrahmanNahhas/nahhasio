use crate::admin::{Error, no_store};
use axum::{
    Json, Router,
    extract::{DefaultBodyLimit, State, rejection::JsonRejection},
    http::{HeaderMap, StatusCode},
    middleware,
    routing::get,
};
use nahhasio_torrent_sources::{self as sources, Addon};
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use sqlx::PgPool;
use std::{
    collections::{BTreeMap, BTreeSet},
    fs::{self, File, OpenOptions},
    io::{Read, Write},
    os::unix::fs::{DirBuilderExt, MetadataExt, OpenOptionsExt},
    path::PathBuf,
    sync::Arc,
};

const LIMIT: usize = 16 * 1024;

#[derive(Clone)]
pub(crate) struct Addons {
    root: Option<PathBuf>,
    host_configuration: Arc<str>,
    approved_hosts: Arc<[String]>,
}

impl Addons {
    pub(crate) fn from_environment() -> Self {
        Self {
            root: nahhasio_catalog::provider_config::root(),
            host_configuration: std::env::var("NAHHASIO_SERVER_TORRENT_ADDONS")
                .unwrap_or_default()
                .into(),
            approved_hosts: std::env::var("NAHHASIO_TORRENT_ADDON_HOSTS")
                .unwrap_or_default()
                .split(',')
                .map(|host| host.trim().to_ascii_lowercase())
                .filter(|host| {
                    host.len() <= 253
                        && host.contains('.')
                        && host.split('.').all(|label| {
                            !label.is_empty()
                                && label.len() <= 63
                                && label.as_bytes()[0].is_ascii_alphanumeric()
                                && label.as_bytes()[label.len() - 1].is_ascii_alphanumeric()
                                && label
                                    .bytes()
                                    .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-')
                        })
                })
                .collect(),
        }
    }

    fn load(&self) -> Result<Document, Error> {
        if let Some(root) = &self.root {
            if !root.is_absolute() {
                return Err(unavailable());
            }
            match fs::symlink_metadata(root) {
                Ok(metadata) if metadata.is_dir() && metadata.mode() & 0o077 == 0 => {}
                Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                    return Ok(self.host_document());
                }
                _ => return Err(unavailable()),
            }
            let path = root.join("torrent-addons.json");
            match fs::symlink_metadata(&path) {
                Ok(metadata) if metadata.is_file() && metadata.mode() & 0o077 == 0 => {
                    let mut bytes = Vec::new();
                    File::open(path)
                        .and_then(|file| file.take((LIMIT + 512) as u64).read_to_end(&mut bytes))
                        .map_err(|_| unavailable())?;
                    if bytes.len() >= LIMIT + 512 {
                        return Err(unavailable());
                    }
                    let mut document: Document =
                        serde_json::from_slice(&bytes).map_err(|_| unavailable())?;
                    if document.version != 1 || document.revision == 0 {
                        return Err(unavailable());
                    }
                    document.invalid = document.entries.iter().any(|entry| {
                        sources::endpoint(&entry.url).is_err() || !self.approved(&entry.url)
                    });
                    return Ok(document);
                }
                Err(error) if error.kind() == std::io::ErrorKind::NotFound => {}
                _ => return Err(unavailable()),
            }
        }
        Ok(self.host_document())
    }

    fn host_document(&self) -> Document {
        let parsed = sources::addons(&self.host_configuration);
        let invalid = parsed.as_ref().map_or(true, |entries| {
            entries
                .iter()
                .any(|entry| sources::endpoint(&entry.url).is_err())
        });
        Document {
            version: 1,
            revision: 0,
            entries: parsed.unwrap_or_default(),
            invalid,
            updated_by: None,
        }
    }

    pub(crate) async fn configuration(&self) -> Option<String> {
        let addons = self.clone();
        tokio::task::spawn_blocking(move || {
            let document = addons.load().ok()?;
            if document.revision == 0 {
                // Keep the host-managed format and legacy discovery behavior.
                return Some(addons.host_configuration.to_string());
            }
            if document.invalid {
                return None;
            }
            serde_json::to_string(&document.entries).ok()
        })
        .await
        .ok()
        .flatten()
    }

    fn approved(&self, input: &str) -> bool {
        let Ok(url) = sources::endpoint(input) else {
            return false;
        };
        if sources::addons(&self.host_configuration)
            .is_ok_and(|entries| entries.iter().any(|entry| entry.url == input))
        {
            return true;
        }
        url.scheme() == "https"
            && url.port().is_none()
            && url
                .domain()
                .is_some_and(|host| self.approved_hosts.iter().any(|item| item == host))
    }

    fn validate(
        &self,
        current: &Document,
        draft: Vec<Draft>,
    ) -> Result<Vec<Addon>, BTreeMap<String, &'static str>> {
        let mut errors = BTreeMap::new();
        if draft.len() > 2 {
            errors.insert("addons".into(), "يُسمح بإضافتين على الأكثر.");
            return Err(errors);
        }
        let mut names = BTreeSet::new();
        let mut retained = BTreeSet::new();
        let mut result = Vec::new();
        for (index, row) in draft.into_iter().enumerate() {
            let mut field = |key, message| {
                errors.insert(format!("{index}.{key}"), message);
            };
            let existing = row.keep.and_then(|position| {
                retained
                    .insert(position)
                    .then(|| current.entries.get(position))
                    .flatten()
            });
            if row.keep.is_some() && existing.is_none() {
                field("keep", "مرجع الإضافة المحفوظة مفقود أو مكرر.");
            }
            if !sources::valid_name(&row.name) {
                field(
                    "name",
                    "استخدم حروفًا أو أرقامًا ومسافات أو شرطات، دون مسافات طرفية (حتى 40 بايت).",
                );
            } else if !names.insert(row.name.to_lowercase()) {
                field("name", "اختر اسمًا مختلفًا لكل إضافة.");
            }
            let url = row
                .url
                .or_else(|| existing.map(|value| value.url.clone()))
                .unwrap_or_default();
            if url.trim() != url || url.len() > 2048 || sources::endpoint(&url).is_err() {
                field(
                    "url",
                    "أدخل رابط HTTPS صالحًا دون بيانات دخول أو استعلام أو جزء مرجعي.",
                );
            } else if !self.approved(&url) {
                field("url", "اسم المضيف غير معتمد في إعدادات الخادم.");
            }
            let replaced_url = existing.is_some_and(|entry| entry.url != url);
            if replaced_url
                && row.config.is_none()
                && existing.is_some_and(|entry| entry.config.is_some())
            {
                field(
                    "config",
                    "تغيّر الرابط؛ أدخل إعدادًا جديدًا أو امسح الإعداد المحفوظ.",
                );
            }
            let config = row
                .config
                .or_else(|| existing.and_then(|entry| entry.config.clone()))
                .filter(|value| !value.is_empty());
            if config
                .as_ref()
                .is_some_and(|value| value.len() > 4096 || value.chars().any(char::is_control))
            {
                field(
                    "config",
                    "استخدم مقطع إعداد لا يتجاوز 4096 بايت دون أحرف تحكم.",
                );
            }
            result.push(Addon {
                name: row.name,
                url,
                config,
            });
        }
        if errors.is_empty()
            && serde_json::to_string(&result)
                .ok()
                .is_none_or(|value| sources::addons(&value).is_err())
        {
            errors.insert("addons".into(), "تجاوزت الإعدادات الحد المسموح.");
        }
        if errors.is_empty() {
            Ok(result)
        } else {
            Err(errors)
        }
    }
}

#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
struct Document {
    version: u8,
    revision: u64,
    entries: Vec<Addon>,
    #[serde(skip)]
    invalid: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    updated_by: Option<String>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Input {
    expected_revision: u64,
    addons: Vec<Draft>,
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Draft {
    name: String,
    url: Option<String>,
    config: Option<String>,
    keep: Option<usize>,
}

fn unavailable() -> Error {
    Error(
        StatusCode::SERVICE_UNAVAILABLE,
        "تعذّر الوصول إلى إعدادات إضافات التورنت الخاصة.",
    )
}

fn conflict() -> Error {
    Error(
        StatusCode::CONFLICT,
        "تغيّرت الإضافات على الخادم. أعد تحميلها قبل المتابعة.",
    )
}

fn settings(addons: &Addons, document: &Document) -> Value {
    let source = if document.revision > 0 {
        "server"
    } else if addons.host_configuration.trim().is_empty() {
        "unconfigured"
    } else {
        "environment"
    };
    json!({
        "revision": document.revision, "source": source, "invalid": document.invalid,
        "editable": addons.root.is_some(), "approvedHosts": addons.approved_hosts.as_ref(),
        "addons": summaries(&document.entries),
    })
}

fn summaries(entries: &[Addon]) -> Vec<Value> {
    entries
        .iter()
        .map(|entry| json!({"name":entry.name,"hasConfig":entry.config.is_some()}))
        .collect()
}

fn input(value: Result<Json<Input>, JsonRejection>) -> Result<Input, Error> {
    value.map(|Json(input)| input).map_err(|_| {
        Error(
            StatusCode::BAD_REQUEST,
            "بنية JSON غير صالحة أو يتجاوز الطلب الحجم المسموح.",
        )
    })
}

pub(crate) fn routes(pool: PgPool, addons: Addons) -> Router {
    Router::new()
        .route("/api/v1/admin/server/torrent-addons", get(read).put(save))
        .route(
            "/api/v1/admin/server/torrent-addons/preview",
            axum::routing::post(preview),
        )
        .route_layer(middleware::from_fn_with_state(
            pool.clone(),
            crate::auth::require_admin,
        ))
        .layer(DefaultBodyLimit::max(32 * 1024))
        .layer(middleware::from_fn(no_store))
        .with_state((pool, addons))
}

async fn read(State((_, addons)): State<(PgPool, Addons)>) -> Result<Json<Value>, Error> {
    tokio::task::spawn_blocking(move || Ok(Json(settings(&addons, &addons.load()?))))
        .await
        .map_err(|_| unavailable())?
}

async fn preview(
    State((_, addons)): State<(PgPool, Addons)>,
    body: Result<Json<Input>, JsonRejection>,
) -> Result<Json<Value>, Error> {
    let input = input(body)?;
    tokio::task::spawn_blocking(move || {
        let document = addons.load()?;
        if document.revision != input.expected_revision {
            return Err(conflict());
        }
        Ok(Json(match addons.validate(&document, input.addons) {
            Ok(entries) => json!({"addons":summaries(&entries), "errors":{}}),
            Err(errors) => json!({"addons":null, "errors":errors}),
        }))
    })
    .await
    .map_err(|_| unavailable())?
}

async fn save(
    State((pool, addons)): State<(PgPool, Addons)>,
    headers: HeaderMap,
    body: Result<Json<Input>, JsonRejection>,
) -> Result<Json<Value>, Error> {
    let input = input(body)?;
    // Keep the authorization lock until the atomic file update finishes, including on disconnect.
    tokio::spawn(async move {
        let mut tx = pool.begin().await?;
        sqlx::query("set transaction read write")
            .execute(&mut *tx)
            .await?;
        let actor = crate::auth::lock_admin_session(&mut tx, &headers)
            .await
            .map_err(|_| Error(StatusCode::FORBIDDEN, "انتهى تفويض إدارة الخادم."))?;
        let result = tokio::task::spawn_blocking(move || replace(addons, input, actor))
            .await
            .map_err(|_| unavailable())?;
        let _ = tx.rollback().await;
        result.map(Json)
    })
    .await
    .map_err(|_| unavailable())?
}

fn replace(addons: Addons, input: Input, actor: String) -> Result<Value, Error> {
    let root = addons.root.as_ref().ok_or(Error(
        StatusCode::CONFLICT,
        "مجلد الإعدادات الخاصة غير مهيّأ.",
    ))?;
    addons.load()?;
    match fs::DirBuilder::new().mode(0o700).create(root) {
        Ok(()) => {}
        Err(error) if error.kind() == std::io::ErrorKind::AlreadyExists => {}
        _ => return Err(unavailable()),
    }
    let lock = OpenOptions::new()
        .create(true)
        .truncate(false)
        .write(true)
        .mode(0o600)
        .custom_flags(rustix::fs::OFlags::NOFOLLOW.bits() as i32)
        .open(root.join("torrent-addons.lock"))
        .map_err(|_| unavailable())?;
    lock.try_lock().map_err(|_| conflict())?;
    let document = addons.load()?;
    if document.revision != input.expected_revision {
        return Err(conflict());
    }
    let entries = match addons.validate(&document, input.addons) {
        Ok(entries) => entries,
        Err(errors) => return Ok(json!({"errors":errors})),
    };
    let next = Document {
        version: 1,
        revision: document.revision.checked_add(1).ok_or_else(unavailable)?,
        entries,
        invalid: false,
        updated_by: Some(actor),
    };
    let mut temporary = tempfile::NamedTempFile::new_in(root).map_err(|_| unavailable())?;
    let bytes = serde_json::to_vec(&next).map_err(|_| unavailable())?;
    temporary
        .write_all(&bytes)
        .and_then(|()| temporary.as_file().sync_all())
        .map_err(|_| unavailable())?;
    temporary
        .persist(root.join("torrent-addons.json"))
        .map_err(|_| unavailable())?;
    File::open(root)
        .and_then(|directory| directory.sync_all())
        .map_err(|_| unavailable())?;
    Ok(settings(&addons, &next))
}
