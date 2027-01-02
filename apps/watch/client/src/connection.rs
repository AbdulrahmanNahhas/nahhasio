use std::{
    fs::{File, OpenOptions},
    io::{Read, Write},
    net::IpAddr,
    path::{Path, PathBuf},
    time::Duration,
};

use reqwest::{
    Certificate, StatusCode, Url,
    blocking::{Client, RequestBuilder, Response},
    redirect::Policy,
};
use rustls_pki_types::{CertificateDer, pem::PemObject};
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use uuid::Uuid;

const MAX_INFO_BYTES: u64 = 64 * 1024;
const MAX_CA_BYTES: u64 = 64 * 1024;
const MAX_SETTINGS_BYTES: u64 = 256 * 1024;

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ServerInfo {
    pub name: String,
    pub version: String,
    pub server_id: Uuid,
    product: String,
    pub api_version: u32,
    #[serde(default)]
    pub capabilities: Capabilities,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Capabilities {
    pub artwork_variants: Option<bool>,
    pub stored_media: Option<bool>,
    pub torrent_playback: Option<bool>,
}

#[derive(Debug, PartialEq, Eq)]
pub enum CheckError {
    Address,
    Unavailable,
    UnexpectedServer,
    UnsupportedApi,
    Certificate,
    IdentityChanged,
    Storage,
    Credentials,
    SessionExpired,
    Forbidden,
    NotFound,
    InvalidResponse,
    Logout,
    Conflict,
    LocalFile,
    CurrentPassword,
    AppearanceStorage,
}

fn origin(input: &str) -> Result<Url, CheckError> {
    let input = input.trim();
    if input.len() > 512 {
        return Err(CheckError::Address);
    }
    let url = Url::parse(input).map_err(|_| CheckError::Address)?;
    let loopback = url.host_str().is_some_and(|host| {
        host == "localhost"
            || host
                .trim_matches(['[', ']'])
                .parse::<IpAddr>()
                .is_ok_and(|ip| ip.is_loopback())
    });
    if !(url.scheme() == "https" || url.scheme() == "http" && loopback)
        || !url.has_host()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.path() != "/"
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(CheckError::Address);
    }
    Ok(url)
}

#[derive(Clone, Serialize, Deserialize)]
struct Enrollment {
    origin: String,
    server_id: Uuid,
    ca_der: Vec<Vec<u8>>,
}

#[derive(Clone)]
pub struct Server {
    client: Client,
    origin: Url,
    enrollment: Enrollment,
}

impl Server {
    pub fn discover(address: &str, ca_path: &str) -> Result<(Self, ServerInfo), CheckError> {
        let origin = origin(address)?;
        if !ca_path.is_empty() && origin.scheme() != "https" {
            return Err(CheckError::Certificate);
        }
        let ca_der = if ca_path.is_empty() {
            Vec::new()
        } else {
            read_ca(Path::new(ca_path))?
        };
        let mut server = Self::new(Enrollment {
            origin: origin.into(),
            server_id: Uuid::nil(),
            ca_der,
        })?;
        let info = server.info()?;
        server.enrollment.server_id = info.server_id;
        Ok((server, info))
    }

    fn new(enrollment: Enrollment) -> Result<Self, CheckError> {
        let origin = origin(&enrollment.origin)?;
        let builder = Client::builder()
            .redirect(Policy::none())
            .no_proxy()
            .connect_timeout(Duration::from_secs(5))
            .timeout(Duration::from_secs(12));
        let builder = if enrollment.ca_der.is_empty() {
            builder
        } else {
            let roots = enrollment
                .ca_der
                .iter()
                .map(|der| Certificate::from_der(der))
                .collect::<Result<Vec<_>, _>>()
                .map_err(|_| CheckError::Certificate)?;
            builder.tls_certs_only(roots)
        };
        Ok(Self {
            client: builder.build().map_err(|_| CheckError::Certificate)?,
            origin,
            enrollment,
        })
    }

    pub fn address(&self) -> &str {
        self.origin.as_str()
    }

    pub fn url(&self, path: &str) -> Url {
        let mut url = self.origin.clone();
        url.set_path(path);
        url
    }

    pub fn verify(&self) -> Result<ServerInfo, CheckError> {
        let info = self.info()?;
        if info.server_id != self.enrollment.server_id {
            return Err(CheckError::IdentityChanged);
        }
        Ok(info)
    }

