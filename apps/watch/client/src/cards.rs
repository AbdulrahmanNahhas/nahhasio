//! Watch artwork cards and their shared preview interaction.

use std::{
    hash::{BuildHasher, RandomState},
    rc::Rc,
    sync::LazyLock,
};

use nahhas_ui::{icons, label, muted};
use rune::{
    Align, Color, Curve, Cx, Easing, El, Icon, Key, Live, ScrollSpec, Spring, SurfaceFit,
    TextStyle, Transition, col, el, hex, icon, row,
};
use rune_kit::{
    Badge, BadgeVariant, Button, ButtonVariant, ControlSize, Kit, Sheet, SheetDetent, SheetState,
    headless::Dialog,
};
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::{
        Browse, BrowsePreset, CatalogEntry, Change, Contribution, Destination, Entity,
        EntityFilter, EntityKind, Episode, Page, Viewing, WorkSummary, assigned_artwork,
    },
    home_data::{Planet, Winner},
    sources::Target,
};

pub const GAP: f32 = 12.0;
pub const SHELF_GAP: f32 = 18.0;
const PREVIEW_FLIGHT: Curve = Curve::Tween {
    duration: 0.17,
    easing: Easing::EASE_OUT,
};
const PREVIEW_FADE: Curve = Curve::Tween {
    duration: 0.11,
    easing: Easing::EASE_OUT,
};

#[derive(Clone, Copy)]
pub enum Kind {
    Work,
    Person,
    Studio,
    Episode,
    Planet,
}

impl Kind {
    fn ratio(self) -> f32 {
        match self {
            Self::Work => 2.0 / 3.0,
            Self::Person => 4.0 / 5.0,
            Self::Studio => 1.0,
            Self::Episode | Self::Planet => 16.0 / 9.0,
        }
    }

    fn glyph(self) -> &'static Icon {
        match self {
            Self::Work => &icons::OUTLINE_VIDEO,
            Self::Person => &icons::GLASSES,
            Self::Studio => &icons::CUBE,
            Self::Episode => &icons::OUTLINE_LIST_CHANGELOG,
            Self::Planet => &icons::CUBE,
        }
    }

    fn min_width(self) -> f32 {
        match self {
            Self::Work | Self::Person | Self::Studio => 121.0,
            Self::Episode | Self::Planet => 195.0,
        }
    }
}

impl From<EntityKind> for Kind {
    fn from(value: EntityKind) -> Self {
        match value {
            EntityKind::Person => Self::Person,
            EntityKind::Studio => Self::Studio,
        }
    }
}

#[derive(Clone)]
enum Action {
    Work(Uuid, Option<Uuid>),
    Episode(Target),
    Entity(EntityFilter),
    Planet(Rc<Planet>),
}

impl Action {
    fn label(&self) -> &'static str {
        match self {
            Self::Work(..) => "افتح العمل",
            Self::Episode(_) => "اعرض تفاصيل المشاهدة",
            Self::Entity(_) | Self::Planet(_) => "اعرض الأعمال",
        }
    }

    fn activate(&self, watch: &mut Watch) {
        if watch.busy {
            return;
        }
        watch.card_preview.close();
        match self {
            Self::Work(id, part) => {
                watch.navigate(Destination::Work(*id));
                watch.installment = *part;
            }
            Self::Episode(target) => {
                if !matches!(&watch.page, Some(Page::Work(detail, _)) if detail.work.id == target.work)
                {
                    watch.navigate(Destination::Work(target.work));
                }
                watch.open_work_unit(*target);
            }
            Self::Entity(entity) => watch.follow(Destination::Browse(Browse {
                entity: Some(entity.clone()),
                number: 1,
                ..Browse::default()
            })),
            Self::Planet(planet) => watch.follow(Destination::Browse(Browse {
                preset: BrowsePreset::Planet(Box::new(planet.as_ref().clone())),
                number: 1,
                ..Browse::default()
            })),
        }
    }
}

#[derive(Clone, Copy)]
enum Status {
    Watched,
    InProgress,
}

impl Status {
    fn label(self) -> &'static str {
        match self {
            Self::Watched => "تمّت مشاهدته",
            Self::InProgress => "قيد المشاهدة",
        }
    }
}

pub struct Card {
    key: String,
    title: String,
    caption: String,
    preview_title: Option<String>,
    art: Option<Uuid>,
    episode_tag: Option<String>,
    extra_tag: Option<String>,
    score: Option<u8>,
    playable: bool,
    kind: Kind,
    action: Action,
    status: Option<Status>,
    progress: Option<f32>,
    release_edge: ReleaseEdge,
}

