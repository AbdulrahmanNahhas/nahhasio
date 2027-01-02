use serde::Deserialize;
use uuid::Uuid;

use crate::{
    connection::{CheckError, Session},
    home_data,
    navigation::Section,
    sources::Target,
};
use reqwest::Method;

const PAGE_SIZE: u64 = 24;

#[derive(Default, Clone, Copy, PartialEq)]
pub enum Shelf {
    #[default]
    All,
    Favorites,
    InProgress,
    Watched,
    Unwatched,
}

impl Shelf {
    pub fn label(self) -> &'static str {
        match self {
            Self::All => "الكل",
            Self::Favorites => "المفضلة",
            Self::InProgress => "قيد المشاهدة",
            Self::Watched => "شاهدتها",
            Self::Unwatched => "لم أشاهدها",
        }
    }

    pub fn key(self) -> &'static str {
        match self {
            Self::All => "all",
            Self::Favorites => "favorites",
            Self::InProgress => "in-progress",
            Self::Watched => "watched",
            Self::Unwatched => "unwatched",
        }
    }

    pub const ALL: [Self; 5] = [
        Self::All,
        Self::Favorites,
        Self::InProgress,
        Self::Watched,
        Self::Unwatched,
    ];

    fn filter(self) -> Option<(&'static str, &'static str)> {
        let (key, value) = match self {
            Self::All => return None,
            Self::Favorites => ("favoriteStates", "favorite"),
            Self::InProgress => ("watchStates", "in-progress"),
            Self::Watched => ("watchStates", "watched"),
            Self::Unwatched => ("watchStates", "unwatched"),
        };
        Some((key, value))
    }
}

#[derive(Clone, Default)]
pub struct Browse {
    pub query: String,
    pub shelf: Shelf,
    pub number: u64,
    pub entity: Option<EntityFilter>,
    pub preset: BrowsePreset,
    pub sort: Option<&'static str>,
    pub include_hidden: bool,
    pub options: crate::browse::QueryOptions,
}

#[derive(Clone, Default)]
pub enum BrowsePreset {
    #[default]
    Works,
    Picks,
    Planet(Box<home_data::Planet>),
}

impl Browse {
    pub fn installments(&self) -> bool {
        self.options.installments.unwrap_or(false)
    }

    pub fn default_sort(&self) -> &'static str {
        match self.preset {
            BrowsePreset::Picks => "score-desc",
            _ => "year-desc",
        }
    }

    fn filters(&self) -> String {
        let mut facets = self.options.library_facets();
        if let Some((key, value)) = self.shelf.filter() {
            facets
                .entry(key.into())
                .or_default()
                .required
                .push(value.into());
        }
        if let Some(entity) = &self.entity {
            facets
                .entry(entity.kind.facet().into())
                .or_default()
                .required
                .push(entity.id.to_string());
        }
        match &self.preset {
            BrowsePreset::Picks => {
                facets
                    .entry("releaseStates".into())
                    .or_default()
                    .required
                    .push("released".into());
            }
            BrowsePreset::Planet(planet) => {
                facets
                    .entry("planets".into())
                    .or_default()
                    .required
                    .push(planet.slug.clone());
            }
            BrowsePreset::Works => {}
        }
        self.options.filters.json(facets)
    }

    pub fn load(&self, session: &Session, size: u64) -> Result<CatalogPage, CheckError> {
        self.load_page(session, size, false)
    }

    pub fn load_with_installment_banners(
        &self,
        session: &Session,
        size: u64,
    ) -> Result<CatalogPage, CheckError> {
        self.load_page(session, size, true)
    }

    fn load_page(
        &self,
        session: &Session,
        size: u64,
        installment_banners: bool,
    ) -> Result<CatalogPage, CheckError> {
        let filters = self.filters();
        let number = self.number.to_string();
        let size = size.to_string();
        let from = self.options.filters.year_from.map(|year| year.to_string());
        let to = self.options.filters.year_to.map(|year| year.to_string());
        let mut params = vec![
            (
                "view",
                if self.installments() {
                    "installments"
                } else {
                    "works"
                },
            ),
            ("sort", self.sort.unwrap_or(self.default_sort())),
            ("group", self.options.group.unwrap_or("none")),
            (
                "privacy",
                if self.options.private_only {
                    "private"
                } else if self.include_hidden
                    || self
                        .entity
                        .as_ref()
                        .is_some_and(|entity| entity.include_hidden)
                {
                    "all"
                } else {
                    "public"
                },
            ),
            ("q", &self.query),
            ("filters", &filters),
            ("page", &number),
            ("pageSize", &size),
        ];
        params.extend(from.as_deref().map(|year| ("yearFrom", year)));
        params.extend(to.as_deref().map(|year| ("yearTo", year)));
        let request = session.request_with_query(Method::GET, "/api/v1/catalog/browse", &params);
        session.get_json(if installment_banners {
            request.header("Prefer", "include=installment-banner")
        } else {
            request
        })
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum EntityKind {
    Person,
    Studio,
}

impl EntityKind {
    pub fn facet(self) -> &'static str {
        match self {
            Self::Person => "contributors",
            Self::Studio => "studios",
        }
    }

    pub fn title(self) -> &'static str {
        match self {
            Self::Person => "الصنّاع",
            Self::Studio => "الاستوديوهات",
        }
    }
}

