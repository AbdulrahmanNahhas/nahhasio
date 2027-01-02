use std::time::Duration;

use nahhas_ui::{heading, icons, label, muted};
use rune::{
    Direction, El, Icon, Key, KeyEvent, Latest, ScrollSpec, SurfaceFit, TextEdit, Tx, col, el,
    icon, row,
};
use rune_kit::{Dialog, Kit, TextInput};
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::{Browse, BrowsePreset, Destination, EntityFilter, EntityKind},
    connection::{CheckError, Session},
    family,
    home_data::Planet,
    navigation::{self, Section},
    sources::Target,
};

const INPUT: &str = "palette-query";
const TRIGGER: &str = "global-search";
const MAX_QUERY: usize = 200;
const PAGE_SIZE: u64 = 24;

#[derive(Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "lowercase")]
enum Kind {
    Work,
    Season,
    Episode,
    Release,
    Profile,
    Person,
    Studio,
    Planet,
    Media,
}

impl Kind {
    const ALL: [Self; 9] = [
        Self::Work,
        Self::Season,
        Self::Episode,
        Self::Release,
        Self::Profile,
        Self::Person,
        Self::Studio,
        Self::Planet,
        Self::Media,
    ];

    fn key(self) -> &'static str {
        match self {
            Self::Work => "work",
            Self::Season => "season",
            Self::Episode => "episode",
            Self::Release => "release",
            Self::Profile => "profile",
            Self::Person => "person",
            Self::Studio => "studio",
            Self::Planet => "planet",
            Self::Media => "media",
        }
    }

    fn title(self) -> &'static str {
        match self {
            Self::Work => "الأعمال",
            Self::Season => "المواسم",
            Self::Episode => "الحلقات",
            Self::Release => "الإصدارات",
            Self::Profile => "الملفات العائلية",
            Self::Person => "الصنّاع",
            Self::Studio => "الاستوديوهات",
            Self::Planet => "الكواكب",
            Self::Media => "الشارات والإعلانات",
        }
    }

    fn glyph(self) -> &'static Icon {
        match self {
            Self::Work => &icons::PHOTO,
            Self::Season | Self::Release => &icons::OUTLINE_LIST_CHANGELOG,
            Self::Episode => &icons::OUTLINE_VIDEO,
            Self::Profile => Section::Profile.display().2,
            Self::Person => Section::People.display().2,
            Self::Studio => Section::Studios.display().2,
            Self::Planet => Section::Planets.display().2,
            Self::Media => Section::Trailers.display().2,
        }
    }
}

#[derive(Clone)]
pub struct Query {
    pub text: String,
    kind: Option<Kind>,
    page: u64,
}

impl Query {
    pub fn load(&self, session: &Session) -> Result<Results, CheckError> {
        self.fetch(session, if self.kind.is_some() { PAGE_SIZE } else { 6 })
    }

    fn fetch(&self, session: &Session, size: u64) -> Result<Results, CheckError> {
        let page = self.page.to_string();
        let size = size.to_string();
        let mut params = vec![
            ("q", self.text.as_str()),
            ("page", &page),
            ("pageSize", &size),
        ];
        params.extend(self.kind.map(|kind| ("kind", kind.key())));
        session.get("/api/v1/catalog/search", &params)
    }
}

#[derive(Deserialize)]
pub struct Results {
    groups: Vec<Group>,
}

impl Results {
    fn groups(&self) -> impl Iterator<Item = &Group> {
        Kind::ALL
            .into_iter()
            .filter_map(|kind| self.groups.iter().find(|group| group.kind == kind))
    }

    fn entries(&self) -> impl Iterator<Item = (Kind, &Entry)> {
        self.groups()
            .flat_map(|group| group.items.iter().map(|entry| (group.kind, entry)))
    }
}

#[derive(Deserialize)]
struct Group {
    kind: Kind,
    total: u64,
    items: Vec<Entry>,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Entry {
    id: Uuid,
    title: String,
    detail: Option<String>,
    matched_name: Option<String>,
    artwork_id: Option<Uuid>,
    avatar_key: Option<String>,
    work_id: Option<Uuid>,
    installment_id: Option<Uuid>,
    planet: Option<Planet>,
    video_id: Option<String>,
}

impl Entry {
    fn key(&self, kind: Kind, palette: bool) -> String {
        format!(
            "{}-{}-{}",
            if palette { "palette" } else { "result" },
            kind.key(),
            self.id
        )
    }