    fn info(&self) -> Result<ServerInfo, CheckError> {
        let response = send(
            self.client
                .get(self.url("/api/v1/server/info"))
                .header("Prefer", "include=torrent-playback"),
        )?;
        match response.status() {
            StatusCode::OK => {}
            StatusCode::NOT_FOUND => return Err(CheckError::UnexpectedServer),
            _ => return Err(CheckError::Unavailable),
        }
        let server: ServerInfo = decode(response, MAX_INFO_BYTES).map_err(|error| match error {
            CheckError::InvalidResponse => CheckError::UnexpectedServer,
            other => other,
        })?;
        if server.product != "nahhasio"
            || !clean_display(&server.name, 100)
            || !clean_display(&server.version, 64)
            || server.server_id.is_nil()
        {
            return Err(CheckError::UnexpectedServer);
        }
        if server.api_version != 1 {
            return Err(CheckError::UnsupportedApi);
        }
        Ok(server)
    }

    pub fn load(path: &Path) -> Result<Option<Self>, CheckError> {
        let file = match File::open(path) {
            Ok(file) => file,
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(_) => return Err(CheckError::Storage),
        };
        let data = read_limited(file, MAX_SETTINGS_BYTES).map_err(|_| CheckError::Storage)?;
        let enrollment: Enrollment =
            serde_json::from_slice(&data).map_err(|_| CheckError::Storage)?;
        if enrollment.server_id.is_nil() {
            return Err(CheckError::Storage);
        }
        Self::new(enrollment).map(Some)
    }

    pub fn save(&self, path: &Path) -> Result<(), CheckError> {
        let parent = path.parent().ok_or(CheckError::Storage)?;
        use std::os::unix::fs::{DirBuilderExt, OpenOptionsExt};
        std::fs::DirBuilder::new()
            .recursive(true)
            .mode(0o700)
            .create(parent)
            .map_err(|_| CheckError::Storage)?;
        let tmp = parent.join(format!(".server-{}.tmp", std::process::id()));
        let data = serde_json::to_vec(&self.enrollment).map_err(|_| CheckError::Storage)?;
        let mut file = OpenOptions::new()
            .create_new(true)
            .mode(0o600)
            .write(true)
            .open(&tmp)
            .map_err(|_| CheckError::Storage)?;
        let result = file
            .write_all(&data)
            .and_then(|()| file.sync_all())
            .and_then(|()| std::fs::rename(&tmp, path));
        if result.is_err() {
            let _ = std::fs::remove_file(tmp);
        }
        result.map_err(|_| CheckError::Storage)
    }

    pub fn login(self, email: &str, password: &str) -> Result<Session, CheckError> {
        if email.is_empty() || email.len() > 254 || password.is_empty() || password.len() > 1024 {
            return Err(CheckError::Credentials);
        }
        self.verify()?;
        let response = send(
            self.client
                .post(self.url("/api/v1/auth/login"))
                .json(&serde_json::json!({ "email": email, "password": password })),
        )?;
        if matches!(
            response.status(),
            StatusCode::BAD_REQUEST | StatusCode::UNAUTHORIZED
        ) {
            return Err(CheckError::Credentials);
        }
        let login: Login = decode(success(response)?, MAX_INFO_BYTES)?;
        if login.token.is_empty()
            || login.token.len() > 512
            || !login.token.bytes().all(|byte| byte.is_ascii_graphic())
            || !clean_display(&login.user.name, 128)
            || login.user.account_id.is_nil()
        {
            return Err(CheckError::InvalidResponse);
        }
        Ok(Session {
            server: self,
            token: login.token,
            user: login.user,
        })
    }
}

pub fn settings_path() -> Option<PathBuf> {
    std::env::var_os("XDG_CONFIG_HOME")
        .map(PathBuf::from)
        .filter(|path| path.is_absolute())
        .or_else(|| std::env::var_os("HOME").map(|home| PathBuf::from(home).join(".config")))
        .map(|base| base.join("nahhas-watch").join("server.json"))
}

fn read_ca(path: &Path) -> Result<Vec<Vec<u8>>, CheckError> {
    if !path.metadata().is_ok_and(|metadata| metadata.is_file()) {
        return Err(CheckError::Certificate);
    }
    let file = File::open(path).map_err(|_| CheckError::Certificate)?;
    let bytes = read_limited(file, MAX_CA_BYTES).map_err(|_| CheckError::Certificate)?;
    let roots = CertificateDer::pem_slice_iter(&bytes)
        .map(|result| result.map(|der| der.as_ref().to_vec()))
        .collect::<Result<Vec<_>, _>>()
        .map_err(|_| CheckError::Certificate)?;
    if roots.is_empty() {
        return Err(CheckError::Certificate);
    }
    Ok(roots)
}

