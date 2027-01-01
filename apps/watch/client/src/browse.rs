use std::{collections::BTreeMap, time::Duration};

use nahhas_ui::{heading, icons, label, muted};
use rune::{Cx, Direction, El, Latest, ScrollSpec, TextEdit, Tx, WakeKey, col, row};
use rune_kit::{
    Badge, Button, ButtonVariant, ControlSize, Kit, RangeHandle, RangeSlider, SegmentedControl,
    Select, SelectOption, SelectState, Sheet, SheetDesktopPresentation, SheetState, Switch,
    TextInput,
};
use serde::Serialize;

use crate::{
    Watch,
    cards::{self, Card, Display},
    catalog::{Browse, CatalogPage, Destination, Facets, Shelf},
    connection::CheckError,
};

const SEARCH_WAKE: WakeKey = WakeKey::new(2);
const SORTS: [(&str, &str); 9] = [
    ("year-desc", "الأحدث إصدارًا"),
    ("latest-released-desc", "أحدث إصدار متاح"),
    ("year-asc", "الأقدم إصدارًا"),
    ("score-desc", "الأعلى تقييمًا"),
    ("score-asc", "الأقل تقييمًا"),
    ("title", "حسب العنوان"),
    ("title-desc", "العنوان عكسيًا"),
    ("updated-desc", "آخر تحديث"),
    ("added-desc", "آخر إضافة"),
];
const GROUPS: [(&str, &str); 10] = [
    ("none", "بلا تجميع"),
    ("year", "سنة الإصدار"),
    ("format", "الصيغة"),
    ("audience", "الجمهور"),
    ("status", "حالة الإصدار"),
    ("watchState", "حالة المشاهدة"),
    ("planet", "الكواكب"),
    ("genre", "الأنواع الفنية"),
    ("country", "بلد الإنتاج"),
    ("studio", "الاستوديو الرئيسي"),
];
const LIBRARIES: [&str; 8] = [
    "كل المكتبة",
    "كرتون حديث",
    "كرتون عربي",
    "أفلام أنميشن شرقي",
    "أفلام أنميشن غربي",
    "أفلام تمثيل حي",
    "مسلسلات غربية",
    "مسلسلات عربية",
];
const CRITERIA: [(&str, &str); 6] = [
    ("story", "القصة"),
    ("characters", "الشخصيات"),
    ("depth", "العمق"),
    ("worldBuilding", "بناء العالم"),
    ("originality", "الأصالة"),
    ("craft", "الإتقان"),
];

#[derive(Clone, Default)]
pub struct QueryOptions {
    pub group: Option<&'static str>,
    pub installments: Option<bool>,
    pub private_only: bool,
    library: usize,
    pub filters: Filters,
}

#[derive(Clone, Default, Serialize)]
pub struct Selection {
    pub required: Vec<String>,
    include: Vec<String>,
    exclude: Vec<String>,
}

#[derive(Clone, Default)]
pub struct Filters {
    selections: BTreeMap<String, Selection>,
    minimum: u32,
    maximum: Option<u32>,
    criteria: [u32; 6],
    pub year_from: Option<u32>,
    pub year_to: Option<u32>,
    artwork: bool,
}

impl Filters {
    pub fn json(&self, fixed: BTreeMap<String, Selection>) -> String {
        let mut facets = self.selections.clone();
        for (key, selection) in fixed {
            let current = facets.entry(key).or_default();
            current.required.extend(selection.required);
            current.exclude.extend(selection.exclude);
            current
                .include
                .retain(|value| !current.exclude.contains(value));
        }
        let facets: Vec<_> = facets.into_iter().map(|(key, selection)| {
            serde_json::json!({
                "key": key, "required": selection.required, "include": selection.include, "exclude": selection.exclude
            })
        }).collect();
        let criteria: BTreeMap<_, _> = CRITERIA
            .iter()
            .zip(self.criteria)
            .map(|(&(key, _), value)| (key, value))
            .collect();
        serde_json::json!({
            "facets": facets,
            "minimumRating": self.minimum,
            "maximumRating": self.maximum,
            "minimumScores": criteria,
            "requireBannerAndLogo": self.artwork
        })
        .to_string()
    }

    fn count(&self) -> usize {
        self.selections
            .values()
            .map(|values| values.include.len() + values.exclude.len())
            .sum::<usize>()
            + self.criteria.iter().filter(|&&score| score > 0).count()
            + usize::from(self.minimum > 0)
            + usize::from(self.maximum.is_some())
            + usize::from(self.year_from.is_some())
            + usize::from(self.year_to.is_some())
            + usize::from(self.artwork)
    }
}

impl QueryOptions {
    pub fn library_title(&self) -> &'static str {
        LIBRARIES[self.library]
    }
    pub fn library_facets(&self) -> BTreeMap<String, Selection> {
        let kind = match self.library {
            1 | 2 => "animated-series",
            3 | 4 => "animated-movie",
            5 => "live-action-movie",
            6 | 7 => "live-action-series",
            _ => return BTreeMap::new(),
        };
        let mut facets = BTreeMap::new();
        let mut add = |key: &str, value: &str, exclude| {
            let mut selection = Selection::default();
            if exclude {
                &mut selection.exclude
            } else {
                &mut selection.required
            }
            .push(value.into());
            facets.insert(key.into(), selection);
        };
        add("kinds", kind, false);
        match self.library {
            1 => add("tags", "childhood-classic", true),
            2 | 7 => add("languages", "ar", false),
            3 | 4 => add("tags", "anime-movie", self.library == 4),
            6 => add("languages", "ar", true),
            _ => {}
        }
        facets
    }
}

const SCOPES: [&str; 8] = [
    "all",
    "modern-cartoon",
    "arabic-cartoon",
    "eastern-animation",
    "western-animation",
    "live-movies",
    "western-series",
    "arabic-series",
];