    fn open(&self, kind: Kind, watch: &mut Watch, tx: &mut Tx) {
        if watch.busy {
            return;
        }
        if kind == Kind::Media {
            if let Some(url) = self.video_id.as_deref().and_then(video_url) {
                let _ = tx.open_url(&url);
            }
            return;
        }
        watch.player = None;
        match kind {
            Kind::Work => watch.follow(Destination::Work(self.id)),
            Kind::Season | Kind::Episode | Kind::Release => {
                if let (Some(work), Some(installment_id)) = (self.work_id, self.installment_id) {
                    watch.follow(Destination::Work(work));
                    watch.open_work_unit(Target {
                        work,
                        installment_id,
                        episode_id: (kind == Kind::Episode).then_some(self.id),
                    });
                }
            }
            Kind::Profile => watch.follow(Destination::Member(self.id)),
            Kind::Person | Kind::Studio => {
                watch.follow(Destination::Browse(Browse {
                    number: 1,
                    entity: Some(EntityFilter {
                        kind: if kind == Kind::Studio {
                            EntityKind::Studio
                        } else {
                            EntityKind::Person
                        },
                        id: self.id,
                        name: self.title.clone(),
                        include_hidden: watch
                            .session
                            .as_ref()
                            .is_some_and(|session| session.user.is_admin),
                    }),
                    ..Default::default()
                }));
            }
            Kind::Planet => {
                if let Some(planet) = &self.planet {
                    watch.follow(Destination::Browse(Browse {
                        number: 1,
                        preset: BrowsePreset::Planet(Box::new(planet.clone())),
                        ..Default::default()
                    }));
                }
            }
            Kind::Media => unreachable!(),
        }
    }
}

pub fn video_url(id: &str) -> Option<String> {
    (id.len() == 11
        && id
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'-' | b'_')))
    .then(|| format!("https://www.youtube.com/watch?v={id}"))
}

pub struct Palette {
    open: bool,
    edit: TextEdit,
    recent: Vec<String>,
    selected: Option<usize>,
    requested: String,
    result: Option<Result<Results, CheckError>>,
    request: Latest<Result<Results, CheckError>>,
}

impl Default for Palette {
    fn default() -> Self {
        Self {
            open: false,
            edit: TextEdit::default(),
            recent: Vec::new(),
            selected: None,
            requested: String::new(),
            result: None,
            request: Latest::default().debounce(Duration::from_millis(170)),
        }
    }
}

impl Palette {
    pub fn set_waker(&self, waker: rune::Waker) {
        self.request.set_waker(waker);
    }

    pub fn close(&mut self) {
        self.open = false;
        self.selected = None;
        self.requested.clear();
        self.result = None;
        self.request.cancel();
    }

    pub fn clear(&mut self) {
        self.close();
        self.edit = TextEdit::default();
        self.recent.clear();
    }

    pub fn poll(&mut self) -> bool {
        if let Some(result) = self.request.take() {
            self.selected = result
                .as_ref()
                .ok()
                .and_then(|results| results.entries().next().map(|_| 0));
            self.result = Some(result);
            return true;
        }
        false
    }

    fn text(&self) -> String {
        self.edit.text.trim().chars().take(MAX_QUERY).collect()
    }

    fn set_text(&mut self, text: &str) {
        self.edit = TextEdit::new(text).with_input_budget(rune::InputBudget::chars(MAX_QUERY));
    }

    fn remember(&mut self) {
        let text = self.text();
        if !text.is_empty() {
            self.recent.retain(|item| item != &text);
            self.recent.insert(0, text);
            self.recent.truncate(7);
        }
    }

    fn entries(&self) -> impl Iterator<Item = (Kind, &Entry)> {
        self.result
            .as_ref()
            .and_then(|result| result.as_ref().ok())
            .into_iter()
            .flat_map(Results::entries)
    }

    fn selection_key(&self) -> Option<String> {
        let index = self.selected?;
        if self.requested.is_empty() {
            Some(format!("palette-recent-{index}"))
        } else {
            self.entries()
                .nth(index)
                .map(|(kind, entry)| entry.key(kind, true))
        }
    }
}