fn clean_display(value: &str, max_chars: usize) -> bool {
    !value.trim().is_empty()
        && value.chars().count() <= max_chars
        && !value.chars().any(char::is_control)
}

#[derive(Deserialize)]
struct Login {
    token: String,
    user: User,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct User {
    pub account_id: Uuid,
    pub name: String,
    pub email: String,
    #[serde(default)]
    pub avatar_key: String,
    #[serde(default)]
    pub bio: String,
    #[serde(default)]
    pub is_admin: bool,
}

#[derive(Clone)]
pub struct Session {
    pub server: Server,
    pub user: User,
    token: String,
}

impl Session {
    pub fn request(&self, method: reqwest::Method, path: &str) -> RequestBuilder {
        self.request_with_query(method, path, &[])
    }

    pub fn request_with_query(
        &self,
        method: reqwest::Method,
        path: &str,
        query: &[(&str, &str)],
    ) -> RequestBuilder {
        let mut url = self.server.url(path);
        if !query.is_empty() {
            url.query_pairs_mut().extend_pairs(query.iter().copied());
        }
        self.server
            .client
            .request(method, url)
            .bearer_auth(&self.token)
    }

    pub fn media_json<T: DeserializeOwned>(
        &self,
        request: RequestBuilder,
    ) -> Result<T, CheckError> {
        decode(success(send(request)?)?, 2 * 1024 * 1024)
    }

    pub fn artwork(&self, id: Uuid, width: Option<u32>, limit: u64) -> Result<Vec<u8>, CheckError> {
        let mut url = self.server.url(&format!("/api/v1/artwork/{id}"));
        if let Some(width) = width {
            url.query_pairs_mut()
                .append_pair("width", &width.to_string());
        }
        let request = self.server.client.get(url).bearer_auth(&self.token);
        let response = success(send(request)?)?;
        let mime = response.headers().get(reqwest::header::CONTENT_TYPE);
        if !mime
            .and_then(|value| value.to_str().ok())
            .is_some_and(|value| {
                matches!(
                    value,
                    "image/jpeg" | "image/png" | "image/webp" | "image/gif" | "image/avif"
                )
            })
        {
            return Err(CheckError::InvalidResponse);
        }
        read_limited(response, limit)
    }

    pub fn avatar(&self, key: &str, limit: usize) -> Result<Vec<u8>, CheckError> {
        if key.len() > 128
            || key.split('/').any(|part| {
                part.is_empty()
                    || part.starts_with('.')
                    || !part
                        .bytes()
                        .all(|c| c.is_ascii_alphanumeric() || b"-_.".contains(&c))
            })
            || !(key.ends_with(".png")
                || matches!(key, "nahhasio-orbit.svg" | "nahhasio-library.svg"))
        {
            return Err(CheckError::InvalidResponse);
        }
        read_limited(
            success(send(self.request(
                reqwest::Method::GET,
                &format!("/api/v1/auth/avatars/{key}"),
            ))?)?,
            limit as u64,
        )
    }

    pub fn range(&self, path: &str, size: u64, start: u64, len: usize) -> Option<Vec<u8>> {
        if !(1..=256 * 1024).contains(&len) || start.checked_add(len as u64)? > size {
            return None;
        }
        let end = start + len as u64 - 1;
        let response = self
            .request(reqwest::Method::GET, path)
            .timeout(Duration::from_secs(20))
            .header("Range", format!("bytes={start}-{end}"))
            .header("Accept-Encoding", "identity")
            .send()
            .ok()?;
        if response.status() != StatusCode::PARTIAL_CONTENT
            || response.headers().get("Content-Range")?
                != format!("bytes {start}-{end}/{size}").as_str()
            || response
                .headers()
                .get("Content-Encoding")
                .is_some_and(|v| !v.as_bytes().eq_ignore_ascii_case(b"identity"))
        {
            return None;
        }
        let bytes = read_limited(response, len as u64).ok()?;
        (bytes.len() == len).then_some(bytes)
    }

    pub fn account(&self) -> Result<User, CheckError> {
        let account: User = self.get("/api/v1/me", &[])?;
        if account.account_id != self.user.account_id {
            return Err(CheckError::SessionExpired);
        }
        Ok(account)
    }

