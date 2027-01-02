//! Shared layout for episode and entity directories.

use std::collections::BTreeSet;

use nahhas_ui::{button, heading, label, muted};
use rune::{Direction, El, Latest, TextEdit, Tx, WakeKey, col, el, row};
use rune_kit::{
    Badge, ControlSize, Kit, SegmentedControl, Select, SelectOption, SelectState, TextInput,
};

use crate::{
    Watch,
    cards::{
        self, Card, Display,
        episode::{self, EpisodeCard, Options},
    },
    catalog::{Browse, Destination, Entity, EntityKind, EpisodeQuery, EpisodeResults, Page, Shelf},
    connection::CheckError,
    home_data::Planet,
};

const DIRECTORY_BATCH: usize = 24;
const EPISODE_SEARCH_WAKE: WakeKey = WakeKey::new(1);
const WATCH: [(&str, &str); 4] = [
    ("all", "الكل"),
    ("following", "متابعتي"),
    ("unwatched", "غير مشاهد"),
    ("watched", "مشاهد"),
];
const VISIBILITY: [(&str, &str); 3] = [
    ("public", "الظاهرة"),
    ("private", "المخفية"),
    ("all", "كل الأعمال"),
];

#[derive(Default)]
pub struct Directories {
    people: DirectoryOptions,
    studios: DirectoryOptions,
    menus: [SelectState; 5],
    visibility_menu: SelectState,
}

impl Directories {
    fn options(&self, kind: EntityKind) -> &DirectoryOptions {
        match kind {
            EntityKind::Person => &self.people,
            EntityKind::Studio => &self.studios,
        }
    }

    fn options_mut(&mut self, kind: EntityKind) -> &mut DirectoryOptions {
        match kind {
            EntityKind::Person => &mut self.people,
            EntityKind::Studio => &mut self.studios,
        }
    }

    pub fn close_menus(&mut self) {
        for menu in &mut self.menus {
            menu.close();
        }
        self.visibility_menu.close();
    }

    pub fn reset(&mut self, kind: EntityKind) {
        *self.options_mut(kind) = DirectoryOptions::default();
    }
}

struct DirectoryOptions {
    search: TextEdit,
    role: String,
    language: String,
    image: String,
    sort: String,
    shape: String,
    limit: usize,
}

impl Default for DirectoryOptions {
    fn default() -> Self {
        Self {
            search: TextEdit::default(),
            role: String::new(),
            language: String::new(),
            image: "all".into(),
            sort: "works".into(),
            shape: "square".into(),
            limit: DIRECTORY_BATCH,
        }
    }
}

#[derive(Default)]
pub struct EpisodeFeed {
    next: Latest<Result<EpisodeResults, CheckError>>,
    error: Option<CheckError>,
    search_due: Option<f64>,
    visibility_menu: SelectState,
}

impl EpisodeFeed {
    pub fn clear(&mut self) {
        self.next.cancel();
        self.error = None;
        self.search_due = None;
        self.visibility_menu.close();
    }

    pub fn set_waker(&self, waker: rune::Waker) {
        self.next.set_waker(waker);
    }
}

impl Watch {
    fn more_episodes(&mut self) {
        let (Some(Destination::Episodes(query)), Some(Page::Episodes(results)), Some(session)) =
            (&self.destination, &self.page, self.session.as_ref())
        else {
            return;
        };
        if self.busy || self.episode_feed.next.is_busy() || !results.has_more() {
            return;
        }
        let mut query = query.clone();
        query.page = results.page + 1;
        self.episode_feed.error = None;
        self.episode_feed
            .next
            .request((query, session.clone()), |(query, session)| {
                query.load(&session)
            });
    }