impl Watch {
    pub fn toggle_palette(&mut self, tx: &mut Tx) {
        if self.session.is_none() {
            return;
        }
        if self.palette.open {
            self.palette.close();
            return;
        }
        self.library_preview = None;
        self.card_preview.close();
        self.sidebar_peeking = false;
        drop(self.navigation_drawer.close());
        self.palette.open = true;
        let text = match &self.destination {
            Some(Destination::Search(query)) => query.text.as_str(),
            _ => "",
        };
        self.palette.set_text(text);
        self.palette.edit.set_selection(0, text.len());
        self.search_palette();
        tx.focus(INPUT, tx.by_keys());
    }

    fn search_palette(&mut self) {
        let text = self.palette.text();
        if text == self.palette.requested || !self.palette.open {
            return;
        }
        self.palette.requested.clone_from(&text);
        self.palette.selected = None;
        self.palette.result = None;
        if let Some(session) = self.session.clone().filter(|_| !text.is_empty()) {
            let query = Query {
                text,
                kind: None,
                page: 1,
            };
            self.palette
                .request
                .request((query, session), |(query, session)| {
                    query.fetch(&session, 3)
                });
        } else {
            self.palette.request.cancel();
        }
    }

    fn pick_recent(&mut self, index: usize, tx: &mut Tx) {
        if let Some(text) = self.palette.recent.get(index).cloned() {
            self.palette.set_text(&text);
            self.search_palette();
            tx.focus(INPUT, tx.by_keys());
            tx.scroll_to_y("palette-list", 0.0);
        }
    }

    fn open_full_search(&mut self) {
        let text = self.palette.text();
        if text.is_empty() || self.busy {
            return;
        }
        self.palette.remember();
        self.palette.close();
        self.player = None;
        let destination = Destination::Search(Query {
            text,
            kind: None,
            page: 1,
        });
        if matches!(self.destination, Some(Destination::Search(_))) {
            self.load(destination);
        } else {
            self.follow(destination);
        }
    }

    fn open_search_entry(&mut self, kind: Kind, entry: &Entry, tx: &mut Tx) {
        if !self.busy {
            self.palette.remember();
            self.palette.close();
            entry.open(kind, self, tx);
        }
    }

    fn palette_key(&mut self, event: &KeyEvent, tx: &mut Tx) -> bool {
        if self.palette.edit.is_composing() {
            return false;
        }
        match event.key {
            Key::Enter if event.mods.ctrl || event.mods.cmd => self.open_full_search(),
            Key::Enter => {
                let selected = self.palette.selected.unwrap_or(0);
                let entry = self
                    .palette
                    .entries()
                    .nth(selected)
                    .map(|(kind, entry)| (kind, entry.clone()));
                if self.palette.requested.is_empty() {
                    self.pick_recent(selected, tx);
                } else if let Some((kind, entry)) = entry {
                    self.open_search_entry(kind, &entry, tx);
                } else {
                    self.open_full_search();
                }
            }
            Key::Down | Key::Up
                if !event.mods.shift && !event.mods.alt && !event.mods.ctrl && !event.mods.cmd =>
            {
                let recent = self.palette.requested.is_empty();
                let len = if recent {
                    self.palette.recent.len()
                } else {
                    self.palette.entries().count()
                };
                if len != 0 {
                    let next = match (self.palette.selected, &event.key) {
                        (None, Key::Down) => 0,
                        (None, _) => len - 1,
                        (Some(current), Key::Down) => (current + 1) % len,
                        (Some(current), _) => (current + len - 1) % len,
                    };
                    self.palette.selected = Some(next);
                    if let Some(key) = self.palette.selection_key() {
                        tx.scroll_into_view_in("palette-list", key);
                    }
                }
            }
            _ => return false,
        }
        true
    }
}

pub fn trigger(theme: &Kit, selected: bool) -> El {
    let keys = if cfg!(target_os = "macos") {
        "⌘K"
    } else {
        "Ctrl+K"
    };
    theme.interactive(
        row()
            .key(TRIGGER)
            .role("button")
            .focusable(true)
            .label(format!("البحث الشامل · {keys}"))
            .a11y_selected(selected)
            .w_full()
            .center_y()
            .h(40.0)
            .gap(10.0)
            .px(12.0)
            .radius(theme.radius.lg)
            .fill(if selected {
                theme.c.layer_02
            } else {
                theme.c.layer_01
            })
            .border(1.0, theme.c.border_muted)
            .child(
                icon(&icons::MAGNIFYING_GLASS, 19.0)
                    .color(theme.c.icon_muted)
                    .a11y_hidden(),
            )
            .child(
                label("البحث الشامل", theme)
                    .min_w(0.0)
                    .grow(1.0)
                    .truncate()
                    .a11y_hidden(),
            )
            .child(shortcut(keys, theme).a11y_hidden())
            .on_press(Watch::toggle_palette),
    )
}

