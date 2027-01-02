use std::{collections::HashSet, thread};

use reqwest::Method;
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    calendar::{self, Release},
    catalog::{Browse, CatalogEntry, EpisodeQuery, ViewerState, Viewing, WorkSummary},
    connection::{CheckError, Session},
};

#[derive(Default)]
pub struct Shelves {
    pub movies: Vec<Viewing>,
    pub added: Vec<CatalogEntry>,
    pub upcoming: Option<Vec<Release>>,
}

impl Shelves {
    pub fn load(session: Session) -> Self {
        thread::scope(|scope| {
            let movies = scope.spawn(|| EpisodeQuery::movies().load_page(&session, 12));
            let upcoming = scope.spawn(|| calendar::upcoming_preview(&session));
            let added = Browse {
                number: 1,
                sort: Some("added-desc"),
                ..Browse::default()
            }
            .load(&session, 12);
            Self {
                movies: movies
                    .join()
                    .ok()
                    .and_then(Result::ok)
                    .map(|page| page.items)
                    .unwrap_or_default(),
                added: added.map(|page| page.items).unwrap_or_default(),
                upcoming: upcoming.join().ok().and_then(Result::ok),
            }
        })
    }

    pub fn sync_movies(&mut self, state: &ViewerState) {
        for movie in &mut self.movies {
            if let Some(unit) = state.unit(movie.target()) {
                movie.position_seconds = unit.position_seconds;
                movie.is_played = unit.is_played;
            }
        }
    }
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Planet {
    pub slug: String,
    pub name_ar: String,
    pub name_en: Option<String>,
    pub description: Option<String>,
    pub icon: String,
    pub primary_color: String,
    pub secondary_color: String,
    pub count: u64,
    pub artwork_id: Option<Uuid>,
}

pub fn planets(session: &Session) -> Result<Vec<Planet>, CheckError> {
    #[derive(Deserialize)]
    struct Filters {
        planets: Vec<Planet>,
    }
    let filters: Filters = session.get_json(
        session
            .request(Method::GET, "/api/v1/catalog/filters")
            .header("Prefer", "include=contextual-catalog"),
    )?;
    Ok(filters.planets)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Winner {
    pub work_id: Uuid,
    pub installment_id: Option<Uuid>,
    pub installment_title: Option<String>,
    pub title: String,
    pub poster_id: Option<Uuid>,
    pub year: Option<i32>,
    result: String,
    pub work: Option<WorkSummary>,
}

pub fn winners(session: &Session) -> Result<Vec<Winner>, CheckError> {
    #[derive(Deserialize)]
    struct Program {
        entries: Vec<Winner>,
    }
    #[derive(Deserialize)]
    struct Awards {
        programs: Vec<Program>,
    }
    let awards: Awards = session.get_json(
        session
            .request(Method::GET, "/api/v1/catalog/awards")
            .header("Prefer", "include=award-work"),
    )?;
    let mut seen = HashSet::new();
    Ok(awards
        .programs
        .into_iter()
        .flat_map(|program| program.entries)
        .filter(|entry| entry.result == "winner" && seen.insert(entry.work_id))
        .collect())
}
