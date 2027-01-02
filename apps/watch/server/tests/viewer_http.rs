//! Real HTTP contract checks run by bin/test-compose-viewer against its synthetic server.
use reqwest::{Client, RequestBuilder, Response, StatusCode, Url, header};
use serde_json::{Value, json};

const WORK: &str = "97100000-0000-4000-8000-000000000001";
const SHARED_ART: &str = "/api/v1/artwork/97300000-0000-4000-8000-000000000001";
const PRIVATE_ART: &str = "/api/v1/artwork/97300000-0000-4000-8000-000000000004";
const OPENAPI: &str = include_str!("../../api/openapi.json");

struct Contract(Value);

impl Contract {
    fn new() -> Self {
        Self(serde_json::from_str(OPENAPI).unwrap())
    }

    fn schema(&self, name: &str) -> jsonschema::Validator {
        assert!(
            self.0["components"]["schemas"].get(name).is_some(),
            "{name}"
        );
        jsonschema::options()
            .with_draft(jsonschema::Draft::Draft202012)
            .should_validate_formats(true)
            .build(&json!({
                "$ref": format!("#/components/schemas/{name}"),
                "components": self.0["components"],
            }))
            .unwrap()
    }

    async fn reply(&self, response: Response, schema: &str) -> Value {
        assert_eq!(
            response.status(),
            StatusCode::OK,
            "{}",
            response.url().path()
        );
        assert_eq!(
            response.headers()[header::CONTENT_TYPE]
                .to_str()
                .unwrap()
                .split(';')
                .next(),
            Some("application/json")
        );
        let value = response.json().await.unwrap();
        if let Err(error) = self.schema(schema).validate(&value) {
            panic!(
                "Invalid fixture response for {schema} at {}",
                error.instance_path()
            );
        }
        value
    }
}

struct Fixture {
    client: Client,
    origin: Url,
    contract: Contract,
}

impl Fixture {
    fn get(&self, path: &str) -> RequestBuilder {
        self.client.get(self.origin.join(path).unwrap())
    }

    async fn login(&self, email: &str) -> String {
        let response = self
            .client
            .post(self.origin.join("/api/v1/auth/login").unwrap())
            .json(&json!({"email": email, "password": "demo12345"}))
            .send()
            .await
            .unwrap();
        self.contract.reply(response, "LoginResponse").await["token"]
            .as_str()
            .unwrap()
            .to_owned()
    }

    async fn logout(&self, token: &str) {
        let response = self
            .client
            .post(self.origin.join("/api/v1/auth/logout").unwrap())
            .bearer_auth(token)
            .send()
            .await
            .unwrap();
        assert_eq!(response.status(), StatusCode::NO_CONTENT);
    }
}

fn vary_prefer(response: &Response) {
    assert!(
        response
            .headers()
            .get_all(header::VARY)
            .iter()
            .any(|header| {
                header
                    .to_str()
                    .unwrap()
                    .split(',')
                    .any(|name| name.trim().eq_ignore_ascii_case("prefer"))
            })
    );
}

fn items(value: &Value) -> &[Value] {
    let entries = value.as_array().unwrap();
    assert!(!entries.is_empty());
    entries
}

#[test]
fn shared_editor_json_schemas_match_openapi() {
    // OpenAPI exposes dynamic JSON as an unconstrained schema; the Rust copy retains its
    // recursive definition. All other shared editor input constraints should match.
    fn public_schema(schema: &mut Value) {
        match schema {
            Value::Object(fields) => {
                if fields.contains_key("$ref") {
                    *schema = json!({"x-zod-json": true});
                    return;
                }
                fields.remove("$schema");
                fields.remove("$defs");
                if fields.get("format").and_then(Value::as_str) == Some("starts_with") {
                    fields.remove("format"); // The portable pattern already encodes this constraint.
                }
                for field in fields.values_mut() {
                    public_schema(field);
                }
            }
            Value::Array(entries) => entries.iter_mut().for_each(public_schema),
            _ => {}
        }
    }

    let contract = Contract::new();
    let openapi = contract.0["components"]["schemas"].as_object().unwrap();
    let inputs = nahhasio_catalog::editor::input_schema(None).unwrap();
    for entry in items(&openapi["CatalogEditorCall"]["oneOf"]) {
        let call = entry["$ref"].as_str().unwrap().rsplit('/').next().unwrap();
        let properties = &openapi[call]["properties"];
        let operation = properties["operation"]["enum"][0].as_str().unwrap();
        let input = properties["data"]["$ref"]
            .as_str()
            .unwrap()
            .rsplit('/')
            .next()
            .unwrap();
        let Some(mut expected) = inputs.get(operation).cloned() else {
            // Contextual editor endpoints validate typed input directly in Rust.
            continue;
        };
        public_schema(&mut expected);
        assert_eq!(openapi[input], expected, "{operation}");
    }
}