    pub fn poll_episodes(&mut self, tx: &mut Tx) -> bool {
        if self
            .episode_feed
            .search_due
            .is_some_and(|due| tx.clock() >= due)
        {
            if self.busy {
                tx.wake_at_key(EPISODE_SEARCH_WAKE, tx.clock() + 0.1);
            } else {
                self.episode_feed.search_due = None;
                episode_filter(self, |_| {});
                if self.busy {
                    return true;
                }
            }
        }
        let Some(result) = self.episode_feed.next.take() else {
            return false;
        };
        match result {
            Ok(batch) => {
                if let Some(Page::Episodes(results)) = &mut self.page {
                    results.append(batch);
                }
            }
            Err(error @ (CheckError::SessionExpired | CheckError::IdentityChanged)) => {
                self.session = None;
                self.clear_viewer();
                if error == CheckError::IdentityChanged {
                    self.server_info = None;
                }
                self.error = Some(error);
            }
            Err(error) => self.episode_feed.error = Some(error),
        }
        true
    }
}

fn search(edit: &TextEdit, placeholder: &str, busy: bool) -> TextInput {
    TextInput::new(edit)
        .label(placeholder)
        .placeholder(placeholder)
        .dir(Direction::Auto)
        .disabled(busy)
        .leading_icon(&nahhas_ui::icons::MAGNIFYING_GLASS)
}

fn page(key: &str, title: &str, count: String, search: El, width: f32, theme: &Kit) -> El {
    let heading = row()
        .gap(10.0)
        .center_y()
        .child(heading(title, theme))
        .child(Badge::new(count).build(theme));
    let header = if width < 580.0 {
        col()
            .gap(10.0)
            .w_full()
            .child(heading)
            .child(search.w_full())
    } else {
        row()
            .gap(18.0)
            .w_full()
            .center_y()
            .justify_between()
            .child(heading)
            .child(search.w((width * 0.30).clamp(250.0, 370.0)))
    };
    col().key(key).w_full().gap(16.0).child(header)
}

fn toolbar(filters: impl IntoIterator<Item = El>, controls: impl IntoIterator<Item = El>) -> El {
    let group = || row().min_w(0.0).shrink().flex_wrap().gap(8.0).center_y();
    row()
        .w_full()
        .gap(8.0)
        .flex_wrap()
        .justify_between()
        .child(group().children(filters))
        .child(group().children(controls))
}