#[derive(Clone, Copy, Default)]
enum ReleaseEdge {
    #[default]
    Unknown,
    Ongoing,
    Complete,
}

impl ReleaseEdge {
    fn from_status(status: Option<&str>) -> Self {
        match status {
            Some("completed") => Self::Complete,
            Some("airing" | "ongoing") => Self::Ongoing,
            _ => Self::Unknown,
        }
    }

    fn color(self, theme: &Kit) -> Color {
        match self {
            Self::Complete => Color::srgb(0x52c485),
            Self::Ongoing => Color::srgb(0xe4bc5d),
            Self::Unknown => theme.c.text_muted,
        }
    }
}

#[derive(Clone, Copy)]
pub struct Display {
    pub title: bool,
    pub metadata: bool,
    pub status: bool,
    pub score: bool,
    pub play: bool,
    pub watched_badge: bool,
    pub aspect_ratio: Option<f32>,
    pub fit_art: bool,
    pub watch_overlay: bool,
}

impl Default for Display {
    fn default() -> Self {
        Self {
            title: true,
            metadata: true,
            status: true,
            score: true,
            play: false,
            watched_badge: false,
            aspect_ratio: None,
            fit_art: false,
            watch_overlay: false,
        }
    }
}

impl Card {
    pub fn planet(planet: &Planet) -> Self {
        Self {
            key: format!("planet-{}", planet.slug),
            title: planet.name_ar.clone(),
            caption: String::new(),
            preview_title: None,
            art: planet.artwork_id,
            episode_tag: None,
            extra_tag: None,
            score: None,
            playable: false,
            kind: Kind::Planet,
            action: Action::Planet(Rc::new(planet.clone())),
            status: None,
            progress: None,
            release_edge: ReleaseEdge::Unknown,
        }
    }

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
            score: work.score.as_ref().and_then(|score| score.points()),
            playable: false,
            kind: Kind::Work,
            action: Action::Work(work.id, None),
            status: match watch_state {
                Some("watched") => Some(Status::Watched),
                Some("in-progress") => Some(Status::InProgress),
                _ => None,
            },
            progress: None,
            release_edge: ReleaseEdge::from_status(work.release_status.as_deref()),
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
        if entry.status.is_some() {
            card.release_edge = ReleaseEdge::from_status(entry.status.as_deref());
        }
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
        card.release_edge = ReleaseEdge::from_status(Some(&entry.status));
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
            card.extra_tag = match entry.status.as_deref() {
                Some("announced") => Some("مُعلن"),
                Some("airing" | "ongoing") => Some("يُعرض"),
                Some("completed") => Some("مكتمل"),
                _ => None,
            }
            .map(str::to_owned);
        }
        card.progress = entry
            .watch_progress
            .as_ref()
            .filter(|progress| progress.released_units > 0)
            .map(|progress| {
                (progress.watched_released_units as f32 / progress.released_units as f32)
                    .clamp(0.0, 1.0)
            });
        card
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
            score: entry
                .work
                .as_ref()
                .and_then(|work| work.score.as_ref())
                .and_then(|score| score.points()),
            playable: false,
            kind: Kind::Work,
            action: Action::Work(entry.work_id, entry.installment_id),
            status: None,
            progress: None,
            release_edge: ReleaseEdge::from_status(
                entry
                    .work
                    .as_ref()
                    .and_then(|work| work.release_status.as_deref()),
            ),
        }
    }

    pub fn viewing(section: &str, item: &Viewing) -> Self {
        let target = item.target();
        let episode_tag = item
            .episode_number
            .as_deref()
            .map(crate::catalog::episode_label);
        let episode_title = item
            .episode_title
            .as_deref()
            .filter(|title| !title.trim().is_empty());
        let (title, caption) = match episode_title.or(episode_tag.as_deref()) {
            Some(title) => (
                title.into(),
                format!("{} — {}", item.work.title(), item.installment_title),
            ),
            None => (item.work.title().into(), item.installment_title.clone()),
        };
        let progress = item
            .duration_seconds
            .filter(|&duration| duration > 0)
            .map(|duration| (item.position_seconds as f32 / duration as f32).min(1.0));
        let status = if item.is_played {
            Some(Status::Watched)
        } else if item.position_seconds > 0 {
            Some(Status::InProgress)
        } else {
            None
        };
        Self {
            key: format!(
                "{section}-{}",
                item.episode_id.unwrap_or(item.installment_id)
            ),
            title,
            caption,
            preview_title: Some(item.work.title().into()),
            episode_tag,
            extra_tag: item
                .duration_seconds
                .filter(|_| item.position_seconds > 0 && !item.is_played)
                .map(|duration| duration.saturating_sub(item.position_seconds).div_ceil(60))
                .filter(|minutes| *minutes > 0)
                .map(|minutes| format!("متبقٍ {minutes} د")),
            score: None,
            playable: item.can_play(),
            art: item
                .artwork
                .or(item.work.banner)
                .or(item.work.poster)
                .map(|art| art.id),
            kind: Kind::Episode,
            action: Action::Episode(target),
            status,
            progress,
            release_edge: ReleaseEdge::Unknown,
        }
    }

    pub fn episode_listing(item: &Viewing) -> Self {
        let mut card = Self::viewing("catalog-episode", item);
        card.extra_tag = item
            .release_date
            .as_ref()
            .map(|date| format!("\u{2066}{date}\u{2069}"));
        if item.episode_id.is_none() {
            card.episode_tag = Some("فيلم".into());
            card.title = item.installment_title.clone();
            card.caption = item.work.title().into();
            card.art = item
                .work
                .banner
                .or(item.artwork)
                .or(item.work.poster)
                .map(|art| art.id);
        }
        card
    }

    pub fn episode(episode: &Episode, target: Target, played: bool) -> Self {
        let number = crate::catalog::episode_label(&episode.number);
        let title = episode
            .title
            .as_deref()
            .filter(|title| !title.trim().is_empty())
            .unwrap_or(&number)
            .to_owned();
        let runtime = episode
            .runtime_minutes
            .map(|minutes| format!("{minutes} دقيقة"));
        Self {
            key: format!("episode-{}", episode.id),
            title,
            caption: episode.release_date.clone().unwrap_or_default(),
            preview_title: None,
            art: assigned_artwork(&episode.artwork, "still"),
            episode_tag: Some(number),
            extra_tag: runtime,
            score: None,
            playable: false,
            kind: Kind::Episode,
            action: Action::Episode(target),
            status: played.then_some(Status::Watched),
            progress: None,
            release_edge: ReleaseEdge::Unknown,
        }
    }

    pub fn entity(kind: EntityKind, entity: &Entity) -> Self {
        Self {
            key: format!("entity-{}", entity.id),
            title: entity.label.clone(),
            caption: format!("الأعمال: {}", entity.count),
            preview_title: None,
            art: entity.artwork_id,
            episode_tag: None,
            extra_tag: None,
            score: None,
            playable: false,
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: entity.id,
                name: entity.label.clone(),
                include_hidden: false,
            }),
            status: None,
            progress: None,
            release_edge: ReleaseEdge::Unknown,
        }
    }

    pub fn directory_entity(kind: EntityKind, entity: &Entity, include_hidden: bool) -> Self {
        let mut card = Self::entity(kind, entity);
        let roles = entity
            .roles
            .iter()
            .map(|role| role.label.as_str())
            .collect::<Vec<_>>()
            .join(" · ");
        card.caption = if roles.is_empty() {
            format!("{} عمل", entity.count)
        } else {
            format!("{roles}\n{} عمل", entity.count)
        };
        if let Action::Entity(filter) = &mut card.action {
            filter.include_hidden = include_hidden;
        }
        card
    }

    pub fn credit(kind: EntityKind, credit: &Contribution, caption: String) -> Self {
        let role = match kind {
            EntityKind::Person => "profile",
            EntityKind::Studio => "logo",
        };
        Self {
            key: format!("credit-{}", credit.id),
            title: credit.name.clone(),
            caption,
            preview_title: None,
            art: assigned_artwork(&credit.artwork, role),
            episode_tag: None,
            extra_tag: None,
            score: None,
            playable: false,
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: credit.id,
                name: credit.name.clone(),
                include_hidden: false,
            }),
            status: None,
            progress: None,
            release_edge: ReleaseEdge::Unknown,
        }
    }

    fn face(&self, watch: &Watch, width: f32, lifted: bool, display: Display, theme: &Kit) -> El {
        let height = (width / display.aspect_ratio.unwrap_or_else(|| self.kind.ratio())).round();
        let radius = theme.radius.lg.max(16.0);
        let face = |key: &str| {
            el().key(key)
                .size(width, height)
                .center()
                .radius(radius)
                .fill(theme.c.layer_02)
                .border(1.0, theme.c.border_muted)
                .a11y_hidden()
        };
        if !lifted
            && watch
                .card_preview
                .card
                .as_ref()
                .is_some_and(|card| card.key == self.key)
        {
            return face("art-space");
        }
        let episode = self.key.strip_prefix("catalog-episode-");
        let mut art = face("art")
            .matched(episode.map_or_else(|| self.key.clone(), |id| format!("recent-{id}")))
            .matched_motion(PREVIEW_FLIGHT)
            .shadow(5.0, 14.0, Color::BLACK.alpha(0.34));
        if let Action::Planet(planet) = &self.action {
            let tint = hex(&planet.primary_color).unwrap_or(theme.c.layer_03);
            let dark = hex(&planet.secondary_color)
                .unwrap_or(theme.c.layer_01)
                .mix(Color::BLACK, 0.72);
            art = art.fill(tint);
            if let Some(image) = artwork::cached(watch, self.art, 640) {
                art = art.child(
                    el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                        .radius(radius)
                        .pixels_fit(image.pixels(), SurfaceFit::Fill),
                );
            }
            let glyph = label(&planet.icon, theme)
                .font(TextStyle::new(if lifted { 48.0 } else { 26.0 }, 500.0))
                .color(Color::WHITE)
                .a11y_hidden();
            return art
                .child(
                    el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                        .radius(radius)
                        .linear_gradient(
                            std::f32::consts::PI,
                            [
                                (0.0, tint.alpha(0.32)),
                                (0.44, tint.mix(Color::BLACK, 0.5).alpha(0.35)),
                                (1.0, dark.alpha(0.94)),
                            ],
                        )
                        .border(1.0, tint.alpha(0.80)),
                )
                .child(if lifted {
                    glyph
                } else {
                    row()
                        .pin(Some(12.0), None, Some(12.0), Some(12.0))
                        .gap(9.0)
                        .center_y()
                        .child(glyph)
                        .child(
                            col()
                                .child(label(&self.title, theme).color(Color::WHITE))
                                .child(
                                    muted(format!("{} عمل", planet.count), theme)
                                        .color(Color::WHITE.alpha(0.86)),
                                ),
                        )
                });
        }
        let image_width = if matches!(self.kind, Kind::Episode) || width > 300.0 {
            640
        } else {
            320
        };
        let image = artwork::cached(watch, self.art, image_width);
        let image = if lifted
            && image_width > 320
            && !matches!(self.kind, Kind::Episode)
            && !image.as_ref().is_some_and(rune::Image::is_ready)
        {
            artwork::cached(watch, self.art, 320)
                .filter(rune::Image::is_ready)
                .or(image)
        } else {
            image
        };
        art = if let Some(image) = image
            && image.error().is_none()
        {
            let (fit, inset) = if matches!(self.kind, Kind::Studio) {
                art = art.fill(Color::WHITE);
                (SurfaceFit::Fit, 14.0)
            } else if display.fit_art {
                (SurfaceFit::Fit, 10.0)
            } else {
                (SurfaceFit::Fill, 0.0)
            };
            art.child(
                el().size(width - inset * 2.0, height - inset * 2.0)
                    .radius(radius)
                    .pixels_fit(image.pixels(), fit)
                    .a11y_hidden(),
            )
        } else if matches!(self.kind, Kind::Person)
            && let Some(initial) = self.title.chars().find(|ch| ch.is_alphanumeric())
        {
            art.child(
                label(initial.to_uppercase().to_string(), theme)
                    .font(TextStyle::new((width * 0.14).clamp(20.0, 36.0), 600.0))
                    .color(theme.c.text_muted),
            )
        } else {
            art.child(
                icon(self.kind.glyph(), (width * 0.23).clamp(19.0, 44.0)).color(theme.c.icon_muted),
            )
        };
        let badge = |text: &str| {
            label(text, theme)
                .font(theme.ty.small)
                .color(Color::WHITE)
                .px(7.0)
                .py(2.0)
                .radius(12.0)
                .fill(Color::BLACK.alpha(0.78))
                .border(1.0, Color::WHITE.alpha(0.22))
        };
        if self.episode_tag.is_some() || self.extra_tag.is_some() {
            art = art.child(
                row()
                    .pin(Some(8.0), Some(8.0), Some(8.0), None)
                    .justify_between()
                    .child(self.episode_tag.as_deref().map_or_else(el, badge))
                    .children(self.extra_tag.as_deref().map(badge)),
            );
        }
        if display.watched_badge && matches!(self.status, Some(Status::Watched)) {
            art = art.child(
                row().pin(Some(8.0), None, Some(8.0), Some(8.0)).child(
                    Badge::new(Status::Watched.label())
                        .variant(BadgeVariant::Success)
                        .build(theme),
                ),
            );
        }
        if display.status
            && let Some(progress) = self.progress.filter(|&value| value > 0.0)
        {
            art = art.child(
                el().pin(Some(8.0), None, Some(8.0), Some(5.0))
                    .h(3.0)
                    .radius(2.0)
                    .fill(Color::BLACK.alpha(0.62))
                    .child(el().w_frac(progress).h_full().radius(2.0).fill(
                        if display.watch_overlay && progress >= 1.0 {
                            Color::srgb(0x52c485)
                        } else {
                            theme.c.icon_accent
                        },
                    )),
            );
        }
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
                    el().size(32.0, 32.0)
                        .center()
                        .radius(16.0)
                        .fill(color)
                        .child(label(score.to_string(), theme).color(Color::BLACK)),
                ),
            );
        }
        if matches!(self.kind, Kind::Work) {
            let edge = self.release_edge.color(theme);
            art = art.child(
                el().key("work-release-edge")
                    .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                    .radius(radius)
                    .border(1.0, edge.alpha(0.62))
                    .group_border(edge)
                    .group_motion(PREVIEW_FADE, PREVIEW_FADE)
                    .a11y_hidden(),
            );
        }
        if matches!(self.kind, Kind::Episode) {
            let edge = match self.status.filter(|_| display.status) {
                Some(Status::Watched) => Color::srgb(0x52c485),
                Some(Status::InProgress) => theme.c.icon_accent,
                None => Color::WHITE.alpha(0.24),
            };
            art = art.child(
                el().key("episode-edge")
                    .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                    .radius(radius)
                    .border(1.0, edge)
                    .group_border(if lifted {
                        edge
                    } else {
                        Color::WHITE.alpha(0.52)
                    })
                    .group_motion(
                        Curve::Tween {
                            duration: 0.16,
                            easing: Easing::EASE_OUT,
                        },
                        Curve::Tween {
                            duration: 0.12,
                            easing: Easing::EASE_IN,
                        },
                    )
                    .a11y_hidden(),
            );
        }
        art
    }

    fn details(&self, display: Display, theme: &Kit) -> El {
        let mut details = col().w_full().min_w(0.0).gap(3.0).a11y_hidden();
        if display.title {
            details = details.child(
                label(&self.title, theme)
                    .font(theme.ty.body_medium)
                    .max_lines(2),
            );
        }
        if display.metadata && !self.caption.is_empty() {
            details = details.child(
                muted(&self.caption, theme)
                    .font(theme.ty.small)
                    .max_lines(2),
            );
        }
        if display.status
            && !display.watch_overlay
            && !matches!(self.kind, Kind::Episode)
            && let Some(status) = self.status
        {
            let variant = match status {
                Status::Watched => BadgeVariant::Success,
                Status::InProgress => BadgeVariant::Subtle,
            };
            details = details
                .child(row().child(Badge::new(status.label()).variant(variant).build(theme)));
        }
        details
    }

    fn interactive(self, content: El, watch: &Watch, display: Display, theme: &Kit) -> El {
        let card = content
            .key(&self.key)
            .role("button")
            .label(&self.title)
            .description(
                [
                    &self.caption[..],
                    self.episode_tag.as_deref().unwrap_or_default(),
                    self.extra_tag.as_deref().unwrap_or_default(),
                    self.status.map_or("", Status::label),
                    "معاينة: اضغط مطوّلًا أو استخدم قائمة السياق",
                ]
                .into_iter()
                .filter(|part| !part.is_empty())
                .collect::<Vec<_>>()
                .join(" · "),
            )
            .focusable(true)
            .disabled(watch.busy)
            .radius(theme.radius.md)
            .press_scale(0.975);
        let action = self.action.clone();
        let key = self.key.clone();
        let preview = Rc::new(self);
        let hold = Rc::clone(&preview);
        let menu = Rc::clone(&preview);
        card.on_press(move |watch: &mut Watch| {
            watch.selected_catalog_card = Some(key.clone());
            action.activate(watch);
        })
        .on_long_press(move |watch: &mut Watch, _, tx| watch.show_card(&hold, display, tx))
        .on_secondary_press(move |watch: &mut Watch, _, tx| watch.show_card(&menu, display, tx))
        .on_key(move |watch: &mut Watch, key, tx| {
            if key.key == Key::ContextMenu || (key.key == Key::Function(10) && key.mods.shift) {
                watch.show_card(&preview, display, tx);
                return true;
            }
            false
        })
    }

    pub fn browse_row(self, watch: &Watch, display: Display, theme: &Kit) -> El {
        let content = row()
            .w_full()
            .gap(12.0)
            .padding(6.0)
            .center_y()
            .fill(theme.c.layer_01)
            .hover_fill(theme.c.layer_02)
            .child(self.face(
                watch,
                43.0,
                false,
                Display {
                    score: false,
                    ..display
                },
                theme,
            ))
            .child(self.details(display, theme).grow(1.0).w(0.0))
            .children(
                self.score
                    .filter(|_| display.score)
                    .map(|score| muted(score.to_string(), theme)),
            );
        self.interactive(content, watch, display, theme)
    }

    pub fn tile(self, watch: &Watch, width: f32, display: Display, theme: &Kit) -> El {
        static TILT_SEED: LazyLock<RandomState> = LazyLock::new(RandomState::new);
        let key = self.key.clone();
        let tile_key = format!("tile-{key}");
        let angle = watch
            .hovered_card_art
            .as_ref()
            .filter(|(active, _)| active == &key)
            .map_or_else(|| Live::new(0.0), |(_, angle)| angle.clone());
        let motion = Spring::new(0.15, 0.0);
        let art = self
            .face(watch, width, false, display, theme)
            .focus_ring_for(&key, 2.0, 1.0, theme.c.border_focus)
            .group_scale(1.04)
            .group_motion(motion, motion)
            .live_rotation(angle.smooth(motion));
        let play = match &self.action {
            Action::Episode(target)
                if display.play && self.playable && watch.card_preview.card.is_none() =>
            {
                Some(*target)
            }
            _ => None,
        };
        let content = col().w(width).gap(8.0).child(art).children(
            (!matches!(self.kind, Kind::Planet)
                && (display.title
                    || display.metadata
                    || (display.status && !display.watch_overlay && self.status.is_some())))
            .then(|| self.details(display, theme).px(3.0).pb(5.0)),
        );
        let mut tile = col()
            .w(width)
            .key(&tile_key)
            .hover_group()
            .group_focus_within(tile_key.as_str())
            .child(self.interactive(content, watch, display, theme))
            .on_hover_change(move |watch: &mut Watch, hover, tx| {
                if hover && watch.card_preview.card.is_none() {
                    let radians: f32 = if TILT_SEED.hash_one(&key) & 1 == 0 {
                        1.7
                    } else {
                        -1.7
                    };
                    angle.set(radians.to_radians());
                    if let Some((active, previous)) =
                        watch.hovered_card_art.replace((key.clone(), angle.clone()))
                        && active != key
                    {
                        previous.set(0.0);
                    }
                } else if watch
                    .hovered_card_art
                    .as_ref()
                    .is_some_and(|(active, _)| active == &key)
                    && let Some((_, previous)) = watch.hovered_card_art.take()
                {
                    previous.set(0.0);
                }
                tx.live_only();
            });
        if let Some(target) = play {
            let top = (width / Kind::Episode.ratio() - 40.0) / 2.0;
            tile = tile.child(
                row()
                    .pin(Some(0.0), Some(top), Some(0.0), None)
                    .justify_center()
                    .child(
                        el().key("play-card")
                            .size(40.0, 40.0)
                            .center()
                            .radius(20.0)
                            .fill(Color::BLACK.alpha(0.72))
                            .hover_fill(Color::BLACK.alpha(0.92))
                            .border(1.0, Color::WHITE.alpha(0.52))
                            .role("button")
                            .label("تشغيل")
                            .focusable(true)
                            .focus_ring(2.0, 1.0, theme.c.border_focus)
                            .on_press(move |watch: &mut Watch| watch.select_playback_source(target))
                            .disabled(watch.busy)
                            .group_opacity(0.0, 1.0)
                            .group_motion(
                                Curve::Tween {
                                    duration: 0.16,
                                    easing: Easing::EASE_OUT,
                                },
                                Curve::Tween {
                                    duration: 0.12,
                                    easing: Easing::EASE_IN,
                                },
                            )
                            .child(
                                icon(&icons::OUTLINE_VIDEO, 20.0)
                                    .color(Color::WHITE)
                                    .a11y_hidden(),
                            ),
                    ),
            );
        }
        tile
    }
}