#[derive(Clone)]
pub struct EntityFilter {
    pub kind: EntityKind,
    pub id: Uuid,
    pub name: String,
    pub include_hidden: bool,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct EpisodeQuery {
    pub library: &'static str,
    pub text: String,
    pub kind: ReleaseKind,
    pub watch: &'static str,
    pub visibility: &'static str,
    pub page: u64,
}

impl Default for EpisodeQuery {
    fn default() -> Self {
        Self {
            library: "all",
            text: String::new(),
            kind: ReleaseKind::Episodes,
            watch: "all",
            visibility: "public",
            page: 1,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ReleaseKind {
    Episodes,
    Movies,
}

impl ReleaseKind {
    pub fn key(self) -> &'static str {
        match self {
            Self::Episodes => "episodes",
            Self::Movies => "movies",
        }
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EpisodeResults {
    pub items: Vec<Viewing>,
    pub total: u64,
    pub page: u64,
    pub page_size: u64,
}

impl EpisodeResults {
    pub fn has_more(&self) -> bool {
        self.page < 100_000 && self.page * self.page_size < self.total
    }

    pub fn append(&mut self, batch: Self) {
        let mut ids = self
            .items
            .iter()
            .map(Viewing::id)
            .collect::<std::collections::HashSet<_>>();
        self.page = batch.page;
        // An empty batch ends this feed even if a concurrent catalog edit made the total stale.
        self.total = if batch.items.is_empty() {
            self.items.len() as u64
        } else {
            batch.total
        };
        self.items
            .extend(batch.items.into_iter().filter(|item| ids.insert(item.id())));
    }
}

impl EpisodeQuery {
    pub fn is_movies(&self) -> bool {
        self.kind == ReleaseKind::Movies
    }

    pub fn movies() -> Self {
        Self {
            kind: ReleaseKind::Movies,
            ..Self::default()
        }
    }

    pub fn load(&self, session: &Session) -> Result<EpisodeResults, CheckError> {
        self.load_page(session, 36)
    }

    pub fn load_page(&self, session: &Session, size: u64) -> Result<EpisodeResults, CheckError> {
        let page = self.page.to_string();
        let page_size = size.to_string();
        let mut params = vec![
            ("q", self.text.as_str()),
            ("kind", self.kind.key()),
            ("watchState", self.watch),
            ("visibility", self.visibility),
            ("page", &page),
            ("pageSize", &page_size),
        ];
        if self.library != "all" {
            params.push(("library", self.library));
        }
        let results: EpisodeResults = session.get_json(
            session
                .request_with_query(Method::GET, "/api/v1/catalog/episodes", &params)
                .header("Prefer", "include=watch-actions"),
        )?;
        if results.page != self.page
            || results.page_size != size
            || results.items.len() as u64 > size
        {
            return Err(CheckError::InvalidResponse);
        }
        Ok(results)
    }
}

#[derive(Clone)]
pub enum Destination {
    Discover,
    Member(Uuid),
    Activity(Uuid, String, u64),
    Section(Section),
    Admin(Section, u32),
    Home,
    Viewing,
    Episodes(EpisodeQuery),
    Calendar(crate::calendar::Query),
    CardLab,
    Planets,
    Awards,
    Trailers(crate::trailers::Query),
    Directory(EntityKind, bool),
    Browse(Browse),
    Search(crate::search::Query),
    Work(Uuid),
    Account,
}

pub enum Page {
    Discover(Vec<crate::family::Member>),
    Activity(crate::family::Entries),
    Section(Section),
    Admin(Section, crate::settings::admin::Data),
    Home(HomeFeed),
    Calendar(crate::calendar::Releases),
    CardLab(Box<crate::card_lab::Examples>),
    Episodes(EpisodeResults),
    Directory(EntityKind, Vec<Entity>),
    Planets(Vec<home_data::Planet>),
    Awards(Vec<home_data::Winner>),
    Trailers(crate::trailers::Page),
    Browse(CatalogPage),
    Search(crate::search::Results),
    Work(Box<WorkDetail>, ViewerState),
    Account(crate::family::Profile),
}

impl Destination {
    pub fn load(&self, session: &Session) -> Result<Page, CheckError> {
        match self {
            Self::Discover => match session.get("/api/v1/profiles", &[]) {
                Ok(members) => Ok(Page::Discover(members)),
                Err(CheckError::NotFound) => Ok(Page::Discover(vec![])),
                Err(error) => Err(error),
            },
            Self::Member(id) => crate::family::Profile::load(session, *id).map(Page::Account),
            Self::Activity(id, key, page) => session
                .get(
                    &format!("/api/v1/profiles/{id}/entries"),
                    &[("section", key), ("page", &page.to_string())],
                )
                .map(Page::Activity),
            Self::Section(section) => Ok(Page::Section(*section)),
            Self::Admin(section, number) => {
                crate::settings::admin::load(*section, *number, session)
                    .map(|data| Page::Admin(*section, data))
            }
            Self::Home | Self::Viewing => session
                .get_json(
                    session
                        .request(Method::GET, "/api/v1/catalog/home")
                        .header("Prefer", "include=watch-actions, omit=featured"),
                )
                .map(Page::Home),
            Self::Calendar(query) => query.load(session).map(Page::Calendar),
            Self::CardLab => crate::card_lab::Examples::load(session).map(Page::CardLab),
            Self::Episodes(query) => query.load(session).map(Page::Episodes),
            Self::Planets => home_data::planets(session).map(Page::Planets),
            Self::Awards => home_data::winners(session).map(Page::Awards),
            Self::Trailers(query) => query.load(session).map(Page::Trailers),
            Self::Directory(kind, include_hidden) => Ok(Page::Directory(
                *kind,
                Facets::load_with_privacy(session, *include_hidden)?.entries(*kind),
            )),
            Self::Browse(browse) => browse.load(session, PAGE_SIZE).map(Page::Browse),
            Self::Search(query) => query.load(session).map(Page::Search),
            Self::Work(id) => {
                let detail: WorkDetail = session.get(&format!("/api/v1/works/{id}"), &[])?;
                let state: ViewerState = session.get(&format!("/api/v1/works/{id}/state"), &[])?;
                if state.work_id != *id || detail.work.id != *id {
                    return Err(CheckError::InvalidResponse);
                }
                Ok(Page::Work(Box::new(detail), state))
            }
            Self::Account => {
                crate::family::Profile::load(session, session.user.account_id).map(Page::Account)
            }
        }
    }

    pub fn results(&self) -> Option<&Browse> {
        match self {
            Self::Browse(browse) => Some(browse),
            _ => None,
        }
    }

    pub fn wide_catalog(&self) -> bool {
        matches!(
            self,
            Self::Discover
                | Self::Trailers(_)
                | Self::Episodes(_)
                | Self::Directory(..)
                | Self::Planets
                | Self::Calendar(_)
                | Self::CardLab
                | Self::Work(_)
        ) || self.results().is_some()
    }
}

#[derive(Deserialize)]
pub struct Facets {
    pub groups: Vec<Facet>,
}

impl Facets {
    pub fn load(session: &Session) -> Result<Self, CheckError> {
        Self::load_with_privacy(session, false)
    }

    fn load_with_privacy(session: &Session, include_hidden: bool) -> Result<Self, CheckError> {
        session.get_json(
            session
                .request_with_query(
                    Method::GET,
                    "/api/v1/catalog/facets",
                    &[("privacy", if include_hidden { "all" } else { "public" })],
                )
                .header("Prefer", "include=contextual-catalog"),
        )
    }

    pub fn entries(&mut self, kind: EntityKind) -> Vec<Entity> {
        self.groups
            .iter_mut()
            .find(|group| group.key == kind.facet())
            .map(|group| {
                std::mem::take(&mut group.options)
                    .into_iter()
                    .filter_map(Entity::from_option)
                    .collect()
            })
            .unwrap_or_default()
    }
}

#[derive(Deserialize)]
pub struct Facet {
    pub key: String,
    pub label: String,
    pub options: Vec<FacetOption>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FacetOption {
    pub value: String,
    pub label: String,
    pub count: u64,
    artwork_id: Option<Uuid>,
    #[serde(default)]
    pub search_terms: Vec<String>,
    #[serde(default)]
    roles: Vec<EntityRole>,
    #[serde(default)]
    languages: Vec<String>,
}

#[derive(Deserialize)]
pub struct EntityRole {
    pub value: String,
    pub label: String,
    #[serde(default)]
    pub languages: Vec<String>,
}

pub struct Entity {
    pub id: Uuid,
    pub label: String,
    pub count: u64,
    pub artwork_id: Option<Uuid>,
    pub search_terms: Vec<String>,
    pub roles: Vec<EntityRole>,
    pub languages: Vec<String>,
}

impl Entity {
    fn from_option(option: FacetOption) -> Option<Self> {
        Some(Self {
            id: option.value.parse().ok()?,
            label: option.label,
            count: option.count,
            artwork_id: option.artwork_id,
            search_terms: option.search_terms,
            roles: option.roles,
            languages: option.languages,
        })
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ViewerState {
    pub work_id: Uuid,
    pub is_favorite: bool,
    units: Vec<Unit>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Unit {
    installment_id: Uuid,
    episode_id: Option<Uuid>,
    pub is_released: bool,
    pub is_played: bool,
    pub position_seconds: u32,
    pub revision: Option<u64>,
    pub updated_at: Option<String>,
}

impl ViewerState {
    pub fn units(&self) -> impl Iterator<Item = (Target, &Unit)> + Clone {
        self.units.iter().map(|unit| {
            let target = Target {
                work: self.work_id,
                installment_id: unit.installment_id,
                episode_id: unit.episode_id,
            };
            (target, unit)
        })
    }

    pub fn unit(&self, target: Target) -> Option<&Unit> {
        self.units.iter().find(|unit| {
            self.work_id == target.work
                && unit.installment_id == target.installment_id
                && unit.episode_id == target.episode_id
        })
    }
}

pub enum Change {
    Favorite(Uuid, bool),
    Watched(Target, bool),
    Progress(Target, serde_json::Value),
}

impl Change {
    pub fn progress(target: Target, baseline: &Unit, position: f64, duration: f64) -> Option<Self> {
        if baseline.installment_id != target.installment_id
            || baseline.episode_id != target.episode_id
            || !baseline.is_released
            || !position.is_finite()
            || position < 0.0
            || !(1.0..=31_536_000.0).contains(&duration)
        {
            return None;
        }
        let mut data = serde_json::to_value(target).ok()?;
        if let Some(revision) = baseline.revision {
            data["expectedRevision"] = revision.into();
        } else if let Some(updated) = &baseline.updated_at {
            data["expectedUpdatedAt"] = updated.clone().into();
        }
        data["positionSeconds"] = (position.min(duration) as u32).into();
        data["durationSeconds"] = (duration as u32).into();
        Some(Self::Progress(target, data))
    }

    pub fn apply(self, session: &Session) -> Result<ViewerState, CheckError> {
        session.server.verify()?;
        let (id, method, route, body) = match self {
            Self::Favorite(id, value) => (
                id,
                Method::PUT,
                "favorite",
                serde_json::json!({"isFavorite":value}),
            ),
            Self::Watched(target, value) => {
                let mut data =
                    serde_json::to_value(target).map_err(|_| CheckError::InvalidResponse)?;
                data["isPlayed"] = value.into();
                (target.work, Method::PATCH, "watched", data)
            }
            Self::Progress(target, data) => (target.work, Method::PATCH, "tracking", data),
        };
        let request = session
            .request(method, &format!("/api/v1/works/{id}/{route}"))
            .json(&body);
        let updated: ViewerState = session.media_json(request)?;
        if updated.work_id != id {
            return Err(CheckError::InvalidResponse);
        }
        Ok(updated)
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HomeFeed {
    #[serde(default)]
    pub comments: Vec<FamilyActivity>,
    #[serde(default)]
    pub resume: Vec<Viewing>,
    #[serde(default)]
    pub next_up: Vec<Viewing>,
    #[serde(default)]
    pub following_episodes: Vec<Viewing>,
    #[serde(default)]
    pub recent_episodes: Vec<Viewing>,
    pub recommendations: Option<Recommendations>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FamilyActivity {
    pub id: Uuid,
    pub author_name: String,
    pub avatar_key: Option<String>,
    pub created_at: Option<String>,
    pub rating: Option<i32>,
    pub work: WorkSummary,
    pub kind: String,
}

#[derive(Deserialize)]
pub struct Recommendations {
    pub items: Vec<WorkSummary>,
    #[serde(default)]
    pub matches: Vec<WorkMatch>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WorkMatch {
    pub work_id: Uuid,
    pub percentage: u8,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Viewing {
    pub work: WorkSummary,
    pub installment_id: Uuid,
    pub installment_title: String,
    pub installment_kind: Option<String>,
    pub episode_id: Option<Uuid>,
    pub episode_number: Option<String>,
    pub episode_title: Option<String>,
    pub artwork: Option<Artwork>,
    pub release_date: Option<String>,
    pub position_seconds: u32,
    pub duration_seconds: Option<u32>,
    pub runtime_minutes: Option<u32>,
    #[serde(default)]
    pub is_played: bool,
    pub has_linked_file: Option<bool>,
    pub is_released: Option<bool>,
}

impl Viewing {
    pub fn runtime_seconds(&self) -> Option<u32> {
        self.duration_seconds
            .filter(|&seconds| seconds > 0)
            .or_else(|| {
                self.runtime_minutes
                    .map(|minutes| minutes.saturating_mul(60))
            })
            .filter(|&seconds| seconds > 0)
    }

    pub fn id(&self) -> Uuid {
        self.episode_id.unwrap_or(self.installment_id)
    }

    pub fn target(&self) -> Target {
        Target {
            work: self.work.id,
            installment_id: self.installment_id,
            episode_id: self.episode_id,
        }
    }

    pub fn can_play(&self) -> bool {
        self.is_released != Some(false)
            && (self.has_linked_file != Some(false)
                || self.work.playback_policy.as_deref() != Some("files-only"))
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Upcoming {
    pub id: Uuid,
    pub title: String,
    pub kind: Option<String>,
    pub release_date: Option<String>,
    pub runtime_minutes: Option<u32>,
    pub episode_count: Option<u32>,
    pub poster: Option<Artwork>,
    pub banner: Option<Artwork>,
    pub score: Option<Score>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CatalogPage {
    pub items: Vec<CatalogEntry>,
    pub total: u64,
    pub page: u64,
    pub page_size: u64,
}

#[derive(Deserialize)]
pub struct CatalogEntry {
    pub work: WorkSummary,
    #[serde(rename = "watchState")]
    pub watch_state: Option<String>,
    pub installment: Option<Upcoming>,
    #[serde(rename = "groupKey")]
    pub group_key: Option<String>,
    pub status: Option<String>,
    #[serde(rename = "watchProgress")]
    pub watch_progress: Option<CatalogProgress>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CatalogProgress {
    pub released_units: u32,
    pub watched_released_units: u32,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WorkSummary {
    pub id: Uuid,
    canonical_title: String,
    title_ar: Option<String>,
    pub release_year: Option<i32>,
    pub release_status: Option<String>,
    #[serde(default)]
    pub summary: String,
    pub poster: Option<Artwork>,
    pub banner: Option<Artwork>,
    pub logo: Option<Artwork>,
    pub score: Option<Score>,
    pub format: Option<String>,
    pub age: Option<String>,
    pub playback_policy: Option<String>,
}

#[derive(Deserialize)]
pub struct Score {
    pub rating: Option<f32>,
}

impl Score {
    pub fn points(&self) -> Option<u8> {
        self.rating
            .filter(|value| (0.0..=10.0).contains(value))
            .map(|value| (value * 10.0).round() as u8)
    }
}

impl WorkSummary {
    pub fn title(&self) -> &str {
        self.title_ar
            .as_deref()
            .filter(|title| !title.is_empty())
            .unwrap_or(&self.canonical_title)
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WorkDetail {
    #[serde(flatten)]
    pub work: WorkSummary,
    pub installments: Vec<Installment>,
    #[serde(default)]
    pub contributions: Vec<Contribution>,
    pub audience: Option<String>,
    pub content_warnings: Option<String>,
    pub analysis_notes: Option<String>,
    pub sexuality_risk: Option<String>,
    pub behavioral_risk: Option<String>,
    pub theology_risk: Option<String>,
    #[serde(default)]
    pub genres: Vec<DetailLabel>,
    #[serde(default)]
    pub tones: Vec<DetailLabel>,
    #[serde(default)]
    pub tags: Vec<DetailLabel>,
    #[serde(default)]
    pub countries: Vec<DetailLabel>,
    #[serde(default)]
    pub languages: Vec<String>,
    #[serde(default)]
    pub trivia: Vec<String>,
    #[serde(default)]
    pub awards: Vec<WorkAward>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DetailLabel {
    pub slug: String,
    pub label_ar: Option<String>,
    pub label_en: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WorkAward {
    pub organization_name: String,
    pub category: String,
    pub year: Option<i32>,
    pub result: Option<String>,
}

#[derive(Clone, Copy, Deserialize)]
pub struct Artwork {
    pub id: Uuid,
    pub width: Option<u32>,
    pub height: Option<u32>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Assignment {
    pub id: Uuid,
    pub role: String,
    #[serde(default)]
    pub is_primary: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Contribution {
    pub id: Uuid,
    pub name: String,
    pub kind: String,
    pub role_label_ar: Option<String>,
    pub role_label_en: Option<String>,
    #[serde(default)]
    pub artwork: Vec<Assignment>,
}

pub fn assigned_artwork(assignments: &[Assignment], role: &str) -> Option<Uuid> {
    assignments
        .iter()
        .filter(|art| art.role == role)
        .max_by_key(|art| art.is_primary)
        .or_else(|| assignments.first())
        .map(|art| art.id)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Installment {
    pub id: Uuid,
    pub kind: Option<String>,
    pub title: String,
    pub summary: String,
    pub episodes: Vec<Episode>,
    pub release_date: Option<String>,
    pub runtime_minutes: Option<u32>,
    pub status: Option<String>,
    pub scores: Option<Criteria>,
    #[serde(default)]
    pub artwork: Vec<Assignment>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Criteria {
    pub story: Option<f32>,
    pub characters: Option<f32>,
    pub depth: Option<f32>,
    pub world_building: Option<f32>,
    pub originality: Option<f32>,
    pub craft: Option<f32>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Episode {
    pub id: Uuid,
    pub number: String,
    pub title: Option<String>,
    pub summary: String,
    pub runtime_minutes: Option<u32>,
    pub release_date: Option<String>,
    #[serde(default)]
    pub artwork: Vec<Assignment>,
}

pub fn episode_label(number: &str) -> String {
    let number = number.strip_suffix(".00").unwrap_or(number);
    format!("الحلقة \u{2066}{number}\u{2069}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn progress_matches_the_selected_unit_and_keeps_the_revision() {
        let target = Target {
            work: Uuid::nil(),
            installment_id: Uuid::from_u128(1),
            episode_id: Some(Uuid::from_u128(2)),
        };
        let mut unit = Unit {
            installment_id: target.installment_id,
            episode_id: target.episode_id,
            is_released: true,
            is_played: false,
            position_seconds: 0,
            revision: Some(7),
            updated_at: Some("older".into()),
        };
        let Some(Change::Progress(_, data)) = Change::progress(target, &unit, 35.0, 30.1) else {
            panic!("missing sample");
        };
        assert_eq!(
            data,
            serde_json::json!({
                "installmentId":target.installment_id, "episodeId":target.episode_id,
                "positionSeconds":30, "durationSeconds":30, "expectedRevision":7
            })
        );
        for (position, duration) in [(f64::NAN, 2.0), (-1., 10.), (0., 0.), (0., f64::INFINITY)] {
            assert!(Change::progress(target, &unit, position, duration).is_none());
        }
        unit.revision = None;
        let Some(Change::Progress(_, data)) = Change::progress(target, &unit, 3.9, 12.) else {
            panic!("missing timestamp fallback");
        };
        assert_eq!(data["expectedUpdatedAt"], "older");
        assert_eq!(data["positionSeconds"], 3);
        unit.episode_id = None;
        assert!(Change::progress(target, &unit, 3., 12.).is_none());
    }
}