fn segment<const N: usize>(
    key: &str,
    label: &str,
    choices: [(&'static str, &'static str); N],
    selected: &str,
    theme: &Kit,
    choose: impl Fn(&mut Watch, &'static str) + Clone + 'static,
) -> El {
    let mut control = SegmentedControl::new(
        &choices.map(|(_, label)| label),
        choices.iter().position(|(value, _)| *value == selected),
    )
    .key(key)
    .label(label)
    .fit();
    for (index, (value, _)) in choices.iter().enumerate() {
        control = control.segment_key(index, format!("{key}-{value}"));
    }
    control
        .on_pick(move |watch, index, _| choose(watch, choices[index].0))
        .build(theme)
}

fn episode_filter(watch: &mut Watch, edit: impl FnOnce(&mut EpisodeQuery)) {
    let Some(Destination::Episodes(query)) = &watch.destination else {
        return;
    };
    let mut next = query.clone();
    next.text = watch.episode_search.text.trim().chars().take(200).collect();
    next.page = 1;
    edit(&mut next);
    if next != *query {
        watch.load(Destination::Episodes(next));
    }
}

pub fn episodes(
    watch: &Watch,
    results: &EpisodeResults,
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    let Some(Destination::Episodes(query)) = &watch.destination else {
        return col();
    };
    let movies = query.is_movies();
    let search = search(
        &watch.episode_search,
        if movies {
            "اسم الفيلم أو العمل…"
        } else {
            "اسم الحلقة أو العمل…"
        },
        watch.busy,
    )
    .on_edit(|watch: &mut Watch| &mut watch.episode_search)
    .on_submit(|watch, _| episode_filter(watch, |_| {}))
    .on_change(|watch: &mut Watch, tx| {
        let due = tx.clock() + 0.28;
        watch.episode_feed.search_due = Some(due);
        tx.wake_at_key(EPISODE_SEARCH_WAKE, due);
    })
    .build(theme)
    .key("episodes-search");
    let filters = [segment(
        "episode-watch",
        "حالة المشاهدة",
        WATCH,
        query.watch,
        theme,
        |watch, value| episode_filter(watch, |query| query.watch = value),
    )];
    let mut controls = Vec::new();
    if query.library != "all"
        && let Some(title) = crate::browse::scope_title(query.library)
    {
        controls.push(
            button(&format!("{title} ×"), theme, |w: &mut Watch| {
                episode_filter(w, |q| q.library = "all")
            })
            .key("clear-library-scope"),
        );
    }
    if watch
        .session
        .as_ref()
        .is_some_and(|session| session.user.is_admin)
    {
        controls.push(
            visibility("episode-visibility", query.visibility, VISIBILITY)
                .open_state(&watch.episode_feed.visibility_menu, |watch: &mut Watch| {
                    &mut watch.episode_feed.visibility_menu
                })
                .on_choose(|watch: &mut Watch, value, _| {
                    if let Some(&(id, _)) = VISIBILITY.iter().find(|(id, _)| *id == value) {
                        episode_filter(watch, |query| query.visibility = id);
                    }
                })
                .build(theme, overlays),
        );
    }
    controls.push(
        button(
            crate::navigation::Section::Calendar.display().1,
            theme,
            |watch: &mut Watch| {
                watch.follow(Destination::Calendar(crate::calendar::Query::for_screen(
                    watch.compact_layout,
                )));
            },
        )
        .key("episodes-calendar"),
    );
    let item = if movies { "فيلم" } else { "حلقة" };
    let status = if results.items.is_empty() {
        muted("لا توجد إصدارات مطابقة.", theme).key("episodes-empty")
    } else if watch.episode_feed.error.is_some() {
        button(
            "تعذّر تحميل المزيد · أعد المحاولة",
            theme,
            Watch::more_episodes,
        )
        .key("episodes-retry-more")
    } else if results.has_more() {
        let loading = watch.episode_feed.next.is_busy();
        let status = muted("تحميل المزيد…", theme)
            .key(format!(
                "episodes-{}-{}",
                if loading { "loading" } else { "more" },
                results.page
            ))
            .h(36.0);
        if loading || watch.busy {
            status
        } else {
            status.on_visible(|watch: &mut Watch, visible, tx| {
                if visible {
                    watch.more_episodes();
                } else {
                    tx.live_only();
                }
            })
        }
    } else {
        muted(format!("{} {item}", results.total), theme)
    };
    page(
        "episodes-page",
        if movies {
            "الأفلام"
        } else {
            "الحلقات"
        },
        format!("{} {item}", results.total),
        search,
        width,
        theme,
    )
    .child(toolbar(filters, controls))
    .child(release_grid(results, query, width, theme))
    .child(
        row()
            .w_full()
            .justify_center()
            .key(format!("episodes-loaded-{}", results.page))
            .child(status),
    )
}

fn release_grid(results: &EpisodeResults, query: &EpisodeQuery, width: f32, theme: &Kit) -> El {
    let (min_width, max_columns, ratio, options) = if query.is_movies() {
        let min_width = if width < 420.0 { 142.0 } else { 164.0 };
        (min_width, 7.0, episode::PORTRAIT, Options::MOVIES)
    } else {
        (264.0, 4.0, episode::LANDSCAPE, Options::FEED)
    };
    let columns = ((width + cards::GAP) / (min_width + cards::GAP))
        .floor()
        .clamp(1.0, max_columns) as usize;
    let tile_width = cards::column_width(width, columns);
    let theme = theme.clone();
    col()
        .key(format!(
            "episodes-results-{}-{}-{}-{}",
            query.kind.key(),
            query.watch,
            query.visibility,
            query.page
        ))
        .w_full()
        .gap(cards::GAP)
        .virtual_rows(
            results.items.len().div_ceil(columns),
            episode::estimated_height(tile_width, ratio),
            |_: &Watch, index| format!("release-row-{index}").into(),
            move |watch: &Watch, index| {
                let Some(Page::Episodes(results)) = &watch.page else {
                    return el();
                };
                row().w_full().gap(cards::GAP).items_start().children(
                    results
                        .items
                        .iter()
                        .skip(index * columns)
                        .take(columns)
                        .map(|item| {
                            EpisodeCard::viewing("catalog-episode", item)
                                .tile(watch, tile_width, options, &theme)
                        }),
                )
            },
        )
}

#[derive(Clone, Copy)]
enum Choice {
    Role,
    Language,
    Image,
    Sort,
    Shape,
}

impl Choice {
    fn value(self, options: &mut DirectoryOptions) -> &mut String {
        match self {
            Self::Role => &mut options.role,
            Self::Language => &mut options.language,
            Self::Image => &mut options.image,
            Self::Sort => &mut options.sort,
            Self::Shape => &mut options.shape,
        }
    }
}

fn choice(
    watch: &Watch,
    kind: EntityKind,
    choice: Choice,
    label: &str,
    selected: &str,
    options: impl IntoIterator<Item = SelectOption>,
) -> Select {
    let index = choice as usize;
    let prefix = if kind == EntityKind::Studio {
        "studio"
    } else {
        "person"
    };
    let suffix = match choice {
        Choice::Role => "role",
        Choice::Language => "language",
        Choice::Image => "image",
        Choice::Sort => "sort",
        Choice::Shape => "shape",
    };
    Select::options(format!("{prefix}-{suffix}"), options)
        .label(label)
        .control_size(ControlSize::Large)
        .current(Some(if selected.is_empty() { "any" } else { selected }))
        .open_state(&watch.directories.menus[index], move |watch: &mut Watch| {
            &mut watch.directories.menus[index]
        })
        .on_choose(move |watch: &mut Watch, id, _| {
            let options = watch.directories.options_mut(kind);
            *choice.value(options) = if id == "any" {
                String::new()
            } else {
                id.into()
            };
            options.limit = DIRECTORY_BATCH;
        })
}

fn options<const N: usize>(items: [(&str, &str); N]) -> [SelectOption; N] {
    items.map(|(id, label)| SelectOption::new(id, label))
}

fn visibility<const N: usize>(key: &str, selected: &str, choices: [(&str, &str); N]) -> Select {
    let icon = if selected == "public" {
        &nahhas_ui::icons::EYE
    } else {
        &nahhas_ui::icons::LOCK
    };
    Select::options(key, options(choices))
        .label("ظهور الأعمال")
        .current(Some(selected))
        .icon(icon)
        .control_size(ControlSize::Regular)
}

#[derive(Default)]
pub struct PlanetMenus {
    sort: SelectState,
    shelf: SelectState,
    privacy: SelectState,
}

pub fn planet_header(
    watch: &Watch,
    planet: &Planet,
    browse: &Browse,
    total: u64,
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    const SORTS: [(&str, &str); 4] = [
        ("year-desc", "الأحدث إصدارًا"),
        ("year-asc", "الأقدم إصدارًا"),
        ("score-desc", "الأعلى تقييمًا"),
        ("title", "حسب العنوان"),
    ];
    let sort = browse.clone();
    let sort = Select::options("planet-sort", options(SORTS))
        .label("ترتيب الأعمال")
        .control_size(ControlSize::Regular)
        .current(Some(sort.sort.unwrap_or("year-desc")))
        .open_state(&watch.planet_menus.sort, |w: &mut Watch| {
            &mut w.planet_menus.sort
        })
        .on_choose(move |w: &mut Watch, value, _| {
            if let Some(&(sort_id, _)) = SORTS.iter().find(|(id, _)| *id == value) {
                w.show_results(Browse {
                    sort: Some(sort_id),
                    number: 1,
                    ..sort.clone()
                });
            }
        })
        .build(theme, overlays);
    let filters = browse.clone();
    let shelf = Select::options(
        "planet-shelf",
        Shelf::ALL.map(|shelf| SelectOption::new(shelf.key(), shelf.label())),
    )
    .label("حالة المشاهدة")
    .control_size(ControlSize::Regular)
    .current(Some(filters.shelf.key()))
    .open_state(&watch.planet_menus.shelf, |w: &mut Watch| {
        &mut w.planet_menus.shelf
    })
    .on_choose(move |w: &mut Watch, value, _| {
        if let Some(shelf) = Shelf::ALL.into_iter().find(|shelf| shelf.key() == value) {
            w.show_results(Browse {
                shelf,
                number: 1,
                ..filters.clone()
            });
        }
    })
    .build(theme, overlays);
    let privacy = watch
        .session
        .as_ref()
        .is_some_and(|s| s.user.is_admin)
        .then(|| {
            let filters = browse.clone();
            visibility(
                "planet-visibility",
                if filters.include_hidden {
                    "all"
                } else {
                    "public"
                },
                [("public", "الأعمال الظاهرة"), ("all", "تشمل المخفية")],
            )
            .open_state(&watch.planet_menus.privacy, |w: &mut Watch| {
                &mut w.planet_menus.privacy
            })
            .on_choose(move |w: &mut Watch, value, _| {
                w.show_results(Browse {
                    include_hidden: value == "all",
                    number: 1,
                    ..filters.clone()
                });
            })
            .build(theme, overlays)
        });
    col()
        .w_full()
        .gap(16.0)
        .child(
            row().child(
                button(
                    "العودة إلى الكواكب",
                    theme,
                    |w: &mut Watch| {
                        if matches!(
                            w.history.last().map(|visit| &visit.destination),
                            Some(Destination::Planets)
                        ) {
                            w.back();
                        } else {
                            w.navigate(Destination::Planets);
                        }
                    },
                )
                .key("planet-back"),
            ),
        )
        .child(
            row()
                .w_full()
                .gap(16.0)
                .center_y()
                .child(cards::planet_emblem(
                    watch,
                    planet,
                    if width < 480.0 { 84.0 } else { 126.0 },
                    theme,
                ))
                .child(
                    col()
                        .grow(1.0)
                        .min_w(0.0)
                        .gap(3.0)
                        .child(heading(&planet.name_ar, theme))
                        .children(
                            planet
                                .description
                                .as_deref()
                                .filter(|value| !value.trim().is_empty())
                                .map(|value| muted(value, theme)),
                        )
                        .child(muted(format!("{} عمل في المكتبة", planet.count), theme)),
                ),
        )
        .child(el().w_full().h(1.0).fill(theme.c.border_muted))
        .child(toolbar(
            [
                label("الأعمال", theme)
                    .font(theme.ty.body_medium)
                    .role("heading"),
                muted(format!("{total} عمل"), theme),
            ],
            [sort, shelf].into_iter().chain(privacy),
        ))
}

pub(crate) fn language_label(language: &str) -> &str {
    match language.split('-').next().unwrap_or(language) {
        "ar" => "العربية",
        "en" => "الإنجليزية",
        "ja" | "jpn" => "اليابانية",
        "ko" => "الكورية",
        "zh" => "الصينية",
        "fr" => "الفرنسية",
        "es" => "الإسبانية",
        "de" => "الألمانية",
        _ => language,
    }
}

fn normalized(text: &str) -> String {
    text.chars()
        .filter_map(|ch| match ch {
            '\u{0640}' | '\u{064b}'..='\u{065f}' | '\u{0670}' => None,
            'أ' | 'إ' | 'آ' | 'ٱ' => Some('ا'),
            _ => Some(ch),
        })
        .flat_map(char::to_lowercase)
        .collect()
}

fn search_tokens(query: &str) -> impl Iterator<Item = &str> {
    query
        .split(|ch: char| !ch.is_alphanumeric())
        .filter(|part| !part.is_empty())
}

fn matches_names<'a>(tokens: &[&str], names: impl IntoIterator<Item = &'a str>) -> bool {
    tokens.is_empty() || {
        let names = names.into_iter().map(normalized).collect::<Vec<_>>();
        tokens
            .iter()
            .all(|token| names.iter().any(|name| name.contains(token)))
    }
}