pub fn grid(
    cards: impl IntoIterator<Item = Card>,
    kind: Kind,
    watch: &Watch,
    width: f32,
    theme: &Kit,
) -> El {
    let columns = ((width + GAP) / (kind.min_width() + GAP)).floor().max(1.0) as usize;
    grid_with(cards, columns, width, Display::default(), watch, theme)
}

pub fn grid_with(
    cards: impl IntoIterator<Item = Card>,
    columns: usize,
    width: f32,
    display: Display,
    watch: &Watch,
    theme: &Kit,
) -> El {
    let width = column_width(width, columns);
    let mut cards = cards.into_iter().peekable();
    let mut grid = col().w_full().gap(GAP);
    while cards.peek().is_some() {
        grid = grid.child(grid_row(
            cards.by_ref().take(columns),
            width,
            display,
            watch,
            theme,
        ));
    }
    grid
}

pub fn column_width(width: f32, columns: usize) -> f32 {
    ((width - GAP * (columns - 1) as f32) / columns as f32)
        .floor()
        .max(1.0)
}

pub fn grid_row(
    cards: impl IntoIterator<Item = Card>,
    width: f32,
    display: Display,
    watch: &Watch,
    theme: &Kit,
) -> El {
    row().w_full().gap(GAP).items_start().children(
        cards
            .into_iter()
            .map(|card| card.tile(watch, width, display, theme)),
    )
}

