//! One viewing card for the feed, Home, movies and work details.

use std::rc::Rc;

use nahhas_ui::{icons, label, muted};
use rune::{Color, El, Icon, SurfaceFit, col, el, icon, row};
use rune_kit::{IconButton, IconButtonVariant, Kit};

use crate::{
    Watch, artwork,
    calendar::relative_release_date,
    catalog::{Artwork, Episode, Unit, Viewing, WorkSummary, assigned_artwork, episode_label},
    sources::Target,
};

use super::{Action, CARD_ENTER, CARD_EXIT, Card, Display, Kind, PLAY, Status};

pub const LANDSCAPE: f32 = 16.0 / 9.0;
pub const PORTRAIT: f32 = 2.0 / 3.0;
const INSET: f32 = 5.0;
const GAP: f32 = 6.0;
const AVATAR: f32 = 44.0;
const ACTION_SIZE: f32 = 32.0;
static DOTS: Icon = Icon {
    name: "watch-card-actions",
    view: 16.0,
    body: r#"<circle cx="8" cy="4" r="1.2" fill="currentColor"/><circle cx="8" cy="8" r="1.2" fill="currentColor"/><circle cx="8" cy="12" r="1.2" fill="currentColor"/>"#,
};

#[derive(Clone, Copy)]
pub struct Options {
    pub title: bool,
    pub metadata: bool,
    pub work_logo: bool,
    pub duration: bool,
    pub watched: bool,
    pub progress: bool,
    pub menu: bool,
    pub quick_play: bool,
}

impl Options {
    pub const FEED: Self = Self {
        title: true,
        metadata: true,
        work_logo: true,
        duration: true,
        watched: true,
        progress: true,
        menu: true,
        quick_play: false,
    };
    pub const WITH_QUICK_PLAY: Self = Self {
        quick_play: true,
        ..Self::FEED
    };
    pub const MOVIES: Self = Self {
        work_logo: false,
        duration: true,
        ..Self::FEED
    };
    pub const MOVIE_WITH_QUICK_PLAY: Self = Self {
        quick_play: true,
        ..Self::MOVIES
    };
    pub const WORK: Self = Self {
        work_logo: false,
        ..Self::FEED
    };
}

pub struct EpisodeCard<'a> {
    card: Card,
    work: Option<&'a WorkSummary>,
    summary: Option<&'a str>,
    movie: bool,
}

impl<'a> EpisodeCard<'a> {
    pub fn viewing(section: &str, item: &'a Viewing) -> Self {
        let movie = item.episode_id.is_none();
        let work_title = item.work.title().trim();
        let number = item.episode_number.as_deref().map(episode_label);
        let title = if movie {
            match item.installment_title.trim() {
                "" | "فيلم" | "الفيلم" => work_title,
                title => title,
            }
        } else {
            item.episode_title
                .as_deref()
                .filter(|title| !title.trim().is_empty())
                .or(number.as_deref())
                .unwrap_or(&item.installment_title)
        };
        let caption = if movie {
            if title.eq_ignore_ascii_case(work_title) {
                String::new()
            } else {
                work_title.into()
            }
        } else if item.installment_title.trim().is_empty()
            || item.installment_title.trim() == work_title
        {
            work_title.into()
        } else {
            format!("{work_title} — {}", item.installment_title)
        };
        let art = if movie {
            item.artwork.or(item.work.poster).or(item.work.banner)
        } else {
            item.artwork.or(item.work.banner).or(item.work.poster)
        };
        let duration = item.runtime_seconds();
        let released = item.is_released != Some(false);
        let mut card = Self::base(
            format!("{section}-{}", item.id()),
            title.into(),
            item.target(),
            duration,
        );
        card.caption = caption;
        card.preview_title = (!movie && !work_title.is_empty()).then(|| work_title.into());
        card.art = art.map(|art| art.id);
        card.episode_tag = number;
        card.extra_tag = item.release_date.as_deref().and_then(relative_release_date);
        card.playable = item.can_play();
        card.markable = released;
        card.status = playback_status(item.is_played, item.position_seconds);
        card.progress = progress(item.is_played, item.position_seconds, duration);
        Self {
            card,
            work: Some(&item.work),
            summary: None,
            movie,
        }
    }

    pub fn work(episode: &'a Episode, target: Target, unit: Option<&Unit>) -> Self {
        let number = episode_label(&episode.number);
        let title = episode
            .title
            .as_deref()
            .filter(|text| !text.trim().is_empty())
            .unwrap_or(&number);
        let duration = episode
            .runtime_minutes
            .filter(|&minutes| minutes > 0)
            .map(|minutes| minutes.saturating_mul(60));
        let mut card = Self::base(
            format!("episode-{}", episode.id),
            title.into(),
            target,
            duration,
        );
        card.episode_tag = Some(number);
        card.extra_tag = episode
            .release_date
            .as_deref()
            .and_then(relative_release_date);
        card.art = assigned_artwork(&episode.artwork, "still");
        card.markable = unit.is_some_and(|unit| unit.is_released);
        if let Some(unit) = unit {
            card.status = playback_status(unit.is_played, unit.position_seconds);
            card.progress = progress(unit.is_played, unit.position_seconds, duration);
        }
        Self {
            card,
            work: None,
            summary: Some(episode.summary.trim()).filter(|summary| !summary.is_empty()),
            movie: false,
        }
    }