pub fn scope_title(scope: &str) -> Option<&'static str> {
    SCOPES
        .iter()
        .position(|&id| id == scope)
        .map(|index| LIBRARIES[index])
}

pub type Covers = [Option<uuid::Uuid>; 8];

pub fn load_covers(session: crate::connection::Session) -> Covers {
    let mut covers = [None; 8];
    for (library, cover) in covers.iter_mut().enumerate().skip(1) {
        let query = Browse {
            number: 1,
            options: QueryOptions {
                library,
                ..Default::default()
            },
            ..Default::default()
        };
        match query.load(&session, 3) {
            Ok(page) => {
                *cover = page
                    .items
                    .iter()
                    .find_map(|item| item.work.banner.or(item.work.poster).map(|art| art.id))
            }
            Err(_) => break,
        }
    }
    covers
}

pub fn landing(watch: &Watch, members: &[crate::family::Member], width: f32, theme: &Kit) -> El {
    use crate::navigation::Section;
    use nahhas_ui::button;
    let mut page = col()
        .key("browse-landing")
        .w_full()
        .gap(16.0)
        .child(
            row()
                .w_full()
                .center_y()
                .justify_between()
                .child(heading("تصفّح", theme))
                .child(
                    button("كل الأعمال", theme, |w: &mut Watch| {
                        w.follow(Destination::Browse(Browse {
                            number: 1,
                            ..Default::default()
                        }))
                    })
                    .key("all-works"),
                ),
        )
        .child(crate::view::search_form(watch, theme));
    if !members.is_empty() {
        page = page
            .child(label("العائلة", theme))
            .child(crate::family::people(watch, members, theme));
    }
    let columns = if width < 650.0 { 2 } else { 4 };
    let tile_width = cards::column_width(width, columns).min(250.0);
    for (title, indices) in [
        ("مسلسلات وكرتون", &[1, 2, 7, 6][..]),
        ("أفلام", &[3, 4, 5][..]),
    ] {
        page =
            page.child(label(title, theme))
                .child(
                    row()
                        .gap(8.0)
                        .flex_wrap()
                        .children(indices.iter().map(|&index| {
                            let title = LIBRARIES[index];
                            let image = watch.library_covers.as_ref().and_then(|covers| {
                                crate::artwork::cached(watch, covers[index], 320)
                            });
                            let cover = row()
                                .w_full()
                                .h(62.0)
                                .center()
                                .fill(theme.on(theme.c.bg_accent.alpha(0.08), theme.c.layer_02))
                                .child(
                                    rune::icon(
                                        if (3..=5).contains(&index) {
                                            &icons::OUTLINE_VIDEO
                                        } else {
                                            &icons::PHOTO
                                        },
                                        24.0,
                                    )
                                    .color(theme.c.icon_muted)
                                    .a11y_hidden(),
                                )
                                .children(image.map(|image| {
                                    rune::el()
                                        .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                                        .pixels_fit(image.pixels(), rune::SurfaceFit::Fill)
                                }));
                            theme.interactive(
                                col()
                                    .w(tile_width)
                                    .min_h(104.0)
                                    .justify_end()
                                    .clip_rounded(12.0)
                                    .radius(12.0)
                                    .fill(theme.c.layer_02)
                                    .label(title)
                                    .key(format!("library-{index}"))
                                    .child(cover)
                                    .child(label(title, theme).wrap().padding(10.0))
                                    .on_press(move |w: &mut Watch| {
                                        w.selected_catalog_card = Some(format!("library-{index}"));
                                        w.follow(Destination::Browse(Browse {
                                            number: 1,
                                            options: QueryOptions {
                                                library: index,
                                                ..Default::default()
                                            },
                                            ..Default::default()
                                        }))
                                    }),
                            )
                        })),
                );
    }
    page.child(label("اكتشف المكتبة", theme)).child(
        row().gap(8.0).flex_wrap().children(
            [
                Section::Planets,
                Section::People,
                Section::Studios,
                Section::Awards,
                Section::Trailers,
            ]
            .map(|page| {
                button(page.title(), theme, move |w: &mut Watch| {
                    w.follow(page.destination())
                })
                .key(page.display().0)
            }),
        ),
    )
}

#[derive(Clone, Copy, Default, PartialEq)]
pub enum Art {
    #[default]
    Poster,
    Banner,
    Logo,
    Table,
}

#[derive(Default, Clone, Copy)]
struct Appearance {
    art: Art,
    small: bool,
    titles: bool,
    hide_score: bool,
    release: bool,
    hide_watch: bool,
    metadata: bool,
}

impl Appearance {
    fn cards(self) -> Display {
        Display {
            title: self.titles || self.art == Art::Table,
            score: !self.hide_score,
            metadata: self.metadata,
            status: !self.hide_watch,
            fit_art: self.art == Art::Logo,
            watch_overlay: self.art != Art::Table,
            aspect_ratio: matches!(self.art, Art::Banner | Art::Logo).then_some(16.0 / 9.0),
            ..Display::default()
        }
    }
}

#[derive(Default)]
struct Draft {
    filters: Filters,
    privacy: &'static str,
    fields: [TextEdit; 10],
    facet: String,
    find: TextEdit,
    limit: usize,
    error: Option<&'static str>,
    tab: usize,
}

impl Draft {
    fn from_browse(query: &Browse) -> Self {
        let filters = query.options.filters.clone();
        let numbers = [
            filters.year_from,
            filters.year_to,
            (filters.minimum > 0).then_some(filters.minimum),
            filters.maximum,
            Some(filters.criteria[0]),
            Some(filters.criteria[1]),
            Some(filters.criteria[2]),
            Some(filters.criteria[3]),
            Some(filters.criteria[4]),
            Some(filters.criteria[5]),
        ];
        Self {
            fields: std::array::from_fn(|index| {
                TextEdit::new(
                    numbers[index]
                        .filter(|&n| index == 3 || n > 0)
                        .map_or_else(String::new, |n| n.to_string()),
                )
            }),
            privacy: if query.options.private_only {
                "private"
            } else if query.include_hidden {
                "all"
            } else {
                "public"
            },
            filters,
            facet: "genres".into(),
            limit: 20,
            ..Self::default()
        }
    }