#[test]
fn declared_contract_keeps_legacy_server_info_and_strict_viewer_fields() {
    let contract = Contract::new();
    let info = contract.schema("ServerInfo");
    let mut identity =
        json!({"product":"nahhasio", "name":"Fixture", "version":"0.1.2", "apiVersion":1});
    assert!(info.is_valid(&identity));
    identity["capabilities"] =
        json!({"artworkVariants": true, "rememberedAccounts": true, "storedMedia": false});
    assert!(info.is_valid(&identity));
    identity["capabilities"]["storedMedia"] = json!("false");
    assert!(!info.is_valid(&identity));

    let watched = contract.schema("WatchedRequest");
    let mut choice = json!({"installmentId":null, "episodeId":null, "isPlayed":true});
    assert!(watched.is_valid(&choice));
    choice["positionSeconds"] = json!(999);
    assert!(!watched.is_valid(&choice));
    assert!(
        !contract
            .schema("FavoriteRequest")
            .is_valid(&json!({"isFavorite": true, "notes": "erase"}))
    );

    let release = contract.schema("ReleaseEntry");
    let id = "00112233-4455-4677-8899-aabbccddeeff";
    let mut entry = json!({
        "id": id, "workId": id, "workTitle": "Fixture", "workTitleAr": null,
        "installmentId": id, "installmentTitle": null, "installmentKind": "season",
        "episodeNumber": "12.50", "title": null, "kind": "episode", "releaseDate": null,
        "status": "airing", "runtimeMinutes": null, "episodeCount": null, "poster": null,
    });
    assert!(release.is_valid(&entry));
    entry["releaseDate"] = json!("2026-02-30");
    assert!(!release.is_valid(&entry));

    for name in [
        "LoginResponse",
        "AwardsPage",
        "EpisodesPage",
        "HomeFeed",
        "WorkViewerState",
        "CatalogFilters",
        "WorkDetail",
        "FacetCatalog",
        "ServerMediaFiles",
        "ServerMediaPage",
        "ReleasesPage",
        "WorkActivityPage",
    ] {
        contract.schema(name);
    }
}

#[tokio::test]
#[ignore = "requires the loopback server and fixtures created by bin/test-compose-viewer"]
async fn viewer_http_contract() {
    let origin =
        Url::parse(&std::env::var("NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN").unwrap()).unwrap();
    assert_eq!(origin.scheme(), "http");
    assert_eq!(origin.host_str(), Some("127.0.0.1"));
    assert!(origin.port().is_some() && origin.username().is_empty() && origin.password().is_none());
    assert!(origin.path() == "/" && origin.query().is_none() && origin.fragment().is_none());
    let fixture = Fixture {
        client: Client::builder()
            .redirect(reqwest::redirect::Policy::none())
            .timeout(std::time::Duration::from_secs(10))
            .no_proxy()
            .build()
            .unwrap(),
        origin,
        contract: Contract::new(),
    };
    let info = fixture.get("/api/v1/server/info");
    let response = info.try_clone().unwrap().send().await.unwrap();
    let legacy = fixture.contract.reply(response, "ServerInfo").await;
    assert_eq!(legacy["serverId"], "97900000-0000-4000-8000-000000000001");
    assert!(legacy["capabilities"].get("torrentPlayback").is_none());
    let response = info
        .header("prefer", "include=torrent-playback")
        .send()
        .await
        .unwrap();
    vary_prefer(&response);
    assert_eq!(
        fixture.contract.reply(response, "ServerInfo").await["capabilities"]["torrentPlayback"],
        true
    );

    let media_path = format!("/api/v1/works/{WORK}/media");
    assert_eq!(
        fixture.get(&media_path).send().await.unwrap().status(),
        StatusCode::UNAUTHORIZED
    );
    let member = fixture.login("resume@demo.local").await;
    let admin = fixture.login("admin@demo.local").await;
    catalog(&fixture, &member).await;
    global_search(&fixture, &member, &admin).await;
    artwork(&fixture, &member, &admin).await;
    media(&fixture, &member, &admin, &media_path).await;
    fixture.logout(&member).await;
    fixture.logout(&admin).await;
}