pub fn strip(key: &str, gutter: f32, tiles: Vec<El>) -> El {
    col()
        .key(key)
        .w_full()
        .min_w(0.0)
        .scroll_x()
        .scroll_mouse_drag(true)
        .child(
            row()
                .py(10.0)
                .px(gutter)
                .gap(SHELF_GAP)
                .items_start()
                .children(tiles),
        )
}

pub fn planet_emblem(watch: &Watch, planet: &Planet, size: f32, theme: &Kit) -> El {
    Card::planet(planet).face(
        watch,
        size,
        true,
        Display {
            aspect_ratio: Some(1.0),
            ..Default::default()
        },
        theme,
    )
}

#[derive(Default)]
pub struct Preview {
    sheet: SheetState,
    card: Option<Rc<Card>>,
    display: Display,
}

impl Preview {
    pub fn close(&mut self) {
        drop(self.sheet.close());
        self.card = None;
    }
}

impl Watch {
    fn show_card(&mut self, card: &Rc<Card>, display: Display, tx: &mut rune::Tx) {
        if !self.busy {
            let detent = match card.kind {
                Kind::Person | Kind::Studio => SheetDetent::Medium,
                _ => SheetDetent::Large,
            };
            self.card_preview.card = Some(Rc::clone(card));
            self.card_preview.display = display;
            drop(self.card_preview.sheet.open_at(detent));
            tx.unclipped_flights();
            tx.animated();
        }
    }
}