pub fn sort_entities<T>(entries: &mut [T], by_name: bool, entry: impl Fn(&T) -> &Entity) {
    entries.sort_by_cached_key(|value| {
        let entry = entry(value);
        (
            std::cmp::Reverse(if by_name { 0 } else { entry.count }),
            normalized(&entry.label),
            entry.id,
        )
    });
}

fn matching<'a>(entries: &'a [Entity], options: &DirectoryOptions) -> Vec<&'a Entity> {
    let query = normalized(&options.search.text);
    let tokens = search_tokens(&query).collect::<Vec<_>>();
    let mut matches = entries
        .iter()
        .filter(|entry| {
            if (options.image == "with" && entry.artwork_id.is_none())
                || (options.image == "without" && entry.artwork_id.is_some())
            {
                return false;
            }
            let language_matches = |languages: &[String]| {
                options.language.is_empty() || languages.contains(&options.language)
            };
            let role_matches = if options.role.is_empty() {
                language_matches(&entry.languages)
            } else {
                entry
                    .roles
                    .iter()
                    .any(|role| role.value == options.role && language_matches(&role.languages))
            };
            role_matches
                && matches_names(
                    &tokens,
                    std::iter::once(entry.label.as_str())
                        .chain(entry.search_terms.iter().map(String::as_str)),
                )
        })
        .collect::<Vec<_>>();
    sort_entities(&mut matches, options.sort == "name", |entry| entry);
    matches
}