pub fn overlay(watch: &Watch, size: (f32, f32), theme: &Kit, overlays: &mut Vec<El>) {
    let state = &watch.palette;
    if !state.open {
        return;
    }
    let field = TextInput::new(&state.edit)
        .label("ابحث في المكتبة")
        .active_descendant(state.selection_key())
        .placeholder("ابحث عن عمل، حلقة، أو اسم…")
        .dir(Direction::Auto)
        .width(None)
        .height(46.0)
        .text_style(theme.ty.body)
        .leading_icon(&icons::MAGNIFYING_GLASS)
        .clear_button()
        .clear_button_label("امسح عبارة البحث")
        .on_action(|watch: &mut Watch, tx| {
            watch.palette.set_text("");
            watch.search_palette();
            tx.focus(INPUT, tx.by_keys());
            tx.scroll_to_y("palette-list", 0.0);
        })
        .on_edit(|watch: &mut Watch| &mut watch.palette.edit)
        .on_key_preview(Watch::palette_key)
        .on_change(|watch: &mut Watch, tx| {
            watch.search_palette();
            tx.scroll_to_y("palette-list", 0.0);
        })
        .build(theme)
        .key(INPUT)
        .w(0.0)
        .grow(1.0);
    let close = navigation::toolbar_icon(&icons::CLOSE, "إغلاق البحث")
        .on_press(|watch: &mut Watch| watch.palette.close())
        .build(theme)
        .key("palette-close");
    let mut list = col()
        .key("palette-list")
        .w_full()
        .min_h(0.0)
        .grow(1.0)
        .gap(10.0)
        .padding(10.0)
        .scroll(ScrollSpec::default());
    let mut content_height = 194.0_f32;
    if state.requested.is_empty() && !state.recent.is_empty() {
        content_height += 36.0 * state.recent.len() as f32;
        list = list
            .child(group_title("عمليات البحث الأخيرة", None, theme))
            .children(state.recent.iter().enumerate().map(|(index, text)| {
                theme.interactive(
                    row()
                        .w_full()
                        .min_h(40.0)
                        .center_y()
                        .gap(9.0)
                        .px(8.0)
                        .fill(selection_fill(state.selected == Some(index), theme))
                        .radius(theme.radius.md)
                        .key(format!("palette-recent-{index}"))
                        .role("button")
                        .focusable(true)
                        .label(text)
                        .child(
                            icon(&icons::RESET, 16.0)
                                .color(theme.c.icon_muted)
                                .a11y_hidden(),
                        )
                        .child(label(text, theme).truncate().min_w(0.0).shrink())
                        .on_press(move |watch: &mut Watch, tx: &mut Tx| {
                            watch.pick_recent(index, tx)
                        }),
                )
            }));
    } else if let Some(Ok(results)) = &state.result
        && results.entries().next().is_some()
    {
        let mut index = 0;
        for group in results.groups() {
            content_height += 30.0 + 57.0 * group.items.len() as f32;
            list = list.child(
                col()
                    .w_full()
                    .gap(3.0)
                    .child(group_title(group.kind.title(), Some(group.total), theme))
                    .children(group.items.iter().map(|entry| {
                        let selected = state.selected == Some(index);
                        index += 1;
                        result_row(watch, group.kind, entry, true, selected, theme)
                    })),
            );
        }
    } else {
        let status = if state.requested.is_empty() {
            "ابحث بالعربية أو بالعنوان الأصلي أو باسم بديل."
        } else if let Some(Err(error)) = &state.result {
            crate::view::error_text(error)
        } else if state.request.is_busy() {
            "جارٍ البحث…"
        } else {
            "لا توجد نتائج مطابقة."
        };
        list = list.child(
            muted(status, theme)
                .padding(10.0)
                .role("status")
                .key("palette-status"),
        );
    }
    let full = nahhas_ui::quiet("عرض كل النتائج")
        .disabled(state.requested.is_empty() || watch.busy)
        .on_press(Watch::open_full_search)
        .build(theme)
        .key("palette-full-results");
    Dialog::new("search-palette", "البحث الشامل")
        .open(true)
        .header(false)
        .layer_margin(10.0)
        .width((size.0 - 20.0).min(640.0))
        .height(content_height.min(432.0).min(size.1 - 24.0))
        .on_close(|watch: &mut Watch| watch.palette.close())
        .on_key(|watch: &mut Watch, event, _| {
            if event.key == Key::Enter && (event.mods.ctrl || event.mods.cmd) {
                watch.open_full_search();
                return true;
            }
            false
        })
        .child(
            col()
                .w_full()
                .h_full()
                .min_h(0.0)
                .gap(3.0)
                .child(
                    row()
                        .w_full()
                        .gap(6.0)
                        .center_y()
                        .padding(10.0)
                        .child(field)
                        .child(close),
                )
                .child(list)
                .child(
                    row()
                        .w_full()
                        .px(9.0)
                        .py(4.0)
                        .gap(4.0)
                        .center_y()
                        .justify_between()
                        .fill(theme.c.layer_01)
                        .child(
                            row()
                                .gap(5.0)
                                .center_y()
                                .child(shortcut("↑ ↓", theme))
                                .child(shortcut("↵", theme))
                                .children(
                                    (size.0 >= 470.0).then(|| {
                                        muted("للتنقّل والفتح", theme).font(theme.caption())
                                    }),
                                ),
                        )
                        .child(
                            row()
                                .gap(5.0)
                                .center_y()
                                .children((size.0 >= 470.0).then(|| {
                                    shortcut(
                                        if cfg!(target_os = "macos") {
                                            "⌘↵"
                                        } else {
                                            "Ctrl+↵"
                                        },
                                        theme,
                                    )
                                }))
                                .child(full),
                        ),
                ),
        )
        .build(theme, overlays);
}

