use std::{collections::HashSet, thread};

use reqwest::Method;
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    catalog::{Browse, BrowsePreset, CatalogEntry, Entity, EntityKind, Facets, WorkSummary},
    connection::{CheckError, Session},
};

#[derive(Default)]
pub struct Shelves {
    pub releases: Vec<CatalogEntry>,
    pub planets: Vec<Planet>,
    pub studios: Vec<Entity>,
    pub people: Vec<Entity>,
    pub winners: Vec<Winner>,
}

impl Shelves {
    pub fn load(session: Session) -> Self {
        thread::scope(|scope| {
            let releases = scope.spawn(|| {
                Browse {
                    number: 1,
                    preset: BrowsePreset::RecentReleases,
                    ..Browse::default()
                }
                .load(&session, 12)
            });
            let planets = scope.spawn(|| planets(&session));
            let winners = scope.spawn(|| winners(&session));
            let mut facets = Facets::load(&session).ok();
            let entities = |facets: &mut Option<Facets>, kind| {
                let mut entries = facets
                    .as_mut()
                    .map(|facets| facets.entries(kind))
                    .unwrap_or_default();
                entries.retain(|entry| entry.count > 0);
                crate::discovery::sort_entities(&mut entries, false, |entry| entry);
                entries.truncate(12);
                entries
            };
            Self {
                releases: releases
                    .join()
                    .ok()
                    .and_then(Result::ok)
                    .map(|page| page.items)
                    .unwrap_or_default(),
                planets: planets.join().ok().and_then(Result::ok).unwrap_or_default(),
                studios: entities(&mut facets, EntityKind::Studio),
                people: entities(&mut facets, EntityKind::Person),
                winners: winners.join().ok().and_then(Result::ok).unwrap_or_default(),
            }
        })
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