    fn validated(&self) -> Option<Filters> {
        let mut numbers = [None; 10];
        for (index, field) in self.fields.iter().enumerate() {
            let text = field.text.trim();
            if !text.is_empty() {
                let ascii: String = text
                    .chars()
                    .map(|ch| match ch {
                        '٠'..='٩' => char::from(b'0' + (ch as u32 - '٠' as u32) as u8),
                        '۰'..='۹' => char::from(b'0' + (ch as u32 - '۰' as u32) as u8),
                        _ => ch,
                    })
                    .collect();
                let n = ascii.parse().ok()?;
                if !(if index < 2 { 1..=9999 } else { 0..=10 }).contains(&n) {
                    return None;
                }
                numbers[index] = Some(n);
            }
        }
        let [
            year_from,
            year_to,
            minimum,
            maximum,
            story,
            characters,
            depth,
            world,
            originality,
            craft,
        ] = numbers;
        if year_from.zip(year_to).is_some_and(|(from, to)| from > to)
            || minimum.unwrap_or(0) > maximum.unwrap_or(10)
        {
            return None;
        }
        Some(Filters {
            year_from,
            year_to,
            minimum: minimum.unwrap_or(0),
            maximum,
            criteria: [story, characters, depth, world, originality, craft]
                .map(Option::unwrap_or_default),
            ..self.filters.clone()
        })
    }

    fn query(&self, mut query: Browse) -> Option<Browse> {
        let filters = self.validated()?;
        if filters.selections.contains_key("watchStates")
            || filters.selections.contains_key("favoriteStates")
        {
            query.shelf = Shelf::All;
        }
        query.options.filters = filters;
        query.options.private_only = self.privacy == "private";
        query.include_hidden = self.privacy == "all";
        query.number = 1;
        Some(query)
    }
}

struct FilterCount {
    request: Latest<Result<u64, CheckError>>,
    result: Option<Result<u64, CheckError>>,
}

impl Default for FilterCount {
    fn default() -> Self {
        Self {
            request: Latest::default().debounce(Duration::from_millis(320)),
            result: None,
        }
    }
}

#[derive(Default)]
pub struct State {
    menus: [SelectState; 6],
    display_sheet: SheetState,
    filter_sheet: SheetState,
    display: Appearance,
    draft: Draft,
    facets: Option<Result<Facets, CheckError>>,
    facet_request: Latest<Result<Facets, CheckError>>,
    search_due: Option<f64>,
    count: FilterCount,
}

impl State {
    pub fn set_waker(&self, waker: rune::Waker) {
        self.count.request.set_waker(waker.clone());
        self.facet_request.set_waker(waker);
    }

    pub fn close(&mut self) {
        drop(self.display_sheet.close());
        drop(self.filter_sheet.close());
        self.search_due = None;
        self.count.request.cancel();
        for menu in &mut self.menus {
            menu.close();
        }
    }

    pub fn clear(&mut self) {
        self.close();
        self.facet_request.cancel();
        self.facets = None;
    }
}

impl Watch {
    fn preview_filters(&mut self) {
        self.browse_ui.draft.error = None;
        self.browse_ui.count.result = None;
        let query = self
            .destination
            .as_ref()
            .and_then(Destination::results)
            .cloned()
            .and_then(|query| self.browse_ui.draft.query(query));
        if let (Some(query), Some(session)) = (query, self.session.clone()) {
            self.browse_ui
                .count
                .request
                .request((query, session), |(query, session)| {
                    query.load(&session, 1).map(|page| page.total)
                });
        } else {
            self.browse_ui.count.request.cancel();
        }
    }

    fn load_browse_facets(&mut self) {
        if let Some(session) = self.session.clone() {
            self.browse_ui.facets = None;
            self.browse_ui
                .facet_request
                .request(session, |session| Facets::load(&session));
        }
    }

    fn search_browse(&mut self) {
        let Some(mut query) = self
            .destination
            .as_ref()
            .and_then(Destination::results)
            .cloned()
        else {
            return;
        };
        let text = self
            .search
            .text
            .trim()
            .chars()
            .take(200)
            .collect::<String>();
        self.browse_ui.search_due = None;
        if query.query != text {
            query.query = text;
            apply(self, query);
        }
    }

    pub fn poll_browse(&mut self, tx: &mut Tx) -> bool {
        let mut changed = false;
        if let Some(result) = self.browse_ui.facet_request.take() {
            self.browse_ui.facets = Some(result);
            changed = true;
        }
        if let Some(result) = self.browse_ui.count.request.take() {
            self.browse_ui.count.result = Some(result);
            changed = true;
        }
        if self
            .browse_ui
            .search_due
            .is_some_and(|due| tx.clock() >= due)
        {
            if self.busy {
                tx.wake_at_key(SEARCH_WAKE, tx.clock() + 0.1);
            } else {
                self.search_browse();
                changed |= self.busy;
            }
        }
        changed
    }
}

fn apply(watch: &mut Watch, mut query: Browse) {
    query.number = 1;
    watch.show_results(query);
}

fn control(
    text: impl Into<String>,
    key: &str,
    theme: &Kit,
    press: impl Fn(&mut Watch) + 'static,
) -> El {
    Button::new(text)
        .variant(ButtonVariant::Outline)
        .control_size(ControlSize::Large)
        .on_press(press)
        .build(theme)
        .key(key)
}

fn select(
    watch: &Watch,
    index: usize,
    key: &str,
    title: &str,
    current: &str,
    options: impl IntoIterator<Item = SelectOption>,
) -> Select {
    Select::options(key, options)
        .label(title)
        .current(Some(current))
        .control_size(ControlSize::Large)
        .open_state(&watch.browse_ui.menus[index], move |watch: &mut Watch| {
            &mut watch.browse_ui.menus[index]
        })
}