pub fn preview(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    let Some(card) = &watch.card_preview.card else {
        return;
    };
    let (width, height) = cx.window_size();
    if width >= crate::navigation::COMPACT_BREAKPOINT {
        desktop_preview(watch, card, width, height, overlays);
        return;
    }
    let art_fraction = if matches!(card.kind, Kind::Person | Kind::Studio) {
        0.27
    } else {
        0.42
    };
    let display = watch.card_preview.display;
    let ratio = display.aspect_ratio.unwrap_or_else(|| card.kind.ratio());
    let art_width = (height * art_fraction * ratio)
        .clamp(90.0, 320.0)
        .min(width - 64.0);
    let body = col()
        .w_full()
        .gap(12.0)
        .child(
            row().w_full().justify_center().child(
                card.face(watch, art_width, true, display, theme)
                    .key("preview-art"),
            ),
        )
        .children(
            (!card.preview_caption().is_empty()).then(|| muted(card.preview_caption(), theme)),
        )
        .child(preview_actions(watch, card, theme));
    Sheet::new("card-preview", &watch.card_preview.sheet)
        .bind(|watch: &mut Watch| &mut watch.card_preview.sheet)
        .desktop_breakpoint(crate::navigation::COMPACT_BREAKPOINT)
        .motion(Spring::new(0.18, 0.0))
        .title(card.preview_title())
        .close_label("إغلاق المعاينة")
        .grabber_label("حجم المعاينة")
        .focus_return(&card.key)
        .on_close_tx(|watch: &mut Watch, tx| {
            watch.card_preview.close();
            tx.unclipped_flights();
        })
        .child(body.key("card-preview-details"))
        .build(theme, cx, overlays);
}