pub fn directory(
    watch: &Watch,
    kind: EntityKind,
    entries: &[Entity],
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    let include_hidden = matches!(watch.destination, Some(Destination::Directory(_, true)));
    let studio = kind == EntityKind::Studio;
    let settings = watch.directories.options(kind);
    let matches = matching(entries, settings);
    let item = if studio { "استوديو" } else { "صانع" };
    let key = if studio {
        "studios-page"
    } else {
        "people-page"
    };
    let placeholder = if studio {
        "ابحث باسم الاستوديو…"
    } else {
        "ابحث باسم الصانع…"
    };
    let search = search(&settings.search, placeholder, watch.busy)
        .on_edit(move |watch: &mut Watch| &mut watch.directories.options_mut(kind).search)
        .on_change(move |watch: &mut Watch, _| {
            watch.directories.options_mut(kind).limit = DIRECTORY_BATCH;
        })
        .build(theme)
        .key("directory-search");
    let roles = entries
        .iter()
        .flat_map(|entry| &entry.roles)
        .map(|role| (role.label.as_str(), role.value.as_str()))
        .collect::<BTreeSet<_>>();
    let languages = entries
        .iter()
        .flat_map(|entry| &entry.languages)
        .collect::<BTreeSet<_>>();
    let role_options = std::iter::once(SelectOption::new("any", "جميع الأدوار")).chain(
        roles
            .into_iter()
            .map(|(label, id)| SelectOption::new(id, label)),
    );
    let image_options = if studio {
        [
            ("all", "كل الشعارات"),
            ("with", "بشعار"),
            ("without", "بدون شعار"),
        ]
    } else {
        [
            ("all", "كل الصور"),
            ("with", "بصورة"),
            ("without", "بدون صورة"),
        ]
    };
    let mut filters = vec![
        choice(
            watch,
            kind,
            Choice::Role,
            "الدور",
            &settings.role,
            role_options,
        )
        .build(theme, overlays),
    ];
    if !studio && !languages.is_empty() {
        let languages = std::iter::once(SelectOption::new("any", "جميع لغات المساهمة")).chain(
            languages
                .into_iter()
                .map(|code| SelectOption::new(code, language_label(code))),
        );
        filters.push(
            choice(
                watch,
                kind,
                Choice::Language,
                "لغة المساهمة",
                &settings.language,
                languages,
            )
            .build(theme, overlays),
        );
    }
    filters.push(
        choice(
            watch,
            kind,
            Choice::Image,
            "توفر الصورة أو الشعار",
            &settings.image,
            options(image_options),
        )
        .build(theme, overlays),
    );
    let mut controls = vec![
        choice(
            watch,
            kind,
            Choice::Sort,
            "ترتيب النتائج",
            &settings.sort,
            options([("works", "الأكثر أعمالًا"), ("name", "الاسم أبجديًا")]),
        )
        .build(theme, overlays),
    ];
    if studio {
        controls.push(
            choice(
                watch,
                kind,
                Choice::Shape,
                "شكل البطاقات",
                &settings.shape,
                options([("square", "مربّع"), ("wide", "لافتة")]),
            )
            .build(theme, overlays),
        );
    }
    if watch
        .session
        .as_ref()
        .is_some_and(|session| session.user.is_admin)
    {
        controls.push(
            visibility(
                "directory-visibility",
                if include_hidden { "all" } else { "public" },
                [("public", "الظاهرة"), ("all", "تشمل المخفية")],
            )
            .open_state(&watch.directories.visibility_menu, |watch: &mut Watch| {
                &mut watch.directories.visibility_menu
            })
            .on_choose(move |watch: &mut Watch, value, _| {
                let hidden = value == "all";
                if include_hidden != hidden {
                    watch.load(Destination::Directory(kind, hidden));
                }
            })
            .build(theme, overlays),
        );
    }
    if !settings.search.text.is_empty()
        || !settings.role.is_empty()
        || !settings.language.is_empty()
        || settings.image != "all"
    {
        controls.push(
            nahhas_ui::quiet("مسح التصفية")
                .on_press(move |watch: &mut Watch| {
                    let settings = watch.directories.options_mut(kind);
                    settings.search = TextEdit::default();
                    settings.role.clear();
                    settings.language.clear();
                    "all".clone_into(&mut settings.image);
                    settings.limit = DIRECTORY_BATCH;
                })
                .build(theme)
                .key("directory-clear"),
        );
    }
    let minimum_width = if studio && settings.shape == "wide" {
        240.0
    } else {
        185.0
    };
    let columns = ((width + 12.0) / (minimum_width + 12.0)).floor() as usize;
    let columns = columns.clamp(2, 8);
    let shown = settings.limit.min(matches.len());
    let status = if matches.is_empty() {
        muted(
            if studio {
                "لا توجد استوديوهات مطابقة."
            } else {
                "لا توجد أسماء مطابقة."
            },
            theme,
        )
    } else {
        row()
            .w_full()
            .gap(12.0)
            .center_y()
            .justify_center()
            .child(muted(format!("{shown} من {} {item}", matches.len()), theme))
            .children((shown < matches.len()).then(|| {
                button("عرض المزيد", theme, move |watch: &mut Watch| {
                    watch.directories.options_mut(kind).limit += DIRECTORY_BATCH;
                })
                .key("directory-more")
            }))
    };
    page(
        key,
        kind.title(),
        format!("{} {item}", matches.len()),
        search,
        width,
        theme,
    )
    .child(toolbar(filters, controls))
    .child(cards::grid_with(
        matches
            .into_iter()
            .take(shown)
            .map(|entry| Card::directory_entity(kind, entry, include_hidden)),
        columns,
        width,
        Display {
            aspect_ratio: (studio && settings.shape == "wide").then_some(16.0 / 9.0),
            ..Default::default()
        },
        watch,
        theme,
    ))
    .child(status)
}