pub fn header(
    watch: &Watch,
    browse: &Browse,
    title: &str,
    total: u64,
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    let select_options = |items: &[(&str, &str)]| {
        items
            .iter()
            .map(|&(value, name)| SelectOption::new(value, name))
            .collect::<Vec<_>>()
    };
    let query = browse.clone();
    let library = select(
        watch,
        0,
        "browse-library",
        "المكتبة",
        &query.options.library.to_string(),
        LIBRARIES
            .iter()
            .enumerate()
            .map(|(i, &title)| SelectOption::new(i.to_string(), title)),
    )
    .on_choose(move |watch: &mut Watch, value, _| {
        if let Ok(index) = value.parse() {
            let mut next = query.clone();
            next.options.library = index;
            apply(watch, next);
        }
    })
    .build(theme, overlays);
    let query = browse.clone();
    let shelf = select(
        watch,
        1,
        "browse-watch",
        "حالة المشاهدة",
        query.shelf.key(),
        Shelf::ALL.map(|shelf| {
            SelectOption::new(
                shelf.key(),
                if shelf == Shelf::All {
                    "كل حالات المشاهدة"
                } else {
                    shelf.label()
                },
            )
        }),
    )
    .on_choose(move |watch: &mut Watch, value, _| {
        if let Some(shelf) = Shelf::ALL.into_iter().find(|shelf| shelf.key() == value) {
            let mut next = query.clone();
            next.shelf = shelf;
            for key in ["watchStates", "favoriteStates"] {
                next.options.filters.selections.remove(key);
            }
            apply(watch, next);
        }
    })
    .build(theme, overlays);
    let query = browse.clone();
    let sort = select(
        watch,
        2,
        "browse-sort",
        "ترتيب النتائج",
        query.sort.unwrap_or(query.default_sort()),
        select_options(&SORTS),
    )
    .on_choose(move |watch: &mut Watch, value, _| {
        if let Some(&(sort, _)) = SORTS.iter().find(|&&(id, _)| id == value) {
            apply(
                watch,
                Browse {
                    sort: Some(sort),
                    ..query.clone()
                },
            );
        }
    })
    .build(theme, overlays);
    let query = browse.clone();
    let group = select(
        watch,
        3,
        "browse-group",
        "تجميع النتائج",
        query.options.group.unwrap_or("none"),
        select_options(&GROUPS),
    )
    .on_choose(move |watch: &mut Watch, value, _| {
        if let Some(&(group, _)) = GROUPS.iter().find(|&&(id, _)| id == value) {
            if matches!(group, "planet" | "genre" | "country" | "studio")
                && watch.browse_ui.facets.is_none()
                && !watch.browse_ui.facet_request.is_busy()
            {
                watch.load_browse_facets();
            }
            let mut next = query.clone();
            next.options.group = Some(group);
            apply(watch, next);
        }
    })
    .build(theme, overlays);
    let query = browse.clone();
    let mode = SegmentedControl::new(
        &["الأعمال", "الإصدارات"],
        Some(usize::from(query.installments())),
    )
    .fit()
    .key("browse-mode")
    .segment_key(0, "browse-works")
    .segment_key(1, "browse-installments")
    .on_pick(move |watch: &mut Watch, index, _| {
        let mut next = query.clone();
        next.options.installments = Some(index == 1);
        apply(watch, next);
    })
    .build(theme);
    let query = browse.clone();
    let count = query.options.filters.count()
        + usize::from(query.include_hidden || query.options.private_only);
    let filters = control(
        if count == 0 {
            "تصفية النتائج".into()
        } else {
            format!("تصفية النتائج · {count}")
        },
        "browse-filters",
        theme,
        move |watch| {
            if watch.busy {
                return;
            }
            watch.browse_ui.draft = Draft::from_browse(&query);
            watch.browse_ui.count.result = Some(Ok(total));
            if watch.browse_ui.facets.is_none() && !watch.browse_ui.facet_request.is_busy() {
                watch.load_browse_facets();
            }
            drop(watch.browse_ui.filter_sheet.open());
        },
    );
    let display = control("خيارات العرض", "browse-display", theme, |watch| {
        drop(watch.browse_ui.display_sheet.open());
    });
    let search = TextInput::new(&watch.search)
        .label("ابحث في النتائج")
        .placeholder("ابحث في النتائج…")
        .dir(Direction::Auto)
        .leading_icon(&icons::MAGNIFYING_GLASS)
        .on_edit(|watch: &mut Watch| &mut watch.search)
        .on_submit(|watch: &mut Watch, _| {
            if !watch.busy {
                watch.search_browse();
            }
        })
        .on_change(|watch: &mut Watch, tx| {
            let due = tx.clock() + 0.28;
            watch.browse_ui.search_due = Some(due);
            tx.wake_at_key(SEARCH_WAKE, due);
        })
        .build(theme)
        .key("catalog-search")
        .w(width.min(350.0));
    col()
        .w_full()
        .gap(14.0)
        .child(
            row()
                .w_full()
                .gap(8.0)
                .center_y()
                .justify_between()
                .flex_wrap()
                .child(
                    row()
                        .gap(8.0)
                        .center_y()
                        .child(heading(title, theme).key(
                            if matches!(watch.destination, Some(Destination::Search(_)))
                                || !browse.query.is_empty()
                            {
                                "search-results"
                            } else {
                                "browse-heading"
                            },
                        ))
                        .child(
                            Badge::new(format!(
                                "{total} {}",
                                if browse.installments() {
                                    "إصدار"
                                } else {
                                    "عمل"
                                }
                            ))
                            .build(theme),
                        ),
                )
                .child(search)
                .children((browse.options.library != 0).then(|| {
                    let index = browse.options.library;
                    let movie = (3..=5).contains(&index);
                    let mut resume = browse.clone();
                    let viewing = resume.shelf != Shelf::InProgress;
                    resume.shelf = if viewing {
                        Shelf::InProgress
                    } else {
                        Shelf::All
                    };
                    resume.number = 1;
                    row()
                        .gap(6.0)
                        .flex_wrap()
                        .child(
                            nahhas_ui::button(
                                if !viewing {
                                    "كل الأعمال"
                                } else if movie {
                                    "أكمل الفيلم"
                                } else {
                                    "تابع مشاهدتك"
                                },
                                theme,
                                move |w: &mut Watch| w.show_results(resume.clone()),
                            )
                            .key("library-continue"),
                        )
                        .child(
                            nahhas_ui::button(
                                if movie {
                                    "أحدث الأفلام"
                                } else {
                                    "أحدث الحلقات"
                                },
                                theme,
                                move |w: &mut Watch| {
                                    w.follow(Destination::Episodes(crate::catalog::EpisodeQuery {
                                        library: SCOPES[index],
                                        kind: if movie { "movies" } else { "episodes" },
                                        ..Default::default()
                                    }));
                                },
                            )
                            .key("library-episodes"),
                        )
                })),
        )
        .child(
            row()
                .w_full()
                .gap(8.0)
                .center_y()
                .justify_between()
                .flex_wrap()
                .child(
                    row()
                        .min_w(0.0)
                        .shrink()
                        .gap(6.0)
                        .flex_wrap()
                        .children([library, shelf, sort, group]),
                )
                .child(
                    row()
                        .min_w(0.0)
                        .shrink()
                        .gap(6.0)
                        .flex_wrap()
                        .children([filters, display, mode]),
                ),
        )
}