impl Card {
    fn preview_title(&self) -> &str {
        self.preview_title.as_deref().unwrap_or(&self.title)
    }

    fn preview_caption(&self) -> &str {
        if self.preview_title.is_some() {
            &self.title
        } else {
            &self.caption
        }
    }
}

fn preview_actions(watch: &Watch, card: &Card, theme: &Kit) -> El {
    let action_row = |key, title, glyph, press: Box<dyn Fn(&mut Watch)>| {
        Button::new(title)
            .variant(ButtonVariant::Ghost)
            .control_size(ControlSize::ExtraLarge)
            .trailing(icon(glyph, 17.0).color(theme.c.icon_base).a11y_hidden())
            .disabled(watch.busy)
            .on_press(press)
            .build(theme)
            .w_full()
            .justify_between()
            .px(14.0)
            .radius(8.0)
            .role("menuitem")
            .focus_highlight(theme.c.layer_03)
            .focus_ring(0.0, 0.0, Color::TRANSPARENT)
            .key(key)
    };
    let mut actions = col()
        .key("preview-actions")
        .role("menu")
        .label("إجراءات المعاينة")
        .focus_group()
        .w_full()
        .padding(4.0)
        .gap(2.0)
        .fill(theme.c.layer_01)
        .border(1.0, theme.c.border_muted)
        .radius(16.0);
    let has_play = matches!(card.action, Action::Episode(_)) && card.playable;
    if let Action::Episode(target) = card.action
        && card.playable
    {
        let title = match card.status {
            Some(Status::InProgress) => "تابع المشاهدة",
            Some(Status::Watched) => "أعد المشاهدة",
            None => "شغّل الحلقة",
        };
        actions = actions.child(
            action_row(
                "preview-play",
                title,
                &icons::OUTLINE_VIDEO,
                Box::new(move |watch| watch.select_playback_source(target)),
            )
            .autofocus(),
        );
    }
    let action = card.action.clone();
    let open = action_row(
        "preview-open",
        action.label(),
        &icons::INFO,
        Box::new(move |watch| action.activate(watch)),
    );
    actions = actions.child(if has_play { open } else { open.autofocus() });
    if let Action::Episode(target) = card.action {
        if !matches!(&watch.page, Some(Page::Work(detail, _)) if detail.work.id == target.work) {
            actions = actions.child(action_row(
                "preview-work",
                "افتح العمل",
                &icons::FOLDER,
                Box::new(move |watch| Action::Work(target.work, None).activate(watch)),
            ));
        }
        if card.playable {
            let mark = !matches!(card.status, Some(Status::Watched));
            actions = actions.child(action_row(
                "preview-watched",
                if mark {
                    "وضع علامة تمت المشاهدة"
                } else {
                    "إلغاء علامة المشاهدة"
                },
                &icons::CHECK,
                Box::new(move |watch| {
                    watch.card_preview.close();
                    watch.change(Change::Watched(target, mark));
                }),
            ));
        }
    }
    actions
}

