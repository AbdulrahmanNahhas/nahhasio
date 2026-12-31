use serde::Deserialize;
use uuid::Uuid;

use crate::{
    connection::{CheckError, Session, User},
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
}

impl Browse {
    fn filters(&self) -> String {
        let mut facets = Vec::new();
        if let Some((key, value)) = self.shelf.filter() {
            facets.push(serde_json::json!({"key": key, "include": [value]}));
        }
        if let Some(entity) = &self.entity {
            facets.push(serde_json::json!({"key": entity.kind.facet(), "include": [entity.id]}));
        }
        serde_json::json!({"facets": facets}).to_string()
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
}

#[derive(Clone)]
pub enum Destination {
    Section(Section),
    Admin(Section, u32),
    Home,
    Viewing,
    Directory(EntityKind),
    Browse(Browse),
    Search(Browse),
    Work(Uuid),
    Account,
}

pub enum Page {
    Section(Section),
    Admin(Section, crate::settings::admin::Data),
    Home(HomeFeed),
    Directory(EntityKind, Vec<Entity>),
    Browse(CatalogPage),
    Work(WorkDetail, ViewerState),
    Account(User),
}

impl Destination {
    pub fn load(&self, session: &Session) -> Result<Page, CheckError> {
        match self {
            Self::Section(section) => Ok(Page::Section(*section)),
            Self::Admin(section, number) => {
                crate::settings::admin::load(*section, *number, session)
                    .map(|data| Page::Admin(*section, data))
            }
            Self::Home | Self::Viewing => session.get("/api/v1/catalog/home", &[]).map(Page::Home),
            Self::Directory(kind) => {
                let request = session
                    .request(Method::GET, "/api/v1/catalog/facets")
                    .header("Prefer", "include=contextual-catalog");
                let facets: Facets = session.get_json(request)?;
                let entries = facets
                    .groups
                    .into_iter()
                    .find(|group| group.key == kind.facet())
                    .map(|group| {
                        group
                            .options
                            .into_iter()
                            .filter_map(Entity::from_option)
                            .collect()
                    })
                    .unwrap_or_default();
                Ok(Page::Directory(*kind, entries))
            }
            Self::Browse(browse) | Self::Search(browse) => session
                .get(
                    "/api/v1/catalog/browse",
                    &[
                        ("view", "works"),
                        ("q", &browse.query),
                        ("filters", &browse.filters()),
                        ("page", &browse.number.to_string()),
                        ("pageSize", &PAGE_SIZE.to_string()),
                    ],
                )
                .map(Page::Browse),
            Self::Work(id) => {
                let detail: WorkDetail = session.get(&format!("/api/v1/works/{id}"), &[])?;
                let state: ViewerState = session.get(&format!("/api/v1/works/{id}/state"), &[])?;
                if state.work_id != *id || detail.work.id != *id {
                    return Err(CheckError::InvalidResponse);
                }
                Ok(Page::Work(detail, state))
            }
            Self::Account => session.account().map(Page::Account),
        }
    }

    pub fn results(&self) -> Option<&Browse> {
        match self {
            Self::Browse(browse) | Self::Search(browse) => Some(browse),
            _ => None,
        }
    }
}

#[derive(Deserialize)]
struct Facets {
    groups: Vec<Facet>,
}

#[derive(Deserialize)]
struct Facet {
    key: String,
    options: Vec<FacetOption>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct FacetOption {
    value: String,
    label: String,
    count: u64,
    description: Option<String>,
    artwork_id: Option<Uuid>,
}

pub struct Entity {
    pub id: Uuid,
    pub label: String,
    pub count: u64,
    pub description: Option<String>,
    pub artwork_id: Option<Uuid>,
}

impl Entity {
    fn from_option(option: FacetOption) -> Option<Self> {
        Some(Self {
            id: option.value.parse().ok()?,
            label: option.label,
            count: option.count,
            description: option.description,
            artwork_id: option.artwork_id,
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
    pub featured: Vec<WorkSummary>,
    pub upcoming: Vec<Upcoming>,
    #[serde(default)]
    pub resume: Vec<Viewing>,
    #[serde(default)]
    pub next_up: Vec<Viewing>,
    #[serde(default)]
    pub following_episodes: Vec<Viewing>,
    #[serde(default)]
    pub recent_episodes: Vec<Viewing>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Viewing {
    pub work: WorkSummary,
    pub installment_id: Uuid,
    pub installment_title: String,
    pub episode_id: Option<Uuid>,
    pub episode_number: Option<String>,
    pub episode_title: Option<String>,
    pub artwork: Option<Artwork>,
    pub position_seconds: u32,
    pub duration_seconds: Option<u32>,
    #[serde(default)]
    pub is_played: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Upcoming {
    pub id: Uuid,
    pub work_id: Uuid,
    pub work_title: String,
    pub work_title_ar: Option<String>,
    pub title: String,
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
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WorkSummary {
    pub id: Uuid,
    canonical_title: String,
    title_ar: Option<String>,
    pub release_year: Option<i32>,
    #[serde(default)]
    pub summary: String,
    pub poster: Option<Artwork>,
    pub banner: Option<Artwork>,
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
pub struct WorkDetail {
    #[serde(flatten)]
    pub work: WorkSummary,
    pub installments: Vec<Installment>,
    #[serde(default)]
    pub contributions: Vec<Contribution>,
}

#[derive(Clone, Copy, Deserialize)]
pub struct Artwork {
    pub id: Uuid,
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
    pub description: Option<String>,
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
pub struct Installment {
    pub id: Uuid,
    pub title: String,
    pub summary: String,
    pub episodes: Vec<Episode>,
}

#[derive(Deserialize)]
pub struct Episode {
    pub id: Uuid,
    pub number: String,
    pub title: Option<String>,
    pub summary: String,
    #[serde(rename = "runtimeMinutes")]
    pub runtime_minutes: Option<u32>,
    #[serde(default)]
    pub artwork: Vec<Assignment>,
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
