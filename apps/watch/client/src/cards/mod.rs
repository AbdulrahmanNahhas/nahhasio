//! Shared artwork cards, layout and preview interaction.

mod entity;
pub mod episode;
mod person;
mod planet;
mod studio;
mod work;
pub use planet::planet_emblem;

use std::rc::Rc;

use nahhas_ui::{icons, label, muted};
use rune::{
    Align, Color, Curve, Cx, Easing, El, Icon, Key, ScrollSpec, Spring, SurfaceFit, TextStyle,
    Transition, col, el, icon, row,
};
use rune_kit::{
    Badge, BadgeVariant, Button, ButtonVariant, ControlSize, Kit, Sheet, SheetDetent, SheetState,
    headless::Dialog,
};
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::{Browse, BrowsePreset, Change, Destination, EntityFilter, EntityKind, Page},
    home_data::Planet,
    sources::Target,
};

pub const GAP: f32 = 12.0;
pub const SHELF_GAP: f32 = 18.0;
pub(crate) const PREVIEW_FLIGHT: Curve = Curve::Tween {
    duration: 0.17,
    easing: Easing::EASE_OUT,
};
pub(crate) const PREVIEW_FADE: Curve = Curve::Tween {
    duration: 0.11,
    easing: Easing::EASE_OUT,
};
const CARD_ENTER: Curve = Curve::Tween {
    duration: 0.18,
    easing: Easing::EASE_OUT,
};
const CARD_EXIT: Curve = Curve::Tween {
    duration: 0.22,
    easing: Easing::EASE_OUT,
};
pub(crate) static PLAY: Icon = Icon {
    name: "watch-play",
    view: 16.0,
    body: r#"<path d="M5 3.5v9l7.5-4.5z" fill="currentColor"/>"#,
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
            Self::Person => person::RATIO,
            Self::Studio => studio::RATIO,
            Self::Episode | Self::Planet => 16.0 / 9.0,
        }
    }

    fn glyph(self) -> &'static Icon {
        match self {
            Self::Work => &icons::OUTLINE_VIDEO,
            Self::Person => person::GLYPH,
            Self::Studio => studio::GLYPH,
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

    fn color(self, theme: &Kit) -> Color {
        match self {
            Self::Watched => Color::srgb(0x52c485),
            Self::InProgress => theme.c.icon_accent,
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
    duration_seconds: Option<u32>,
    score: Option<u8>,
    playable: bool,
    markable: bool,
    preview_only: bool,
    kind: Kind,
    action: Action,
    status: Option<Status>,
    progress: Option<f32>,
}

#[derive(Clone, Copy)]
pub struct Display {
    pub title: bool,
    pub metadata: bool,
    pub status: bool,
    pub score: bool,
    pub watched_badge: bool,
    pub aspect_ratio: Option<f32>,
    pub fit_art: bool,
    pub watch_overlay: bool,
    pub(super) duration: bool,
}

impl Default for Display {
    fn default() -> Self {
        Self {
            title: true,
            metadata: true,
            status: true,
            score: true,
            watched_badge: false,
            aspect_ratio: None,
            fit_art: false,
            watch_overlay: false,
            duration: false,
        }
    }
}

impl Card {
    fn face(&self, watch: &Watch, width: f32, lifted: bool, display: Display, theme: &Kit) -> El {
        let height = self.art_height(width, display);
        let episode = matches!(self.kind, Kind::Episode);
        let radius = if episode { 12.0 } else { theme.radius.lg };
        let face = |key: &str| {
            el().key(key)
                .size(width, height)
                .center()
                .radius(radius)
                .fill(theme.c.layer_02)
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
        let matched_key = match self.action {
            Action::Episode(target) => episode::artwork_match(&self.key, target),
            _ => self.key.clone(),
        };
        let mut art = face("art")
            .matched(matched_key)
            .matched_motion(PREVIEW_FLIGHT);
        if let Action::Planet(planet) = &self.action {
            return planet::face(art, planet, watch, width, radius, lifted, theme);
        }
        let small_art_limit = if episode { 248.0 } else { 300.0 };
        let image_width = if width > small_art_limit { 640 } else { 320 };
        let image = artwork::cached(watch, self.art, image_width);
        let image =
            if lifted && image_width > 320 && !image.as_ref().is_some_and(rune::Image::is_ready) {
                artwork::cached(watch, self.art, 320)
                    .filter(rune::Image::is_ready)
                    .or(image)
            } else {
                image
            };
        art = if let Some(image) = image
            && image.error().is_none()
        {
            if matches!(self.kind, Kind::Studio) {
                studio::artwork(art, &image, width, height, radius)
            } else {
                let (fit, inset) = if display.fit_art {
                    (SurfaceFit::Fit, 20.0)
                } else {
                    (SurfaceFit::Fill, 0.0)
                };
                art.child(
                    el().size((width - inset).max(1.0), (height - inset).max(1.0))
                        .radius(radius)
                        .pixels_fit(image.pixels(), fit)
                        .a11y_hidden(),
                )
            }
        } else if let Some(initial) = person::fallback(self, width, theme) {
            art.child(initial)
        } else {
            art.child(
                icon(self.kind.glyph(), (width * 0.23).clamp(19.0, 44.0)).color(theme.c.icon_muted),
            )
        };
        self.finish_art(art, lifted, display, theme)
    }

    fn finish_art(&self, mut art: El, lifted: bool, display: Display, theme: &Kit) -> El {
        let episode = matches!(self.kind, Kind::Episode);
        let badge = |text: &str| {
            label(text, theme)
                .font(theme.ty.small)
                .color(Color::WHITE)
                .px(7.0)
                .py(2.0)
                .radius(6.0)
                .fill(Color::BLACK.alpha(0.82))
        };
        if episode && display.duration {
            if let Some(seconds) = self.duration_seconds.filter(|&seconds| seconds > 0) {
                art = art.child(
                    row()
                        .dir(rune::Direction::Ltr)
                        .pin(Some(8.0), None, None, Some(9.0))
                        .child(badge(&timecode(seconds)).key("episode-duration")),
                );
            }
        } else if !episode && let Some(tag) = self.extra_tag.as_deref() {
            art = art.child(
                row()
                    .pin(Some(8.0), Some(8.0), Some(8.0), None)
                    .justify_end()
                    .child(badge(tag)),
            );
        }
        if display.status && display.watched_badge && matches!(self.status, Some(Status::Watched)) {
            art = art.child(watched_indicator(theme));
        }
        if display.status
            && let Some(progress) = self.progress.filter(|&value| value > 0.0)
        {
            art = art.child(
                el().key("card-progress")
                    .pin(Some(6.0), None, Some(6.0), Some(4.0))
                    .h(4.0)
                    .radius(2.0)
                    .fill(Color::BLACK.alpha(0.62))
                    .child(
                        el().w_frac(progress).h_full().radius(2.0).fill(
                            self.status
                                .map_or(theme.c.icon_accent, |status| status.color(theme)),
                        ),
                    ),
            );
        }
        if matches!(self.kind, Kind::Work) {
            art = self.work_overlays(art, lifted, display, theme);
        }
        art
    }

    fn art_height(&self, width: f32, display: Display) -> f32 {
        (width / display.aspect_ratio.unwrap_or_else(|| self.kind.ratio())).round()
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

    fn interactive(
        self: &Rc<Self>,
        content: El,
        watch: &Watch,
        display: Display,
        theme: &Kit,
        summary: Option<&str>,
    ) -> El {
        let duration = self
            .duration_seconds
            .filter(|_| display.duration)
            .map(timecode);
        let card = content
            .key(&self.key)
            .role("button")
            .label(&self.title)
            .description(
                [
                    &self.caption[..],
                    self.episode_tag.as_deref().unwrap_or_default(),
                    self.extra_tag.as_deref().unwrap_or_default(),
                    duration.as_deref().unwrap_or_default(),
                    summary.unwrap_or_default(),
                    self.status
                        .filter(|_| display.status)
                        .map_or("", Status::label),
                    "معاينة: اضغط مطوّلًا أو استخدم قائمة السياق",
                ]
                .into_iter()
                .filter(|part| !part.is_empty())
                .collect::<Vec<_>>()
                .join(" · "),
            )
            .focusable(true)
            .disabled(watch.busy)
            .radius(theme.radius.md);
        let action = self.action.clone();
        let key = self.key.clone();
        let preview = Rc::clone(self);
        let hold = Rc::clone(&preview);
        let menu = Rc::clone(&preview);
        let activate = Rc::clone(self);
        card.on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
            if activate.preview_only {
                watch.show_card(&activate, display, tx);
            } else {
                watch.selected_catalog_card = Some(key.clone());
                action.activate(watch);
            }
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
        Rc::new(self).interactive(content.hover_group(), watch, display, theme, None)
    }

    pub fn tile(self, watch: &Watch, width: f32, display: Display, theme: &Kit) -> El {
        let art = self
            .face(watch, width, false, display, theme)
            .focus_ring_for(&self.key, 2.0, 2.0, theme.c.border_focus)
            .group_scale(1.018)
            .group_motion(CARD_ENTER, CARD_EXIT);
        let content = col().w(width).gap(8.0).child(art).children(
            (!matches!(self.kind, Kind::Planet)
                && (display.title
                    || display.metadata
                    || (display.status && !display.watch_overlay && self.status.is_some())))
            .then(|| self.details(display, theme).px(3.0).pb(3.0)),
        );
        col()
            .w(width)
            .key(format!("tile-{}", self.key))
            .hover_group()
            .child(Rc::new(self).interactive(content, watch, display, theme, None))
    }

    pub fn sample(mut self, key: &str) -> Self {
        self.key = format!("{key}-{}", self.key);
        self.preview_only = true;
        self
    }
}

fn watched_indicator(theme: &Kit) -> El {
    row().pin(Some(7.0), Some(7.0), Some(7.0), None).child(
        el().key("card-watched")
            .size(22.0, 22.0)
            .radius(11.0)
            .center()
            .fill(Color::BLACK.alpha(0.78))
            .child(icon(&icons::CHECK, 14.0).color(theme.c.success.icon)),
    )
}

pub(crate) fn timecode(seconds: u32) -> String {
    let (hours, minutes, seconds) = (seconds / 3600, seconds / 60 % 60, seconds % 60);
    if hours > 0 {
        format!("{hours}:{minutes:02}:{seconds:02}")
    } else {
        format!("{minutes}:{seconds:02}")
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

#[derive(Default)]
pub struct Preview {
    sheet: SheetState,
    card: Option<Rc<Card>>,
    display: Display,
    return_focus: Option<String>,
}

impl Preview {
    pub fn close(&mut self) {
        drop(self.sheet.close());
        self.card = None;
        self.return_focus = None;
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
            self.card_preview.return_focus = None;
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
        .focus_return(
            watch
                .card_preview
                .return_focus
                .as_deref()
                .unwrap_or(&card.key),
        )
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
            .disabled(watch.busy || card.preview_only)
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
            None if target.episode_id.is_none() => "شغّل الفيلم",
            None => "شغّل الحلقة",
        };
        actions = actions.child(
            action_row(
                "preview-play",
                title,
                &PLAY,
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
        if card.markable {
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
        .focus_return(
            watch
                .card_preview
                .return_focus
                .as_deref()
                .unwrap_or(&card.key),
        )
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