fn shortcut(value: &str, theme: &Kit) -> El {
    muted(value, theme)
        .dir(Direction::Ltr)
        .font(theme.caption())
        .px(5.0)
        .py(2.0)
        .radius(theme.radius.sm)
        .fill(theme.c.layer_02)
        .a11y_hidden()
}

fn group_title(name: &str, total: Option<u64>, theme: &Kit) -> El {
    row()
        .px(8.0)
        .gap(8.0)
        .center_y()
        .child(
            label(name, theme)
                .font(theme.ty.body_medium)
                .role("heading"),
        )
        .children(total.map(|total| muted(total.to_string(), theme).font(theme.caption())))
}

fn selection_fill(selected: bool, theme: &Kit) -> rune::Color {
    if selected {
        theme.on(theme.c.bg_accent.alpha(0.16), theme.c.layer_02)
    } else {
        theme.c.layer_01
    }
}

fn result_row(
    watch: &Watch,
    kind: Kind,
    entry: &Entry,
    palette: bool,
    selected: bool,
    theme: &Kit,
) -> El {
    let height = if palette { 46.0 } else { 55.0 };
    let glyph = kind.glyph();
    let art = if kind == Kind::Profile {
        family::avatar_for(
            watch,
            &entry.title,
            entry.avatar_key.as_deref(),
            height - 6.0,
            theme,
        )
    } else {
        let width = if matches!(kind, Kind::Episode | Kind::Media) {
            height + 6.0
        } else if matches!(kind, Kind::Work | Kind::Season | Kind::Release) {
            height * 0.67
        } else {
            height
        };
        let radius = theme.radius.sm;
        row()
            .size(width, height)
            .radius(radius)
            .clip_rounded(radius)
            .center()
            .fill(theme.c.layer_02)
            .child(icon(glyph, 16.0).color(theme.c.icon_muted))
            .children(artwork::cached(watch, entry.artwork_id, 128).map(|image| {
                el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                    .pixels_fit(image.pixels(), SurfaceFit::Fill)
            }))
    };
    let key = entry.key(kind, palette);
    let meta = match (&entry.detail, &entry.matched_name) {
        (Some(detail), Some(alternate)) => format!("{alternate} · {detail}"),
        (Some(text), None) | (None, Some(text)) => text.clone(),
        (None, None) => String::new(),
    };
    let entry = entry.clone();
    theme.interactive(
        row()
            .key(&key)
            .w_full()
            .px(8.0)
            .py(4.0)
            .gap(9.0)
            .center_y()
            .radius(theme.radius.md)
            .fill(selection_fill(selected, theme))
            .role("button")
            .focusable(true)
            .label(&entry.title)
            .description(&meta)
            .a11y_selected(selected)
            .disabled(watch.busy)
            .child(art.a11y_hidden())
            .child(
                col()
                    .w(0.0)
                    .grow(1.0)
                    .gap(1.0)
                    .child(
                        label(&entry.title, theme)
                            .font(theme.ty.body_medium)
                            .dir(Direction::Rtl)
                            .truncate(),
                    )
                    .children((!meta.is_empty()).then(|| {
                        muted(&meta, theme)
                            .font(theme.caption())
                            .dir(Direction::Rtl)
                            .truncate()
                    })),
            )
            .child(
                icon(
                    if kind == Kind::Media {
                        &icons::ARROW_UP_RIGHT
                    } else {
                        &icons::CHEVRON_LEFT
                    },
                    16.0,
                )
                .color(theme.c.icon_muted)
                .a11y_hidden(),
            )
            .on_press(move |watch: &mut Watch, tx: &mut Tx| {
                if palette {
                    watch.open_search_entry(kind, &entry, tx);
                } else {
                    if kind != Kind::Media {
                        watch.selected_catalog_card = Some(key.clone());
                    }
                    entry.open(kind, watch, tx);
                }
            }),
    )
}