async fn global_search(fixture: &Fixture, member: &str, admin: &str) {
    let path = "/api/v1/catalog/search";
    assert_eq!(
        fixture
            .get(path)
            .query(&[("q", "القمر")])
            .send()
            .await
            .unwrap()
            .status(),
        StatusCode::UNAUTHORIZED,
    );
    let request =
        |token: &str, query: &str| fixture.get(path).bearer_auth(token).query(&[("q", query)]);
    let libraries = fixture
        .contract
        .reply(
            fixture
                .get("/api/v1/catalog/libraries")
                .bearer_auth(member)
                .send()
                .await
                .unwrap(),
            "CatalogLibraries",
        )
        .await;
    let works: Value = fixture
        .get("/api/v1/catalog/browse")
        .bearer_auth(member)
        .query(&[("pageSize", "3")])
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(libraries["all"]["total"], works["total"]);
    assert_eq!(
        libraries["all"]["posters"][0]["id"],
        works["items"][0]["work"]["id"]
    );

    for (query, kind, id) in [
        ("اِسفار الى القمر 2", "work", WORK),
        (
            "موسم الربيع",
            "season",
            "97200000-0000-4000-8000-000000000006",
        ),
        ("Reem Sal", "person", "97600000-0000-4000-8000-000000000002"),
        (
            "استوديو مدار",
            "studio",
            "97600000-0000-4000-8000-000000000001",
        ),
        (
            "Orbit Wor",
            "planet",
            "97700000-0000-4000-8000-000000000001",
        ),
        (
            "Resume fixt",
            "profile",
            "97000000-0000-4000-8000-000000000003",
        ),
    ] {
        let response = request(member, query).send().await.unwrap();
        assert_eq!(response.headers()[header::CACHE_CONTROL], "no-store");
        let value = fixture
            .contract
            .reply(response, "CatalogSearchResults")
            .await;
        let group = items(&value["groups"])
            .iter()
            .find(|group| group["kind"] == kind)
            .unwrap();
        assert_eq!(group["items"][0]["id"], id, "{query}");
    }
    let first = fixture
        .contract
        .reply(
            request(member, "يوميات الكهرمان")
                .query(&[("kind", "episode"), ("pageSize", "2")])
                .send()
                .await
                .unwrap(),
            "CatalogSearchResults",
        )
        .await;
    let second = fixture
        .contract
        .reply(
            request(member, "يوميات الكهرمان")
                .query(&[("kind", "episode"), ("pageSize", "2"), ("page", "2")])
                .send()
                .await
                .unwrap(),
            "CatalogSearchResults",
        )
        .await;
    assert_eq!(first["groups"][0]["total"], second["groups"][0]["total"]);
    assert_ne!(
        first["groups"][0]["items"][0]["id"],
        second["groups"][0]["items"][0]["id"]
    );
    assert!(second["groups"][0]["items"][0]["installmentId"].is_string());
    for query in ["Hidden Film", "استوديو الظل التجريبي"] {
        let hidden = request(member, query).send().await.unwrap();
        assert_eq!(
            fixture.contract.reply(hidden, "CatalogSearchResults").await["groups"],
            json!([])
        );
        let allowed = request(admin, query).send().await.unwrap();
        assert!(
            !items(
                &fixture
                    .contract
                    .reply(allowed, "CatalogSearchResults")
                    .await["groups"]
            )
            .is_empty()
        );
    }
    let limited = fixture.login("friend@demo.local").await;
    let response = request(&limited, "القمر").send().await.unwrap();
    assert_eq!(
        fixture
            .contract
            .reply(response, "CatalogSearchResults")
            .await["groups"],
        json!([])
    );
    let response = request(&limited, "Resume fixture").send().await.unwrap();
    assert_eq!(
        fixture
            .contract
            .reply(response, "CatalogSearchResults")
            .await["groups"][0]["kind"],
        "profile"
    );
    fixture.logout(&limited).await;
    assert_eq!(
        request(member, "القمر")
            .query(&[("page", "2")])
            .send()
            .await
            .unwrap()
            .status(),
        StatusCode::BAD_REQUEST,
    );
}

