//! Work and installment artwork, including Browse customization.
use super::{Action, CARD_ENTER, CARD_EXIT, Card, Display, Kind, Status};
use crate::{
    catalog::{CatalogEntry, WorkSummary},
    home_data::Winner,
};
use nahhas_ui::label;
use rune::{Color, El, el, row};
use rune_kit::Kit;

impl Card {
    pub fn work(work: &WorkSummary, watch_state: Option<&str>) -> Self {
        let year = work.release_year.map(|year| year.to_string());
        let format = work.format.as_deref().and_then(|format| match format {
            "animated" => Some("رسوم متحركة"),
            "live-action" => Some("تمثيل حي"),
            _ => None,
        });
        Self {
            key: format!("work-{}", work.id),
            title: work.title().into(),
            caption: [year.as_deref(), format]
                .into_iter()
                .flatten()
                .collect::<Vec<_>>()
                .join(" · "),
            preview_title: None,
            art: work.poster.or(work.banner).map(|art| art.id),
            episode_tag: None,
            extra_tag: None,
            duration_seconds: None,
            score: work.score.as_ref().and_then(|score| score.points()),
            playable: false,
            markable: false,
            preview_only: false,
            kind: Kind::Work,
            action: Action::Work(work.id, None),
            status: match watch_state {
                Some("watched") => Some(Status::Watched),
                Some("in-progress") => Some(Status::InProgress),
                _ => None,
            },
            progress: None,
        }
    }

    pub fn recommendation(work: &WorkSummary, similarity: Option<u8>) -> Self {
        let mut card = Self::work(work, None);
        card.score = None;
        card.extra_tag = similarity.map(|percent| format!("تشابه \u{2066}{percent}%\u{2069}"));
        card
    }

    pub fn release(entry: &CatalogEntry) -> Self {
        let mut card = Self::work(&entry.work, entry.watch_state.as_deref());
        card.progress = entry
            .watch_progress
            .as_ref()
            .filter(|progress| progress.released_units > 0)
            .map(|progress| {
                (progress.watched_released_units as f32 / progress.released_units as f32).min(1.0)
            });
        if let Some(part) = &entry.installment {
            card.key = format!("release-{}", part.id);
            card.action = Action::Work(entry.work.id, Some(part.id));
            card.art = part.poster.map(|art| art.id).or(card.art);
            card.score = part
                .score
                .as_ref()
                .and_then(|score| score.points())
                .or(card.score);
            let year = part
                .release_date
                .as_deref()
                .and_then(|date| date.get(..4))
                .map(str::to_owned)
                .or_else(|| entry.work.release_year.map(|year| year.to_string()));
            let length = if part.kind.as_deref() == Some("season") {
                part.episode_count
                    .filter(|count| *count > 0)
                    .map(|count| format!("{count} حلقة"))
            } else {
                part.runtime_minutes
                    .map(|minutes| format!("{minutes} دقيقة"))
            };
            let kind = match part.kind.as_deref() {
                Some("movie") => "فيلم",
                Some("special") => "حلقة خاصة",
                _ => &part.title,
            };
            card.caption = [year, Some(kind.into()), length]
                .into_iter()
                .flatten()
                .collect::<Vec<_>>()
                .join(" · ");
        }
        card
    }

    pub fn calendar(work: &WorkSummary, entry: &crate::calendar::Release) -> Self {
        let mut card = Self::work(work, None);
        card.extra_tag = release_tag(&entry.status).map(str::to_owned);
        card.key = format!("calendar-release-{}", entry.id);
        card.action = Action::Work(work.id, Some(entry.installment_id));
        card.art = entry.poster.map(|art| art.id).or(card.art);
        card.score = entry
            .installment
            .as_ref()
            .and_then(|part| part.score.as_ref())
            .and_then(|score| score.points())
            .or(card.score);
        card.caption = entry.caption();
        card
    }

    pub fn browse(
        entry: &CatalogEntry,
        art: crate::browse::Art,
        release: bool,
        group: Option<&str>,
    ) -> Self {
        use crate::browse::Art;
        let mut card = Self::release(entry);
        if let Some(group) = group {
            card.key = format!("{}-{group}", card.key);
        }
        let banner = entry
            .installment
            .as_ref()
            .and_then(|part| part.banner)
            .or(entry.work.banner);
        card.art = match art {
            Art::Banner => banner.map(|art| art.id).or(card.art),
            Art::Logo => entry.work.logo.or(banner).map(|art| art.id).or(card.art),
            _ => card.art,
        };
        if release {
            card.extra_tag = entry
                .status
                .as_deref()
                .and_then(release_tag)
                .map(str::to_owned);
        }
        card
    }

    pub fn with_banner(mut self, banner: Option<crate::catalog::Artwork>) -> Self {
        self.art = banner.map(|art| art.id).or(self.art);
        self
    }

    pub fn in_shelf(mut self, shelf: &str) -> Self {
        self.key = format!("{shelf}-{}", self.key);
        self
    }

    pub fn winner(entry: &Winner) -> Self {
        let caption = [
            Some("فائز".to_owned()),
            entry.year.map(|year| year.to_string()),
            entry.installment_title.clone(),
        ]
        .into_iter()
        .flatten()
        .collect::<Vec<_>>()
        .join(" · ");
        Self {
            key: format!("winner-{}", entry.work_id),
            title: entry.title.clone(),
            caption,
            preview_title: None,
            art: entry
                .poster_id
                .or_else(|| entry.work.as_ref()?.poster.map(|art| art.id)),
            episode_tag: None,
            extra_tag: None,
            duration_seconds: None,
            score: entry
                .work
                .as_ref()
                .and_then(|work| work.score.as_ref())
                .and_then(|score| score.points()),
            playable: false,
            markable: false,
            preview_only: false,
            kind: Kind::Work,
            action: Action::Work(entry.work_id, entry.installment_id),
            status: None,
            progress: None,
        }
    }

    pub(super) fn work_overlays(
        &self,
        mut art: El,
        lifted: bool,
        display: Display,
        theme: &Kit,
    ) -> El {
        if display.score
            && let Some(score) = self.score
        {
            let color = match score {
                90..=100 => Color::srgb(0x5cbffc),
                75..=89 => Color::srgb(0x52c485),
                _ => Color::srgb(0xfaa645),
            };
            art = art.child(
                row().pin(Some(8.0), Some(8.0), Some(8.0), None).child(
                    el().key("work-score")
                        .size(32.0, 26.0)
                        .center()
                        .radius(8.0)
                        .fill(color)
                        .child(label(score.to_string(), theme).color(Color::BLACK)),
                ),
            );
        }
        if display.status && !lifted {
            let edge = self
                .status
                .map_or(theme.c.text_muted, |status| status.color(theme));
            art = art.child(
                el().key("work-watch-edge")
                    .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                    .radius(theme.radius.lg)
                    .border(2.5, Color::TRANSPARENT)
                    .group_border(edge)
                    .group_motion(CARD_ENTER, CARD_EXIT)
                    .a11y_hidden(),
            );
        }
        art
    }
}

fn release_tag(status: &str) -> Option<&'static str> {
    match status {
        "announced" => Some("مُعلن"),
        "airing" | "ongoing" => Some("يُعرض"),
        "completed" => Some("مكتمل"),
        _ => None,
    }
}