    pub fn sample(mut self, key: &str) -> Self {
        self.card = self.card.sample(key);
        self
    }

    fn base(key: String, title: String, target: Target, duration_seconds: Option<u32>) -> Card {
        Card {
            key,
            title,
            duration_seconds,
            caption: String::new(),
            preview_title: None,
            art: None,
            episode_tag: None,
            extra_tag: None,
            score: None,
            playable: false,
            markable: false,
            preview_only: false,
            kind: Kind::Episode,
            action: Action::Episode(target),
            status: None,
            progress: None,
        }
    }

    pub fn tile(self, watch: &Watch, width: f32, options: Options, theme: &Kit) -> El {
        let Self {
            mut card,
            work,
            summary,
            movie,
        } = self;
        if !options.progress {
            card.progress = None;
        }
        let display = Display {
            title: options.title,
            metadata: options.metadata,
            status: options.watched || options.progress,
            duration: options.duration,
            watched_badge: options.watched,
            aspect_ratio: movie.then_some(PORTRAIT),
            ..Display::default()
        };
        let avatar = work.filter(|_| options.work_logo && !movie);
        let key = format!("tile-{}", card.key);
        let art_width = (width - 2.0 * INSET).max(1.0);
        let art_height = card.art_height(art_width, display);
        let art = card
            .face(watch, art_width, false, display, theme)
            .focus_ring_for(&card.key, 2.0, 2.0, theme.c.border_focus)
            .group_scale(1.012)
            .group_motion(CARD_ENTER, CARD_EXIT);
        let number = card
            .episode_tag
            .as_deref()
            .filter(|number| !options.title || *number != card.title);
        let metadata = number
            .into_iter()
            .chain(card.extra_tag.as_deref())
            .collect::<Vec<_>>()
            .join(" · ");
        let details = col()
            .w_full()
            .min_w(0.0)
            .gap(2.0)
            .pl(if avatar.is_some() { AVATAR + 7.0 } else { 2.0 })
            .pr(if options.menu { ACTION_SIZE + 4.0 } else { 2.0 })
            .min_h(if avatar.is_some() {
                AVATAR
            } else if options.menu {
                ACTION_SIZE
            } else {
                0.0
            })
            .children(options.title.then(|| {
                label(&card.title, theme)
                    .font(theme.ty.body_medium)
                    .max_lines(2)
            }))
            .children((options.metadata && !card.caption.is_empty()).then(|| {
                muted(&card.caption, theme)
                    .font(theme.ty.text_xsmall)
                    .max_lines(1)
            }))
            .children((options.metadata && !metadata.is_empty()).then(|| {
                muted(metadata, theme)
                    .font(theme.ty.text_xsmall)
                    .max_lines(1)
            }))
            .children(summary.filter(|_| options.metadata).map(|summary| {
                muted(summary, theme)
                    .font(theme.ty.text_small)
                    .max_lines(2)
                    .pt(2.0)
            }))
            .a11y_hidden();
        let content = col().w(width).padding(INSET).gap(GAP).child(art).children(
            (options.title || options.metadata || options.menu || avatar.is_some())
                .then_some(details),
        );
        let card = Rc::new(card);
        let content = card
            .interactive(
                content,
                watch,
                display,
                theme,
                summary.filter(|_| options.metadata),
            )
            .radius(16.0)
            .fill(Color::TRANSPARENT)
            .group_fill(theme.c.icon_accent.alpha(0.12))
            .group_focus_within(key.as_str())
            .group_motion(CARD_ENTER, CARD_EXIT);
        let top = INSET + art_height + GAP;
        let mut tile = col().w(width).key(&key).hover_group().child(content);
        if let Some(work) = avatar {
            tile = tile.child(
                work_avatar(work, watch, theme, card.preview_only)
                    .key(format!("work-logo-{}", card.key))
                    .pin(Some(INSET), Some(top), None, None),
            );
        }
        if options.menu {
            let preview = Rc::clone(&card);
            let action_key = format!("actions-{}", card.key);
            let focus_key = action_key.clone();
            tile = tile.child(
                IconButton::new(&DOTS)
                    .variant(IconButtonVariant::Ghost)
                    .size_px(ACTION_SIZE, ACTION_SIZE)
                    .label("فتح المعاينة والإجراءات")
                    .disabled(watch.busy)
                    .on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
                        watch.show_card(&preview, display, tx);
                        watch.card_preview.return_focus = Some(focus_key.clone());
                    })
                    .build(theme)
                    .key(action_key)
                    .pin(None, Some(top - 2.0), Some(INSET), None),
            );
        }
        if options.quick_play
            && card.playable
            && watch.card_preview.card.is_none()
            && let Action::Episode(target) = card.action
        {
            let preview = Rc::clone(&card);
            let play = el()
                .key("play-card")
                .size(40.0, 40.0)
                .center()
                .radius(20.0)
                .fill(Color::BLACK.alpha(0.72))
                .hover_fill(Color::BLACK.alpha(0.92))
                .role("button")
                .label("تشغيل")
                .focusable(true)
                .focus_ring(2.0, 1.0, theme.c.border_focus)
                .on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
                    if preview.preview_only {
                        watch.show_card(&preview, display, tx);
                    } else {
                        watch.select_playback_source(target);
                    }
                })
                .disabled(watch.busy)
                .child(icon(&PLAY, 19.0).color(Color::WHITE).a11y_hidden());
            let play = if watch.compact_layout {
                play
            } else {
                play.group_opacity(0.0, 1.0)
                    .group_motion(CARD_ENTER, CARD_EXIT)
            };
            tile = tile.child(
                row()
                    .pin(
                        Some(0.0),
                        Some(INSET + (art_height - 40.0) / 2.0),
                        Some(0.0),
                        None,
                    )
                    .justify_center()
                    .child(play),
            );
        }
        tile
    }
}