pub fn results(watch: &Watch, query: &Browse, page: &CatalogPage, width: f32, theme: &Kit) -> El {
    let settings = watch.browse_ui.display;
    let display = settings.cards();
    let min_width = match (settings.art, settings.small) {
        (Art::Poster, false) => 174.0,
        (Art::Poster, true) => 125.0,
        (_, false) => 250.0,
        (_, true) => 180.0,
    };
    let limit = match (settings.art, settings.small) {
        (Art::Poster, false) => 6,
        (Art::Poster, true) => 9,
        (_, false) => 5,
        (_, true) => 7,
    };
    let columns = (((width + 12.0) / (min_width + 12.0)) as usize).clamp(1, limit);
    let groups = page.items.chunk_by(|a, b| a.group_key == b.group_key);
    col().w_full().gap(16.0).children(groups.map(|entries| {
        let group = entries[0].group_key.as_deref().filter(|key| *key != "all");
        let mut body = col().w_full().gap(9.0);
        if query.options.group.is_some_and(|id| id != "none") {
            body = body.child(
                label(group_label(watch, query, group), theme)
                    .font(theme.ty.body_medium)
                    .role("heading"),
            );
        }
        let cards = entries
            .iter()
            .map(|entry| Card::browse(entry, settings.art, settings.release, group));
        body.child(if settings.art == Art::Table {
            col()
                .w_full()
                .gap(4.0)
                .children(cards.map(|card| card.browse_row(watch, display, theme)))
        } else {
            cards::grid_with(cards, columns, width, display, watch, theme)
        })
    }))
}

fn group_label(watch: &Watch, browse: &Browse, key: Option<&str>) -> String {
    let Some(key) = key.filter(|key| !matches!(*key, "__none__" | "unknown")) else {
        return "غير معروف".into();
    };
    let facet = match browse.options.group {
        Some("planet") => "planets",
        Some("genre") => "genres",
        Some("country") => "countries",
        Some("studio") => "studios",
        Some("format") => "formats",
        Some("audience") => "audiences",
        Some("status") => "releaseStatuses",
        Some("watchState") => "watchStates",
        _ => return key.into(),
    };
    let option = watch
        .browse_ui
        .facets
        .as_ref()
        .and_then(|facets| facets.as_ref().ok())
        .and_then(|facets| facets.groups.iter().find(|group| group.key == facet))
        .and_then(|group| group.options.iter().find(|option| option.value == key));
    let fallback = if facet == "studios" {
        "غير معروف"
    } else {
        key
    };
    option_label(facet, key, option.map_or(fallback, |option| &option.label)).into()
}

fn option_label<'a>(facet: &str, key: &str, label: &'a str) -> &'a str {
    match (facet, key) {
        ("formats", "animated") => "رسوم متحركة",
        ("formats", "live-action") => "تمثيل حي",
        ("kinds", "animated-series") => "مسلسل رسوم متحركة",
        ("kinds", "animated-movie") => "فيلم رسوم متحركة",
        ("kinds", "live-action-series") => "مسلسل تمثيل حي",
        ("kinds", "live-action-movie") => "فيلم تمثيل حي",
        ("audiences", "general") => "للجميع",
        ("audiences", "teen") => "لليافعين",
        ("audiences", "young-adult") => "للشباب",
        ("audiences", "adult") => "للبالغين",
        ("releaseStatuses", "announced") => "مُعلن",
        ("releaseStatuses", "airing" | "ongoing") => "يُعرض",
        ("releaseStatuses", "completed") => "مكتمل",
        ("releaseStatuses", "unknown") => "غير معروف",
        ("releaseStates", "released") => "صدر",
        ("releaseStates", "unreleased") => "لم يصدر بعد",
        ("watchStates", "watched") => "شاهدتها",
        ("watchStates", "unwatched") => "لم أشاهدها",
        ("watchStates", "in-progress") => "قيد المشاهدة",
        ("favoriteStates", "favorite") => "في المفضلة",
        ("favoriteStates", "other") => "خارج المفضلة",
        (_, _) => label,
    }
}