pub fn planets(watch: &Watch, entries: &[Planet], width: f32, theme: &Kit) -> El {
    let query = normalized(&watch.planet_search.text);
    let tokens = search_tokens(&query).collect::<Vec<_>>();
    let mut matches = entries
        .iter()
        .filter(|planet| {
            matches_names(
                &tokens,
                [
                    Some(planet.name_ar.as_str()),
                    planet.name_en.as_deref(),
                    Some(&planet.slug),
                ]
                .into_iter()
                .flatten(),
            )
        })
        .collect::<Vec<_>>();
    matches.sort_by_key(|planet| std::cmp::Reverse(planet.count));
    let search = search(&watch.planet_search, "اسم العالم…", watch.busy)
        .on_edit(|watch: &mut Watch| &mut watch.planet_search)
        .build(theme)
        .key("planet-search");
    let columns = if width < 330.0 {
        1
    } else {
        (((width + 12.0) / 252.0) as usize).clamp(2, 4)
    };
    let page = page(
        "planets-page",
        "الكواكب",
        format!("{} كوكب", matches.len()),
        search,
        width,
        theme,
    );
    if matches.is_empty() {
        page.child(muted("لا توجد كواكب مطابقة.", theme))
    } else {
        page.child(cards::grid_with(
            matches.into_iter().map(Card::planet),
            columns,
            width,
            Display::default(),
            watch,
            theme,
        ))
    }
}