async fn catalog(fixture: &Fixture, member: &str) {
    let get = |path| fixture.get(path).bearer_auth(member);
    let awards = "/api/v1/catalog/awards?slug=fixture-awards&year=2025";
    let legacy = fixture
        .contract
        .reply(get(awards).send().await.unwrap(), "AwardsPage")
        .await;
    assert!(legacy["programs"][0]["entries"][0].get("work").is_none());
    let response = get(awards)
        .header("prefer", "include=award-work")
        .send()
        .await
        .unwrap();
    vary_prefer(&response);
    let expanded = fixture.contract.reply(response, "AwardsPage").await;
    assert_eq!(expanded["programs"][0]["entries"][0]["workId"], WORK);
    assert_eq!(expanded["programs"][0]["entries"][0]["work"]["id"], WORK);

    let browse =
        get("/api/v1/catalog/browse").query(&[("q", "اِسفار الى القمر 2"), ("sort", "title")]);
    for include in [false, true] {
        let request = browse.try_clone().unwrap();
        let request = if include {
            request.header("prefer", "include=matched-alias")
        } else {
            request
        };
        let response = request.send().await.unwrap();
        assert_eq!(response.status(), StatusCode::OK);
        let page: Value = response.json().await.unwrap();
        let entry = &page["items"][0];
        assert_eq!(entry["work"]["id"], WORK);
        assert_eq!(
            entry.get("matchedAlias").and_then(Value::as_str),
            include.then_some("أَسفارٌ إلى القمر ٢")
        );
    }
    let detail = format!("/api/v1/works/{WORK}");
    for include in [false, true] {
        for (path, schema, key) in [
            ("/api/v1/catalog/episodes", "EpisodesPage", "items"),
            ("/api/v1/catalog/home", "HomeFeed", "recentEpisodes"),
        ] {
            let request = get(path);
            let request = if include {
                request.header("prefer", "include=watch-actions")
            } else {
                request
            };
            let response = request.send().await.unwrap();
            vary_prefer(&response);
            let body = fixture.contract.reply(response, schema).await;
            for episode in items(&body[key]) {
                assert_eq!(episode.get("hasLinkedFile").is_some(), include);
                assert_eq!(episode.get("runtimeMinutes").is_some(), include);
                assert_eq!(episode.get("installmentKind").is_some(), include);
            }
            if schema == "HomeFeed" {
                for work in items(&body["recommendations"]["items"]) {
                    assert_eq!(work.get("releaseStatus").is_some(), include);
                }
            }
        }
        if include {
            let response = get("/api/v1/catalog/home")
                .header("prefer", "include=watch-actions, omit=featured")
                .send()
                .await
                .unwrap();
            vary_prefer(&response);
            let body = fixture.contract.reply(response, "HomeFeed").await;
            assert!(body["featured"].as_array().unwrap().is_empty());
            assert!(
                items(&body["recentEpisodes"])
                    .iter()
                    .all(|episode| episode.get("hasLinkedFile").is_some())
            );
        }
        for (path, schema, fields) in [
            (
                "/api/v1/catalog/filters",
                "CatalogFilters",
                &["artworkId", "description"][..],
            ),
            (detail.as_str(), "WorkDetail", &["artworkId"]),
            ("/api/v1/catalog/facets", "FacetCatalog", &["description"]),
        ] {
            let request = get(path);
            let request = if include {
                request.header("prefer", "include=contextual-catalog")
            } else {
                request
            };
            let response = request.send().await.unwrap();
            vary_prefer(&response);
            let body = fixture.contract.reply(response, schema).await;
            let options = if schema == "FacetCatalog" {
                &items(&body["groups"])
                    .iter()
                    .find(|group| group["key"] == "studios")
                    .unwrap()["options"]
            } else {
                &body["planets"]
            };
            for option in items(options) {
                for field in fields {
                    assert_eq!(option.get(*field).is_some(), include);
                }
            }
        }
    }
    let response = get(&format!("{detail}/state")).send().await.unwrap();
    assert_eq!(
        fixture.contract.reply(response, "WorkViewerState").await["workId"],
        WORK
    );
}