    pub fn change_password(&self, current: &str, replacement: &str) -> Result<(), CheckError> {
        self.server.verify()?;
        let response = send(
            self.request(reqwest::Method::POST, "/api/v1/me/password")
                .json(
                    &serde_json::json!({ "currentPassword": current, "newPassword": replacement }),
                ),
        )?;
        if response.status() == StatusCode::BAD_REQUEST {
            return Err(CheckError::CurrentPassword);
        }
        success(response)?;
        Ok(())
    }

    pub fn get<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, &str)],
    ) -> Result<T, CheckError> {
        self.get_json(self.request_with_query(reqwest::Method::GET, path, query))
    }

    pub fn get_json<T: DeserializeOwned>(&self, request: RequestBuilder) -> Result<T, CheckError> {
        decode(success(send(request)?)?, 8 * 1024 * 1024)
    }

    pub fn logout(self) -> Result<(), CheckError> {
        // Even if the origin was redeployed, never hand an old token to a different library.
        self.server.verify().map_err(|_| CheckError::Logout)?;
        let response = send(
            self.server
                .client
                .post(self.server.url("/api/v1/auth/logout"))
                .bearer_auth(&self.token),
        )
        .map_err(|_| CheckError::Logout)?;
        if !response.status().is_success() && response.status() != StatusCode::UNAUTHORIZED {
            return Err(CheckError::Logout);
        }
        Ok(())
    }
}

fn send(request: RequestBuilder) -> Result<Response, CheckError> {
    request.send().map_err(|_| CheckError::Unavailable)
}

fn success(response: Response) -> Result<Response, CheckError> {
    match response.status() {
        status if status.is_success() => Ok(response),
        StatusCode::UNAUTHORIZED => Err(CheckError::SessionExpired),
        StatusCode::FORBIDDEN => Err(CheckError::Forbidden),
        StatusCode::CONFLICT => Err(CheckError::Conflict),
        StatusCode::NOT_FOUND => Err(CheckError::NotFound),
        _ => Err(CheckError::Unavailable),
    }
}

fn decode<T: DeserializeOwned>(response: Response, max_bytes: u64) -> Result<T, CheckError> {
    let bytes = read_limited(response, max_bytes)?;
    serde_json::from_slice(&bytes).map_err(|_| CheckError::InvalidResponse)
}

fn read_limited(source: impl Read, max_bytes: u64) -> Result<Vec<u8>, CheckError> {
    let mut bytes = Vec::new();
    source
        .take(max_bytes + 1)
        .read_to_end(&mut bytes)
        .map_err(|_| CheckError::Unavailable)?;
    if bytes.len() as u64 > max_bytes {
        return Err(CheckError::InvalidResponse);
    }
    Ok(bytes)
}

#[cfg(test)]
mod tests {
    use std::{
        io::{BufRead, BufReader, Write},
        net::TcpListener,
        thread,
    };

    use super::*;

    #[test]
    fn only_https_origins_or_loopback_http_can_be_checked() {
        for origin in [
            "https://watch.example",
            "http://localhost:23103",
            "http://127.0.0.1:23103",
            "http://[::1]:23103",
        ] {
            assert_eq!(super::origin(origin).unwrap().path(), "/");
        }
        for origin in [
            "http://watch.example",
            "file:///etc/hosts",
            "https://user@watch.example",
            "https://watch.example/elsewhere",
            "https://watch.example/?token=secret",
            "https://watch.example/#anchor",
        ] {
            assert_eq!(super::origin(origin), Err(CheckError::Address));
        }
    }

    #[test]
    fn checks_the_existing_server_info_contract_over_http() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = format!("http://{}", listener.local_addr().unwrap());
        let worker = thread::spawn(move || {
            let (mut socket, _) = listener.accept().unwrap();
            let mut request = BufReader::new(&socket);
            let mut line = String::new();
            request.read_line(&mut line).unwrap();
            assert_eq!(line, "GET /api/v1/server/info HTTP/1.1\r\n");
            loop {
                line.clear();
                if request.read_line(&mut line).unwrap() == 0 || line == "\r\n" {
                    break;
                }
            }
            let body = r#"{"product":"nahhasio","serverId":"97900000-0000-4000-8000-000000000001","name":"Watch fixture","version":"0.5.0","apiVersion":1,"capabilities":{"storedMedia":false}}"#;
            write!(
                socket,
                "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{body}",
                body.len()
            )
            .unwrap();
        });
        let (_, info) = Server::discover(&address, "").unwrap();
        worker.join().unwrap();
        assert_eq!(info.name, "Watch fixture");
        assert_eq!(info.version, "0.5.0");
        assert_eq!(
            info.server_id.to_string(),
            "97900000-0000-4000-8000-000000000001"
        );
    }
}
