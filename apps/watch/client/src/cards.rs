//! Watch artwork cards and their shared preview interaction.

use std::rc::Rc;

use nahhas_ui::{icons, label, muted, primary};
use rune::{Cx, El, Icon, Key, SurfaceFit, col, el, icon, row};
use rune_kit::{Badge, BadgeVariant, Kit, Sheet, SheetDetent, SheetState};
use uuid::Uuid;

use crate::{
    Watch,
    catalog::{
        Browse, Contribution, Destination, Entity, EntityFilter, EntityKind, Episode, Page,
        Viewing, WorkSummary, assigned_artwork,
    },
    sources::Target,
};

const GAP: f32 = 12.0;

#[derive(Clone, Copy)]
pub enum Kind {
    Work,
    Person,
    Studio,
    Episode,
}

impl Kind {
    fn ratio(self) -> f32 {
        match self {
            Self::Work => 2.0 / 3.0,
            Self::Person => 4.0 / 5.0,
            Self::Studio => 1.0,
            Self::Episode => 16.0 / 9.0,
        }
    }

    fn glyph(self) -> &'static Icon {
        match self {
            Self::Work => &icons::OUTLINE_VIDEO,
            Self::Person => &icons::GLASSES,
            Self::Studio => &icons::CUBE,
            Self::Episode => &icons::OUTLINE_LIST_CHANGELOG,
        }
    }

    fn min_width(self) -> f32 {
        match self {
            Self::Work | Self::Person | Self::Studio => 121.0,
            Self::Episode => 195.0,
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
    Work(Uuid),
    Episode(Target),
    Entity(EntityFilter),
}

impl Action {
    fn label(&self) -> &'static str {
        match self {
            Self::Work(_) => "افتح العمل",
            Self::Episode(_) => "اعرض تفاصيل المشاهدة",
            Self::Entity(_) => "اعرض الأعمال",
        }
    }

    fn activate(&self, watch: &mut Watch, toggle_episode: bool) {
        if watch.busy {
            return;
        }
        watch.card_preview.close();
        match self {
            Self::Work(id) => watch.navigate(Destination::Work(*id)),
            Self::Episode(target) => {
                if !matches!(&watch.page, Some(Page::Work(detail, _)) if detail.work.id == target.work)
                {
                    watch.navigate(Destination::Work(target.work));
                }
                let already_open = watch.installment == Some(target.installment_id)
                    && watch.episode == target.episode_id;
                watch.installment = Some(target.installment_id);
                watch.episode = if toggle_episode && already_open {
                    None
                } else {
                    target.episode_id
                };
            }
            Self::Entity(entity) => watch.follow(Destination::Browse(Browse {
                entity: Some(entity.clone()),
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
    summary: String,
    art: Option<Uuid>,
    kind: Kind,
    action: Action,
    status: Option<Status>,
    progress: Option<f32>,
}

impl Card {
    pub fn work(work: &WorkSummary, watch_state: Option<&str>) -> Self {
        Self {
            key: format!("work-{}", work.id),
            title: work.title().into(),
            caption: work
                .release_year
                .map_or_else(String::new, |year| year.to_string()),
            summary: work.summary.clone(),
            art: work.poster.or(work.banner).map(|art| art.id),
            kind: Kind::Work,
            action: Action::Work(work.id),
            status: match watch_state {
                Some("watched") => Some(Status::Watched),
                Some("in-progress") => Some(Status::InProgress),
                _ => None,
            },
            progress: None,
        }
    }

    pub fn viewing(section: &str, item: &Viewing) -> Self {
        let target = Target {
            work: item.work.id,
            installment_id: item.installment_id,
            episode_id: item.episode_id,
        };
        let mut caption = item.installment_title.clone();
        if let Some(number) = &item.episode_number {
            caption.push_str(&format!(" · الحلقة \u{2066}{number}\u{2069}"));
        }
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
        let summary = item
            .episode_title
            .clone()
            .unwrap_or_else(|| item.work.summary.clone());
        Self {
            key: format!(
                "{section}-{}",
                item.episode_id.unwrap_or(item.installment_id)
            ),
            title: item.work.title().into(),
            caption,
            summary,
            art: item
                .artwork
                .or(item.work.banner)
                .or(item.work.poster)
                .map(|art| art.id),
            kind: Kind::Episode,
            action: Action::Episode(target),
            status,
            progress,
        }
    }

    pub fn episode(episode: &Episode, target: Target, played: bool) -> Self {
        let number = format!("الحلقة \u{2066}{}\u{2069}", episode.number);
        let (title, caption) = match episode
            .title
            .as_deref()
            .filter(|title| !title.trim().is_empty())
        {
            Some(title) => (title.to_owned(), number),
            None => (number, String::new()),
        };
        let runtime = episode
            .runtime_minutes
            .map(|minutes| format!("{minutes} دقيقة"));
        let caption = [(!caption.is_empty()).then_some(caption), runtime]
            .into_iter()
            .flatten()
            .collect::<Vec<_>>()
            .join(" · ");
        Self {
            key: format!("episode-{}", episode.id),
            title,
            caption,
            summary: episode.summary.clone(),
            art: assigned_artwork(&episode.artwork, "still"),
            kind: Kind::Episode,
            action: Action::Episode(target),
            status: played.then_some(Status::Watched),
            progress: None,
        }
    }

    pub fn entity(kind: EntityKind, entity: &Entity) -> Self {
        Self {
            key: format!("entity-{}", entity.id),
            title: entity.label.clone(),
            caption: format!("الأعمال: {}", entity.count),
            summary: entity.description.clone().unwrap_or_default(),
            art: entity.artwork_id,
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: entity.id,
                name: entity.label.clone(),
            }),
            status: None,
            progress: None,
        }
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
            summary: credit.description.clone().unwrap_or_default(),
            art: assigned_artwork(&credit.artwork, role),
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: credit.id,
                name: credit.name.clone(),
            }),
            status: None,
            progress: None,
        }
    }

    fn face(&self, watch: &Watch, width: f32, lifted: bool, theme: &Kit) -> El {
        let height = (width / self.kind.ratio()).round();
        let face = |key: &str| {
            el().key(key)
                .size(width, height)
                .center()
                .radius(theme.radius.md)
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
        let art = face("art").matched(self.key.as_str());
        if let Some(image) = load_artwork(watch, self.art, self.kind) {
            let (fit, inset) = if matches!(self.kind, Kind::Studio) {
                (SurfaceFit::Fit, 14.0)
            } else {
                (SurfaceFit::Fill, 0.0)
            };
            art.child(
                el().size(width - inset * 2.0, height - inset * 2.0)
                    .radius(theme.radius.md)
                    .pixels_fit(image.pixels(), fit)
                    .a11y_hidden(),
            )
        } else {
            art.child(
                icon(self.kind.glyph(), (width * 0.23).clamp(19.0, 44.0)).color(theme.c.icon_muted),
            )
        }
    }

    fn details(&self, theme: &Kit) -> El {
        let mut details = col().w_full().min_w(0.0).gap(3.0).a11y_hidden().child(
            label(&self.title, theme)
                .font(theme.ty.body_medium)
                .max_lines(2),
        );
        if !self.caption.is_empty() {
            details = details.child(
                muted(&self.caption, theme)
                    .font(theme.ty.small)
                    .max_lines(2),
            );
        }
        if let Some(status) = self.status {
            let variant = match status {
                Status::Watched => BadgeVariant::Success,
                Status::InProgress => BadgeVariant::Subtle,
            };
            details = details.child(Badge::new(status.label()).variant(variant).build(theme));
        }
        if let Some(progress) = self.progress.filter(|&value| value > 0.0) {
            details = details.child(
                el().w_full()
                    .h(3.0)
                    .radius(2.0)
                    .fill(theme.c.layer_03)
                    .child(
                        el().w_frac(progress)
                            .h_full()
                            .radius(2.0)
                            .fill(theme.c.icon_accent),
                    ),
            );
        }
        details
    }

    fn interactive(self, content: El, watch: &Watch, expanded: Option<bool>, theme: &Kit) -> El {
        let mut card = theme
            .interactive(content)
            .key(&self.key)
            .role("button")
            .label(&self.title)
            .description(
                [
                    &self.caption[..],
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
            .focus_ring(2.0, 1.0, theme.c.border_focus)
            .press_scale(0.975);
        if let Some(expanded) = expanded {
            card = card.expanded(expanded);
        }
        let action = self.action.clone();
        let preview = Rc::new(self);
        let hold = Rc::clone(&preview);
        let menu = Rc::clone(&preview);
        card.on_press(move |watch: &mut Watch| action.activate(watch, true))
            .on_long_press(move |watch: &mut Watch, _, _| watch.show_card(&hold))
            .on_secondary_press(move |watch: &mut Watch, _, _| watch.show_card(&menu))
            .on_key(move |watch: &mut Watch, key, _| {
                if key.key == Key::ContextMenu || (key.key == Key::Function(10) && key.mods.shift) {
                    watch.show_card(&preview);
                    return true;
                }
                false
            })
    }

    pub fn compact(self, watch: &Watch, expanded: bool, theme: &Kit) -> El {
        let details = self.details(theme).grow(1.0).w(0.0);
        let content = row()
            .w_full()
            .gap(10.0)
            .padding(6.0)
            .center_y()
            .fill(if expanded {
                theme.c.layer_03
            } else {
                theme.c.layer_01
            })
            .child(self.face(watch, 96.0, false, theme))
            .child(details);
        self.interactive(content, watch, Some(expanded), theme)
    }

    fn tile(self, watch: &Watch, width: f32, theme: &Kit) -> El {
        let content = col()
            .w(width)
            .gap(5.0)
            .child(self.face(watch, width, false, theme))
            .child(self.details(theme).px(3.0).pb(5.0));
        self.interactive(content, watch, None, theme)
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
    let width = ((width - GAP * (columns - 1) as f32) / columns as f32).floor();
    let mut cards = cards.into_iter().peekable();
    let mut grid = col().w_full().gap(GAP);
    while cards.peek().is_some() {
        let line = row().w_full().gap(GAP).items_start().children(
            cards
                .by_ref()
                .take(columns)
                .map(|card| card.tile(watch, width, theme)),
        );
        grid = grid.child(line);
    }
    grid
}

pub fn strip(
    cards: impl IntoIterator<Item = Card>,
    tile_width: f32,
    watch: &Watch,
    theme: &Kit,
) -> El {
    col()
        .key("filmstrip")
        .w_full()
        .min_w(0.0)
        .scroll_x()
        .scroll_edge_fade(10.0)
        .child(
            row().gap(GAP).items_start().children(
                cards
                    .into_iter()
                    .map(|card| card.tile(watch, tile_width, theme)),
            ),
        )
}

fn load_artwork(watch: &Watch, id: Option<Uuid>, kind: Kind) -> Option<rune::Image> {
    let width = if matches!(kind, Kind::Episode) {
        640
    } else {
        320
    };
    Some(
        watch
            .artwork
            .as_ref()?
            .get(watch.session.as_ref()?, id?, width),
    )
}

pub fn work_art(watch: &Watch, work: &WorkSummary, width: f32, theme: &Kit) -> El {
    Card::work(work, None).face(watch, width, false, theme)
}

#[derive(Default)]
pub struct Preview {
    sheet: SheetState,
    card: Option<Rc<Card>>,
}

impl Preview {
    pub fn close(&mut self) {
        drop(self.sheet.close());
        self.card = None;
    }
}

impl Watch {
    fn show_card(&mut self, card: &Rc<Card>) {
        if !self.busy {
            let detent = match card.kind {
                Kind::Person | Kind::Studio => SheetDetent::Medium,
                _ => SheetDetent::Large,
            };
            self.card_preview.card = Some(Rc::clone(card));
            drop(self.card_preview.sheet.open_at(detent));
        }
    }
}

pub fn preview(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    let Some(card) = &watch.card_preview.card else {
        return;
    };
    let (width, height) = cx.window_size();
    let art_fraction = if width < 740.0 && matches!(card.kind, Kind::Person | Kind::Studio) {
        0.27
    } else {
        0.42
    };
    let art_width = (height * art_fraction * card.kind.ratio())
        .clamp(90.0, 320.0)
        .min(width - 64.0);
    let action = card.action.clone();
    let mut body = col()
        .w_full()
        .gap(12.0)
        .child(
            row()
                .w_full()
                .justify_center()
                .child(card.face(watch, art_width, true, theme)),
        )
        .child(muted(&card.caption, theme));
    if !card.summary.trim().is_empty() {
        body = body.child(label(&card.summary, theme));
    }
    Sheet::new("card-preview", &watch.card_preview.sheet)
        .bind(|watch: &mut Watch| &mut watch.card_preview.sheet)
        .desktop_breakpoint(740.0)
        .dialog_width(448.0)
        .title(&card.title)
        .close_button(true)
        .close_label("إغلاق المعاينة")
        .grabber_label("حجم المعاينة")
        .focus_return(&card.key)
        .on_close(|watch: &mut Watch| watch.card_preview.close())
        .child(body.key("card-preview-details"))
        .footer(
            primary(
                card.action.label(),
                theme,
                watch.busy,
                move |watch: &mut Watch| {
                    action.activate(watch, false);
                },
            )
            .key("preview-open"),
        )
        .build(theme, cx, overlays);
}