fn desktop_preview(watch: &Watch, card: &Card, width: f32, height: f32, overlays: &mut Vec<El>) {
    let fraction = if matches!(card.kind, Kind::Episode | Kind::Planet) {
        0.42
    } else {
        0.43
    };
    let display = watch.card_preview.display;
    let ratio = display.aspect_ratio.unwrap_or_else(|| card.kind.ratio());
    let art_width = (height * fraction * ratio)
        .clamp(110.0, 460.0)
        .min(width - 64.0);
    let action_width = (art_width * 0.87).clamp(265.0, 370.0);
    let overlay_theme = nahhas_ui::kit(true);
    let panel = col()
        .w(art_width.max(action_width) + 32.0)
        .max_h((height - 24.0).max(1.0))
        .scroll(ScrollSpec::default())
        .items_center()
        .padding(16.0)
        .gap(10.0)
        .child(
            card.face(watch, art_width, true, display, overlay_theme)
                .key("preview-art"),
        )
        .child(
            col()
                .key("card-preview-menu")
                .w_full()
                .items_center()
                .gap(10.0)
                .child(
                    col()
                        .key("card-preview-details")
                        .w_full()
                        .items_center()
                        .gap(3.0)
                        .child(
                            label(card.preview_title(), overlay_theme)
                                .font(TextStyle::new(20.0, 600.0).lh(26.0))
                                .color(Color::WHITE)
                                .align(Align::Center)
                                .max_lines(2),
                        )
                        .children((!card.preview_caption().is_empty()).then(|| {
                            muted(card.preview_caption(), overlay_theme)
                                .color(Color::WHITE.alpha(0.84))
                                .align(Align::Center)
                                .max_lines(2)
                        })),
                )
                .child(preview_actions(watch, card, overlay_theme).w(action_width))
                .transition(Transition::opacity().combined(Transition::offset(0.0, 5.0)))
                .transition_motion(PREVIEW_FADE, PREVIEW_FADE),
        );
    Dialog::new("card-preview")
        .open(true)
        .label(card.preview_title())
        .focus_return(&card.key)
        .on_close_tx(|watch: &mut Watch, tx| {
            watch.card_preview.close();
            tx.unclipped_flights();
            tx.animated();
        })
        .scrim(
            el().fill(Color::BLACK.alpha(0.78))
                .transition(Transition::opacity())
                .transition_motion(PREVIEW_FADE, PREVIEW_FADE),
        )
        .content(panel)
        .build(overlays);
}