async fn artwork(fixture: &Fixture, member: &str, admin: &str) {
    assert_eq!(
        fixture
            .get(PRIVATE_ART)
            .bearer_auth(member)
            .send()
            .await
            .unwrap()
            .status(),
        StatusCode::NOT_FOUND
    );
    let shared = fixture.get(SHARED_ART).bearer_auth(member);
    let response = shared.try_clone().unwrap().send().await.unwrap();
    assert_eq!(response.status(), StatusCode::OK);
    let etag = response.headers()[header::ETAG].clone();
    assert!(!response.bytes().await.unwrap().is_empty());
    let response = shared
        .header(header::IF_NONE_MATCH, etag)
        .send()
        .await
        .unwrap();
    assert_eq!(response.status(), StatusCode::NOT_MODIFIED);
    assert!(response.bytes().await.unwrap().is_empty());

    let response = fixture
        .get(PRIVATE_ART)
        .bearer_auth(admin)
        .send()
        .await
        .unwrap();
    assert_eq!(response.status(), StatusCode::OK);
    assert!(
        response.headers()[header::CACHE_CONTROL]
            .to_str()
            .unwrap()
            .contains("no-cache")
    );
    let conditional = fixture.get(PRIVATE_ART).header(
        header::IF_NONE_MATCH,
        response.headers()[header::ETAG].clone(),
    );
    let anonymous = conditional.try_clone().unwrap().send().await.unwrap();
    assert_eq!(anonymous.status(), StatusCode::UNAUTHORIZED);
    let denied = conditional
        .try_clone()
        .unwrap()
        .bearer_auth(member)
        .send()
        .await
        .unwrap();
    assert_eq!(denied.status(), StatusCode::NOT_FOUND);
    assert!(!denied.headers().contains_key(header::ETAG));
    let approved = conditional.bearer_auth(admin).send().await.unwrap();
    assert_eq!(approved.status(), StatusCode::NOT_MODIFIED);
    assert!(approved.bytes().await.unwrap().is_empty());
}

async fn media(fixture: &Fixture, member: &str, admin: &str, media_path: &str) {
    let inventory = "/api/v1/admin/media";
    assert_eq!(
        fixture
            .get(inventory)
            .bearer_auth(member)
            .send()
            .await
            .unwrap()
            .status(),
        StatusCode::FORBIDDEN
    );
    let response = fixture
        .get(media_path)
        .query(&[("fixture", "viewer-contract-query-marker")])
        .bearer_auth(member)
        .send()
        .await
        .unwrap();
    assert!(
        response.headers()[header::CACHE_CONTROL]
            .to_str()
            .unwrap()
            .contains("no-store")
    );
    let body = fixture.contract.reply(response, "ServerMediaFiles").await;
    for file in items(&body) {
        assert_eq!(file["workId"], WORK);
        assert_eq!(file["relativePath"], Value::Null);
        assert_eq!(file["probeMetadata"], json!({}));
        assert_eq!(file["trashExpiresAt"], Value::Null);
    }
    let file = items(&body)
        .iter()
        .find(|file| file["byteSize"] == 10)
        .unwrap();
    let response = fixture
        .get(&format!(
            "/api/v1/media/{}/content",
            file["id"].as_str().unwrap()
        ))
        .bearer_auth(member)
        .header(header::RANGE, "bytes=2-5")
        .send()
        .await
        .unwrap();
    assert_eq!(response.status(), StatusCode::PARTIAL_CONTENT);
    assert_eq!(response.headers()[header::CONTENT_RANGE], "bytes 2-5/10");
    assert_eq!(response.headers()[header::CONTENT_LENGTH], "4");
    assert_eq!(response.bytes().await.unwrap().as_ref(), b"2345");

    let response = fixture
        .get(inventory)
        .query(&[("workId", WORK)])
        .bearer_auth(admin)
        .send()
        .await
        .unwrap();
    let body = fixture.contract.reply(response, "ServerMediaPage").await;
    let file = items(&body["items"])
        .iter()
        .find(|file| file["byteSize"] == 10)
        .unwrap();
    assert_eq!(file["relativePath"], "range.mp4");
    assert_eq!(
        file["probeMetadata"],
        json!({"fixturePrivateValue":"inventory-only"})
    );
}