pub fn page(watch: &Watch, query: &Query, results: &Results, theme: &Kit) -> El {
    let browse_query = query.clone();
    let top = row()
        .w_full()
        .gap(8.0)
        .flex_wrap()
        .center_y()
        .justify_between()
        .child(
            col()
                .gap(2.0)
                .child(heading("نتائج البحث", theme).key("search-results"))
                .child(muted(&query.text, theme)),
        )
        .child(
            nahhas_ui::quiet("تعديل البحث")
                .on_press(Watch::toggle_palette)
                .build(theme)
                .key("edit-global-search"),
        );
    let mut page = col().key("search-page").w_full().gap(16.0).child(top);
    if let Some(kind) = query.kind {
        page = page.child(
            nahhas_ui::quiet("كل الفئات")
                .on_press(move |watch: &mut Watch| {
                    watch.load(Destination::Search(Query {
                        kind: None,
                        page: 1,
                        ..browse_query.clone()
                    }));
                })
                .build(theme)
                .key("all-search-groups"),
        );
        if results.groups.iter().all(|group| group.items.is_empty()) {
            page = page.child(muted(
                format!("لا توجد نتائج أخرى في فئة {}.", kind.title()),
                theme,
            ));
        }
    } else if results.groups.is_empty() {
        page = page.child(muted("لا توجد نتائج مطابقة.", theme));
    }
    for group in results.groups() {
        let kind = group.kind;
        let mut header = row()
            .w_full()
            .center_y()
            .gap(6.0)
            .justify_between()
            .child(group_title(kind.title(), Some(group.total), theme).shrink());
        if query.kind.is_none() && group.total > group.items.len() as u64 {
            let query = Query {
                kind: Some(kind),
                page: 1,
                ..query.clone()
            };
            header = header.child(
                nahhas_ui::quiet("عرض الفئة")
                    .on_press(move |watch: &mut Watch| {
                        watch.load(Destination::Search(query.clone()));
                    })
                    .build(theme)
                    .label(format!("عرض كل نتائج {}", kind.title()))
                    .key(format!("search-group-{}", kind.key())),
            );
        }
        page = page.child(
            col()
                .w_full()
                .key(format!("search-results-{}", kind.key()))
                .gap(4.0)
                .child(header)
                .children(
                    group
                        .items
                        .iter()
                        .map(|entry| result_row(watch, kind, entry, false, false, theme)),
                ),
        );
    }
    if query.kind.is_some() {
        let total = results.groups.first().map_or(0, |group| group.total);
        let step = |label, number| {
            let next = Query {
                page: number,
                ..query.clone()
            };
            nahhas_ui::button(label, theme, move |watch: &mut Watch| {
                watch.load(Destination::Search(next.clone()))
            })
            .key(format!("search-page-{number}"))
        };
        page = page.child(
            row()
                .gap(8.0)
                .children((query.page > 1).then(|| step("السابق", query.page - 1)))
                .children((query.page * PAGE_SIZE < total).then(|| step("التالي", query.page + 1))),
        );
    }
    page
}