pub fn overlays(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    let state = &watch.browse_ui;
    let (width, height) = cx.window_size();
    if state.display_sheet.is_open() {
        let display = state.display;
        let layout = [Art::Poster, Art::Banner, Art::Logo, Art::Table];
        let modes = SegmentedControl::new(
            &["ملصقات", "لافتات", "شعارات", "جدول"],
            layout.iter().position(|&art| art == display.art),
        )
        .key("browse-layout")
        .width(None)
        .segment_key(3, "browse-table")
        .on_pick(move |watch: &mut Watch, index, _| watch.browse_ui.display.art = layout[index])
        .build(theme);
        let sizes = SegmentedControl::new(&["صغير", "كبير"], Some(usize::from(!display.small)))
            .fit()
            .key("browse-card-size")
            .on_pick(|watch: &mut Watch, index, _| watch.browse_ui.display.small = index == 0)
            .build(theme);
        type DisplaySwitch = (&'static str, &'static str, bool, fn(&mut Appearance));
        let options: [DisplaySwitch; 5] = [
            ("titles", "العناوين", display.titles, |display| {
                display.titles = !display.titles
            }),
            ("score", "التقييم", !display.hide_score, |display| {
                display.hide_score = !display.hide_score
            }),
            (
                "release",
                "حالة الإصدار",
                display.release,
                |display| display.release = !display.release,
            ),
            (
                "watch",
                "حالة المشاهدة",
                !display.hide_watch,
                |display| display.hide_watch = !display.hide_watch,
            ),
            (
                "metadata",
                "السنة ومعلومات العمل",
                display.metadata,
                |display| display.metadata = !display.metadata,
            ),
        ];
        let body =
            col()
                .w_full()
                .gap(12.0)
                .child(panel("التخطيط", theme).child(modes).children(
                    (display.art != Art::Table).then(|| {
                        row()
                            .w_full()
                            .center_y()
                            .justify_between()
                            .gap(8.0)
                            .child(label("حجم البطاقات", theme))
                            .child(sizes)
                    }),
                ))
                .child(
                    panel("معلومات البطاقة", theme).children(options.into_iter().map(
                        |(key, name, checked, toggle)| {
                            row()
                                .w_full()
                                .center_y()
                                .justify_between()
                                .py(3.0)
                                .child(label(name, theme).a11y_hidden())
                                .child(
                                    Switch::new(checked)
                                        .label(name)
                                        .hide_label()
                                        .key(format!("browse-show-{key}"))
                                        .on_toggle(move |watch: &mut Watch| {
                                            toggle(&mut watch.browse_ui.display)
                                        })
                                        .build(theme),
                                )
                        },
                    )),
                );
        Sheet::new("browse-display-sheet", &state.display_sheet)
            .bind(|watch: &mut Watch| &mut watch.browse_ui.display_sheet)
            .title("خيارات العرض")
            .close_button(true)
            .close_label("إغلاق خيارات العرض")
            .focus_return("browse-display")
            .desktop_presentation(SheetDesktopPresentation::Dialog)
            .dialog_width(440.0)
            .child(dialog_body(body, width, height, 110.0))
            .footer(control(
                "استعادة الافتراضي",
                "browse-display-reset",
                theme,
                |watch| watch.browse_ui.display = Appearance::default(),
            ))
            .build(theme, cx, overlays);
    }
    if state.filter_sheet.is_open() {
        let mut menus = Vec::new();
        let body = filter_body(watch, theme, &mut menus);
        let count = match &state.count.result {
            Some(Ok(total)) => format!("{total} نتيجة مطابقة"),
            Some(Err(_)) => "تعذّرت معاينة العدد".into(),
            None if state.count.request.is_busy() => "جارٍ حساب النتائج…".into(),
            None => "راجع قيم التصفية".into(),
        };
        Sheet::new("browse-filter-sheet", &state.filter_sheet)
            .bind(|watch: &mut Watch| &mut watch.browse_ui.filter_sheet)
            .title("تصفية النتائج")
            .close_button(true)
            .close_label("إغلاق التصفية")
            .focus_return("browse-filters")
            .desktop_presentation(SheetDesktopPresentation::Dialog)
            .dialog_width(720.0)
            .child(dialog_body(body, width, height, 155.0))
            .footer(
                col().w_full().gap(6.0)
                    .children(state.draft.error.map(|error| muted(error, theme).role("alert")))
                    .child(row().w_full().gap(8.0).center_y().justify_between().flex_wrap()
                        .child(muted(count, theme).role("status").key("browse-filter-count"))
                        .child(row().gap(6.0).child(control(
                            "إعادة ضبط", "browse-filters-reset", theme, |watch| {
                                let tab = watch.browse_ui.draft.tab;
                                watch.browse_ui.draft = Draft::from_browse(&Browse::default());
                                watch.browse_ui.draft.tab = tab;
                                watch.preview_filters();
                            },
                        ))
                        .child(Button::new("عرض النتائج").variant(ButtonVariant::Contrast)
                            .control_size(ControlSize::Large)
                            .on_press(|watch: &mut Watch| {
                                let query = watch.destination.as_ref().and_then(Destination::results).cloned()
                                    .and_then(|query| watch.browse_ui.draft.query(query));
                                if let Some(query) = query { apply(watch, query); }
                                else { watch.browse_ui.draft.error = Some("أدخل سنوات صحيحة وتقييمات من ٠ إلى ١٠، ورتّب الحد الأدنى قبل الأعلى."); }
                            }).build(theme).key("browse-apply")))),
            )
            .build(theme, cx, overlays);
        overlays.extend(menus);
    }
}

fn panel(title: &str, theme: &Kit) -> El {
    col()
        .w_full()
        .padding(10.0)
        .gap(8.0)
        .radius(theme.radius.md)
        .fill(theme.c.layer_02)
        .border(1.0, theme.c.border_muted)
        .child(
            label(title, theme)
                .font(theme.ty.body_medium)
                .role("heading"),
        )
}

fn dialog_body(body: El, width: f32, height: f32, chrome: f32) -> El {
    if width >= crate::navigation::COMPACT_BREAKPOINT {
        body.max_h((height - chrome).max(120.0))
            .scroll(ScrollSpec::default())
    } else {
        body
    }
}