pub fn estimated_height(width: f32, ratio: f32) -> f32 {
    ((width - 2.0 * INSET).max(1.0) / ratio).round() + 2.0 * INSET + GAP + 60.0
}

pub(super) fn artwork_match(key: &str, target: Target) -> String {
    let (shelf, id) = match target.episode_id {
        Some(id) => ("recent-", id),
        None => ("release-", target.installment_id),
    };
    if key.starts_with("catalog-episode-") || key.starts_with(shelf) {
        format!("watch-viewing-{shelf}{id}")
    } else {
        key.into()
    }
}

fn playback_status(played: bool, position: u32) -> Option<Status> {
    if played {
        Some(Status::Watched)
    } else {
        (position > 0).then_some(Status::InProgress)
    }
}

fn progress(played: bool, position: u32, duration: Option<u32>) -> Option<f32> {
    duration
        .filter(|_| !played && position > 0)
        .map(|duration| (position as f32 / duration as f32).min(1.0))
}

fn suitable_logo(art: &Artwork) -> bool {
    art.width != Some(0) && art.height != Some(0)
}

fn work_avatar(work: &WorkSummary, watch: &Watch, theme: &Kit, preview_only: bool) -> El {
    let radius = AVATAR / 2.0;
    let image = |art: Artwork, fit, size| {
        let image = artwork::cached(watch, Some(art.id), 320)?;
        (image.error().is_none()).then(|| {
            el().size(size, size)
                .radius(radius)
                .pixels_fit(image.pixels(), fit)
        })
    };
    let art = work
        .logo
        .filter(suitable_logo)
        .and_then(|art| image(art, SurfaceFit::Fit, AVATAR - 4.0))
        .or_else(|| {
            work.poster
                .and_then(|art| image(art, SurfaceFit::Fill, AVATAR))
        })
        .unwrap_or_else(|| icon(&icons::OUTLINE_VIDEO, 19.0).color(theme.c.icon_muted));
    let action = Action::Work(work.id, None);
    el().size(AVATAR, AVATAR)
        .center()
        .radius(radius)
        .fill(theme.c.layer_02)
        .hover_fill(theme.c.layer_03)
        .role("button")
        .label(format!("افتح العمل: {}", work.title()))
        .focusable(true)
        .focus_ring(2.0, 2.0, theme.c.border_focus)
        .disabled(watch.busy || preview_only)
        .on_press(move |watch: &mut Watch| action.activate(watch))
        .child(art.a11y_hidden())
}

#[cfg(test)]
mod tests {
    use uuid::Uuid;

    use super::{Target, artwork_match};

    #[test]
    fn home_and_directory_share_episode_and_movie_transitions() {
        let movie = Target {
            work: Uuid::from_u128(1),
            installment_id: Uuid::from_u128(2),
            episode_id: None,
        };
        let episode = Target {
            episode_id: Some(Uuid::from_u128(3)),
            ..movie
        };
        for (home, target) in [("release-2", movie), ("recent-3", episode)] {
            assert_eq!(
                artwork_match(home, target),
                artwork_match("catalog-episode-1", target)
            );
        }
        assert_ne!(
            artwork_match("catalog-episode-2", movie),
            artwork_match("catalog-episode-3", episode)
        );
    }
}