fn filter_body(watch: &Watch, theme: &Kit, overlays: &mut Vec<El>) -> El {
    let state = &watch.browse_ui;
    let draft = &state.draft;
    let selected = draft
        .filters
        .selections
        .values()
        .map(|selection| selection.include.len() + selection.exclude.len())
        .sum::<usize>();
    let chosen = format!("المختارة · {selected}");
    let tabs = SegmentedControl::new(&["الفئات", "السنة والتقييم", &chosen], Some(draft.tab))
        .key("browse-filter-tabs")
        .width(None)
        .segment_key(1, "browse-filter-ranges")
        .segment_key(2, "browse-filter-selected")
        .on_pick(|watch: &mut Watch, index, _| watch.browse_ui.draft.tab = index)
        .build(theme);
    let mut body = col().w_full().gap(12.0).child(tabs);
    if draft.tab == 2 {
        return body.child(selected_filters(watch, theme));
    }
    if draft.tab == 1 {
        return body.child(range_filters(watch, theme));
    }
    let mut scope = row()
        .w_full()
        .gap(8.0)
        .center_y()
        .justify_between()
        .flex_wrap();
    if watch
        .session
        .as_ref()
        .is_some_and(|session| session.user.is_admin)
    {
        scope = scope.child(
            select(
                watch,
                4,
                "browse-privacy",
                "ظهور الأعمال",
                draft.privacy,
                [
                    ("public", "الأعمال الظاهرة"),
                    ("all", "العامة والخاصة"),
                    ("private", "الخاصة فقط"),
                ]
                .map(|(id, label)| SelectOption::new(id, label)),
            )
            .on_choose(|watch: &mut Watch, id, _| {
                watch.browse_ui.draft.privacy = match id {
                    "all" => "all",
                    "private" => "private",
                    _ => "public",
                };
                watch.preview_filters();
            })
            .build(theme, overlays),
        );
    }
    body = body.child(
        scope.child(
            Switch::new(draft.filters.artwork)
                .key("browse-artwork-filter")
                .label("تتوفر لافتة وشعار")
                .on_toggle(|watch: &mut Watch| {
                    watch.browse_ui.draft.filters.artwork = !watch.browse_ui.draft.filters.artwork;
                    watch.preview_filters();
                })
                .build(theme),
        ),
    );
    match state.facets.as_ref() {
        Some(Ok(facets)) if !facets.groups.is_empty() => {
            let group = facets
                .groups
                .iter()
                .find(|group| group.key == draft.facet)
                .unwrap_or(&facets.groups[0]);
            let category = select(
                watch,
                5,
                "browse-facet",
                "فئة التصفية",
                &group.key,
                facets
                    .groups
                    .iter()
                    .map(|group| SelectOption::new(&group.key, &group.label)),
            )
            .on_choose(|watch: &mut Watch, id, _| {
                let draft = &mut watch.browse_ui.draft;
                draft.facet = id.into();
                draft.find = TextEdit::default();
                draft.limit = 20;
            })
            .build(theme, overlays);
            let find = TextInput::new(&draft.find)
                .label("ابحث في جميع الفئات")
                .placeholder("ابحث في جميع الفئات…")
                .dir(Direction::Auto)
                .leading_icon(&icons::MAGNIFYING_GLASS)
                .on_edit(|watch: &mut Watch| &mut watch.browse_ui.draft.find)
                .on_change(|watch: &mut Watch, _| watch.browse_ui.draft.limit = 20)
                .build(theme)
                .key("browse-facet-search")
                .grow(1.0)
                .min_w(90.0);
            body = body.child(
                row()
                    .w_full()
                    .gap(8.0)
                    .center_y()
                    .child(category)
                    .child(find),
            );
            body = body.child(muted("اضغط للتضمين، ثم للاستبعاد، ثم لإلغاء الاختيار.", theme));
            let text = draft.find.text.trim().to_lowercase();
            let mut remaining = draft.limit;
            let mut total = 0;
            for category in facets
                .groups
                .iter()
                .filter(|category| !text.is_empty() || category.key == group.key)
            {
                let matches: Vec<_> = category
                    .options
                    .iter()
                    .filter(|entry| {
                        text.is_empty()
                            || category.label.to_lowercase().contains(&text)
                            || option_label(&category.key, &entry.value, &entry.label)
                                .to_lowercase()
                                .contains(&text)
                            || entry
                                .search_terms
                                .iter()
                                .any(|term| term.to_lowercase().contains(&text))
                    })
                    .collect();
                total += matches.len();
                let visible = remaining.min(matches.len());
                remaining -= visible;
                if visible != 0 {
                    body = body.child(
                        panel(&category.label, theme)
                            .key(format!("browse-facet-panel-{}", category.key))
                            .child(row().w_full().gap(6.0).flex_wrap().children(
                                matches.into_iter().take(visible).map(|entry| {
                                    filter_chip(
                                        draft,
                                        &category.key,
                                        &entry.value,
                                        &entry.label,
                                        Some(entry.count),
                                        theme,
                                    )
                                }),
                            )),
                    );
                }
            }
            if total > draft.limit {
                body = body.child(control(
                    "عرض المزيد",
                    "browse-more-facets",
                    theme,
                    |watch| watch.browse_ui.draft.limit += 20,
                ));
            } else if total == 0 {
                body = body.child(muted("لا توجد خيارات مطابقة.", theme));
            }
        }
        Some(Ok(_)) => body = body.child(muted("لا توجد خيارات تصفية في المكتبة.", theme)),
        Some(Err(_)) => {
            body = body.child(control(
                "تعذّر تحميل الخيارات · أعد المحاولة",
                "browse-facets-retry",
                theme,
                Watch::load_browse_facets,
            ))
        }
        None => body = body.child(muted("جارٍ تحميل خيارات التصفية…", theme)),
    }
    body
}

#[derive(Clone, Copy, PartialEq)]
enum Chip {
    Neutral,
    Include,
    Exclude,
}

fn filter_chip(
    draft: &Draft,
    key: &str,
    value: &str,
    name: &str,
    count: Option<u64>,
    theme: &Kit,
) -> El {
    let state = draft
        .filters
        .selections
        .get(key)
        .map_or(Chip::Neutral, |selection| {
            if selection.include.iter().any(|item| item == value) {
                Chip::Include
            } else if selection.exclude.iter().any(|item| item == value) {
                Chip::Exclude
            } else {
                Chip::Neutral
            }
        });
    let name = option_label(key, value, name);
    let (glyph, help, variant) = match state {
        Chip::Neutral => ("+", "تضمين", ButtonVariant::Outline),
        Chip::Include => ("✓", "مضمّن؛ اضغط للاستبعاد", ButtonVariant::Contrast),
        Chip::Exclude => ("−", "مستبعد؛ اضغط لإزالة الاختيار", ButtonVariant::Danger),
    };
    let key = key.to_owned();
    let value = value.to_owned();
    let id = format!("browse-option-{key}-{value}");
    let text = count.map_or_else(
        || format!("{glyph} {name}"),
        |count| format!("{glyph} {name} · {count}"),
    );
    let selected_view = draft.tab == 2;
    Button::new(text)
        .variant(variant)
        .control_size(ControlSize::Large)
        .on_press(move |watch: &mut Watch| {
            let filters = &mut watch.browse_ui.draft.filters.selections;
            let selection = filters.entry(key.clone()).or_default();
            selection.include.retain(|chosen| chosen != &value);
            selection.exclude.retain(|chosen| chosen != &value);
            if !selected_view {
                let next = match state {
                    Chip::Neutral => Some(&mut selection.include),
                    Chip::Include => Some(&mut selection.exclude),
                    Chip::Exclude => None,
                };
                if let Some(next) = next.filter(|next| next.len() < 32) {
                    next.push(value.clone());
                }
            }
            if selection.include.is_empty() && selection.exclude.is_empty() {
                filters.remove(&key);
            }
            watch.preview_filters();
        })
        .build(theme)
        .a11y_selected(state != Chip::Neutral)
        .radius(12.0)
        .key(id)
        .label(format!(
            "{name}؛ {}",
            if selected_view {
                "إزالة الاختيار"
            } else {
                help
            }
        ))
}

fn selected_filters(watch: &Watch, theme: &Kit) -> El {
    let state = &watch.browse_ui;
    if state.draft.filters.selections.is_empty() {
        return panel("الفئات المختارة", theme).child(muted("لم تختر أي فئات بعد.", theme));
    }
    let groups = state
        .facets
        .as_ref()
        .and_then(|result| result.as_ref().ok());
    col()
        .w_full()
        .gap(8.0)
        .child(muted("اضغط على خيار لإزالته.", theme))
        .children(
            state
                .draft
                .filters
                .selections
                .iter()
                .map(|(key, selection)| {
                    let group = groups
                        .and_then(|facets| facets.groups.iter().find(|group| group.key == *key));
                    panel(group.map_or(key.as_str(), |group| &group.label), theme).child(
                        row().w_full().gap(6.0).flex_wrap().children(
                            selection
                                .include
                                .iter()
                                .chain(&selection.exclude)
                                .map(|value| {
                                    let name = group
                                        .and_then(|group| {
                                            group
                                                .options
                                                .iter()
                                                .find(|option| option.value == *value)
                                        })
                                        .map_or(value.as_str(), |option| &option.label);
                                    filter_chip(&state.draft, key, value, name, None, theme)
                                }),
                        ),
                    )
                }),
        )
}

fn range_filters(watch: &Watch, theme: &Kit) -> El {
    let draft = &watch.browse_ui.draft;
    let input = |index: usize, title: &str| {
        col().gap(3.0).w(124.0).child(muted(title, theme)).child(
            TextInput::new(&draft.fields[index])
                .label(title)
                .placeholder("—")
                .dir(Direction::Ltr)
                .on_edit(move |watch: &mut Watch| &mut watch.browse_ui.draft.fields[index])
                .on_change(|watch: &mut Watch, _| watch.preview_filters())
                .build(theme)
                .key(format!("browse-range-{index}"))
                .w_full(),
        )
    };
    let filters = draft.validated().unwrap_or_else(|| draft.filters.clone());
    let range = RangeSlider::new(
        "نطاق التقييم",
        filters.minimum as f32,
        filters.maximum.unwrap_or(10) as f32,
    )
    .range(0.0..=10.0)
    .step(1.0)
    .hide_label()
    .width(230.0)
    .on_change(|watch: &mut Watch, handle, value, done| {
        let index = match handle {
            RangeHandle::Low => 2,
            RangeHandle::High => 3,
        };
        let value = value.round() as u32;
        let default = if index == 2 { 0 } else { 10 };
        watch.browse_ui.draft.fields[index] = TextEdit::new(if value == default {
            String::new()
        } else {
            value.to_string()
        });
        if done {
            watch.preview_filters();
        }
    })
    .build(theme);
    col()
        .w_full()
        .gap(8.0)
        .child(
            panel("سنة الإصدار", theme).child(
                row()
                    .gap(8.0)
                    .flex_wrap()
                    .children([input(0, "من سنة"), input(1, "إلى سنة")]),
            ),
        )
        .child(
            panel("التقييم العام", theme)
                .child(
                    row()
                        .gap(8.0)
                        .flex_wrap()
                        .children([input(2, "أدنى تقييم"), input(3, "أعلى تقييم")]),
                )
                .child(range),
        )
        .child(
            panel("الحد الأدنى لمعايير التقييم", theme).child(
                row().w_full().gap(8.0).flex_wrap().children(
                    CRITERIA
                        .iter()
                        .enumerate()
                        .map(|(index, &(_, title))| input(index + 4, title)),
                ),
            ),
        )
}
