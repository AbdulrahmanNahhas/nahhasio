use std::{cell::Cell, collections::HashSet, rc::Rc};

use nahhas_ui::{button, heading, icons, label, muted, surface};
use rune::{El, ScrollGlide, ScrollPos, Spring, SurfaceFit, col, el, row};
use rune_kit::{ControlSize, IconButton, Kit};

use crate::{
    Watch, artwork,
    cards::{self, Card},
    catalog::{
        Browse, BrowsePreset, Change, Destination, EntityKind, HomeFeed, Upcoming, ViewerState,
        Viewing, WorkDetail,
    },
    home_data::Winner,
    home_hero, navigation,
    sources::Target,
    view::media,
};

pub fn home(watch: &Watch, feed: &HomeFeed, width: f32, theme: &Kit) -> El {
    let mut seen_works = HashSet::new();
    let continuing = feed
        .resume
        .iter()
        .chain(&feed.next_up)
        .filter(|item| !item.is_played && seen_works.insert(item.work.id))
        .take(12)
        .collect::<Vec<_>>();
    let compact = width < 700.0;
    let (episode_width, poster_width, entity_width) = if compact {
        (228.0, 143.0, 138.0)
    } else {
        (304.0, 180.0, 168.0)
    };
    let episodes = cards::Display {
        play: true,
        ..Default::default()
    };
    let posters = cards::Display {
        status: false,
        ..Default::default()
    };
    let entities = cards::Display {
        metadata: false,
        ..Default::default()
    };
    let episode_tiles = |key, items: &[&Viewing]| {
        items
            .iter()
            .map(|item| Card::viewing(key, item).tile(watch, episode_width, episodes, theme))
            .collect::<Vec<_>>()
    };
    let following = feed
        .following_episodes
        .iter()
        .filter(|item| !seen_works.contains(&item.work.id))
        .collect::<Vec<_>>();
    let all_episodes = feed.recent_episodes.iter().collect::<Vec<_>>();
    let mut strips = HomeShelves {
        width,
        theme,
        view: col()
            .w_full()
            .gap(if compact { 28.0 } else { 40.0 })
            .pb(30.0),
    };

    match watch.destination {
        Some(Destination::Viewing) => {
            strips.add(
                "resume",
                "تابع مشاهدتك",
                None,
                None,
                episode_width,
                episode_tiles("resume", &continuing),
            );
            return col()
                .key("viewing-page")
                .w_full()
                .child(strips.or_empty(continuing.is_empty(), theme));
        }
        Some(Destination::Upcoming) => {
            return upcoming_page(watch, &feed.upcoming, width, theme);
        }
        _ => {}
    }

    let mut page = col().key("home-page").w_full().gap(24.0);
    if !feed.featured.is_empty() {
        page = page.child(home_hero::view(
            watch,
            &feed.featured,
            &continuing,
            width,
            theme,
        ));
    } else {
        page = page.child(col().padding(28.0).child(heading("الرئيسية", theme)));
    }
    let browse = |preset, shelf| {
        Destination::Browse(Browse {
            number: 1,
            preset,
            shelf,
            ..Browse::default()
        })
    };
    strips.add(
        "resume",
        "تابع مشاهدتك",
        Some(Destination::Viewing),
        None,
        episode_width,
        episode_tiles("resume", &continuing),
    );
    if let Some(extra) = &watch.home_shelves {
        strips.add(
            "latest-releases",
            "صدر حديثًا",
            Some(browse(BrowsePreset::RecentReleases, Default::default())),
            None,
            poster_width,
            extra
                .releases
                .iter()
                .map(|entry| Card::release(entry).tile(watch, poster_width, posters, theme)),
        );
    }
    let show_following = !watch.all_home_episodes && !following.is_empty();
    let scope = (!following.is_empty() && !all_episodes.is_empty()).then(|| {
        button(
            if show_following {
                "متابعتي"
            } else {
                "كل المكتبة"
            },
            theme,
            move |watch: &mut Watch| watch.all_home_episodes = show_following,
        )
        .key("episode-scope")
    });
    strips.add(
        "recent",
        "أحدث الحلقات",
        Some(Destination::Episodes(Default::default())),
        scope,
        episode_width,
        episode_tiles(
            "recent",
            if show_following {
                &following
            } else {
                &all_episodes
            },
        ),
    );
    if let Some(picks) = &feed.recommendations {
        strips.add(
            "picks",
            "مختارات المكتبة",
            Some(browse(
                BrowsePreset::Picks,
                crate::catalog::Shelf::Unwatched,
            )),
            None,
            poster_width,
            picks
                .items
                .iter()
                .take(12)
                .map(|item| Card::work(item, None).tile(watch, poster_width, posters, theme)),
        );
    }
    strips.add(
        "upcoming",
        "قريبًا",
        Some(Destination::Upcoming),
        None,
        episode_width,
        feed.upcoming
            .iter()
            .map(|item| upcoming_tile(watch, item, episode_width, theme)),
    );
    if let Some(extra) = &watch.home_shelves {
        strips.add(
            "home-planets",
            "الكواكب",
            Some(Destination::Planets),
            None,
            episode_width,
            extra
                .planets
                .iter()
                .filter(|planet| planet.count > 0)
                .take(8)
                .map(|planet| {
                    Card::planet(planet).tile(
                        watch,
                        episode_width,
                        cards::Display::default(),
                        theme,
                    )
                }),
        );
        for (key, kind, entries) in [
            ("home-studios", EntityKind::Studio, &extra.studios),
            ("home-people", EntityKind::Person, &extra.people),
        ] {
            strips.add(
                key,
                kind.title(),
                Some(Destination::Directory(kind, false)),
                None,
                entity_width,
                entries.iter().map(|entity| {
                    Card::entity(kind, entity).tile(watch, entity_width, entities, theme)
                }),
            );
        }
        strips.add(
            "winners",
            "أعمال فائزة",
            Some(Destination::Awards),
            None,
            poster_width,
            extra
                .winners
                .iter()
                .take(12)
                .map(|winner| Card::winner(winner).tile(watch, poster_width, posters, theme)),
        );
    }
    page.child(
        strips.view.child(
            col().px(navigation::content_padding(compact)).child(
                button(
                    "تصفّح مواعيد الحلقات وإصدارات المكتبة",
                    theme,
                    |watch: &mut Watch| watch.follow(Destination::Upcoming),
                )
                .key("home-calendar"),
            ),
        ),
    )
}

struct HomeShelves<'a> {
    width: f32,
    theme: &'a Kit,
    view: El,
}

impl HomeShelves<'_> {
    fn add(
        &mut self,
        key: &'static str,
        title: &str,
        destination: Option<Destination>,
        scope: Option<El>,
        tile_width: f32,
        tiles: impl IntoIterator<Item = El>,
    ) {
        let tiles = tiles.into_iter().collect::<Vec<_>>();
        if tiles.is_empty() {
            return;
        }
        let theme = self.theme;
        let gutter = navigation::content_padding(self.width < 700.0);
        let scroll_key = format!("filmstrip-{key}");
        let position = Rc::new(Cell::new(ScrollPos::default()));
        let controls = (tiles.len() as f32 * (tile_width + cards::SHELF_GAP) + gutter * 2.0
            > self.width)
            .then(|| {
                let arrow = |glyph, title, direction: f64| {
                    let scroll_key = scroll_key.clone();
                    let position = Rc::clone(&position);
                    let distance = (tile_width + cards::SHELF_GAP) * direction as f32;
                    IconButton::new(glyph)
                        .label(title)
                        .control_size(ControlSize::Regular)
                        .on_press(move |_: &mut Watch, tx: &mut rune::Tx| {
                            let pos = position.get();
                            let x = (pos.target.unwrap_or(pos.offset)[0] + distance)
                                .clamp(0.0, pos.max[0]);
                            tx.scroll_to_glide(
                                &scroll_key,
                                x,
                                0.0,
                                ScrollGlide::new()
                                    .spring(Spring::new(0.32, 0.0))
                                    .hand(true)
                                    .pre_jump(false),
                            );
                            tx.live_only();
                        })
                        .build(theme)
                        .radius(20.0)
                };
                row()
                    .key("shelf-arrows")
                    .gap(6.0)
                    .child(
                        arrow(&icons::ARROW_RIGHT, "السابق", -1.0).key(format!("{key}-previous")),
                    )
                    .child(arrow(&icons::ARROW_LEFT, "التالي", 1.0).key(format!("{key}-next")))
            });
        let title = if let Some(destination) = destination {
            nahhas_ui::quiet(title)
                .trailing(
                    rune::icon(&icons::ARROW_LEFT, 14.0)
                        .color(theme.c.icon_muted)
                        .a11y_hidden(),
                )
                .on_press(move |watch: &mut Watch| watch.follow(destination.clone()))
                .build(theme)
                .key(format!("open-{key}"))
        } else {
            heading(title, theme)
        };
        let mut shelf = col().key(key).w_full().gap(10.0).child(
            row()
                .w_full()
                .center_y()
                .justify_between()
                .px(gutter)
                .child(
                    row()
                        .key("shelf-heading")
                        .center_y()
                        .gap(5.0)
                        .child(title)
                        .children(scope),
                )
                .children(controls),
        );
        shelf = shelf.child(
            cards::strip(&scroll_key, gutter, tiles).on_scroll_offset(move |pos| position.set(pos)),
        );
        self.view = std::mem::replace(&mut self.view, col()).child(shelf);
    }

    fn or_empty(self, empty: bool, theme: &Kit) -> El {
        self.view
            .children(empty.then(|| muted("تظهر الأعمال هنا عند توفرها.", theme)))
    }
}

fn upcoming_tile(watch: &Watch, item: &Upcoming, width: f32, theme: &Kit) -> El {
    let title = item
        .work_title_ar
        .as_deref()
        .filter(|title| !title.is_empty())
        .unwrap_or(&item.work_title);
    let (work, installment) = (item.work_id, item.id);
    let image = artwork::cached(watch, item.poster.or(item.banner).map(|art| art.id), 320);
    let art = el()
        .size(58.0, 80.0)
        .radius(theme.radius.md)
        .fill(theme.c.layer_02);
    let art = if let Some(image) = image {
        art.pixels_fit(image.pixels(), SurfaceFit::Fill)
    } else {
        art
    };
    theme
        .interactive(
            row()
                .w(width)
                .min_h(104.0)
                .padding(12.0)
                .gap(10.0)
                .center_y()
                .radius(theme.radius.lg)
                .fill(theme.c.layer_01)
                .child(art.a11y_hidden())
                .child(
                    col()
                        .grow(1.0)
                        .min_w(0.0)
                        .gap(2.0)
                        .child(muted(
                            item.release_date.as_deref().unwrap_or("دون موعد"),
                            theme,
                        ))
                        .child(label(title, theme).font(theme.ty.body_medium).max_lines(2))
                        .child(label(&item.title, theme).max_lines(1)),
                ),
        )
        .key(format!("upcoming-{}", item.id))
        .role("button")
        .label(title)
        .focusable(true)
        .disabled(watch.busy)
        .on_press(move |watch: &mut Watch| {
            watch.follow(Destination::Work(work));
            watch.installment = Some(installment);
        })
}

fn upcoming_page(watch: &Watch, items: &[Upcoming], width: f32, theme: &Kit) -> El {
    col()
        .key("calendar-page")
        .w_full()
        .gap(12.0)
        .child(heading("تقويم المكتبة", theme))
        .children(
            items
                .iter()
                .map(|item| upcoming_tile(watch, item, width.min(420.0), theme)),
        )
        .children(
            items
                .is_empty()
                .then(|| muted("لا توجد إصدارات قادمة.", theme)),
        )
}

pub fn winners(watch: &Watch, entries: &[Winner], width: f32, theme: &Kit) -> El {
    col()
        .key("awards-page")
        .w_full()
        .gap(16.0)
        .child(heading("الجوائز", theme))
        .child(cards::grid(
            entries.iter().map(Card::winner),
            cards::Kind::Work,
            watch,
            width,
            theme,
        ))
}

fn shelf(key: &str, title: &str, content: El, theme: &Kit) -> El {
    col()
        .key(key)
        .w_full()
        .gap(10.0)
        .child(
            label(title, theme)
                .font(theme.ty.body_medium)
                .role("heading"),
        )
        .child(content)
}

pub fn work(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    width: f32,
    theme: &Kit,
) -> El {
    let favorite = state.is_favorite;
    let work_id = state.work_id;
    let work = &detail.work;
    let overview = col()
        .grow(1.0)
        .w(0.0)
        .min_w(0.0)
        .gap(8.0)
        .items_start()
        .child(heading(work.title(), theme))
        .children(work.release_year.map(|year| muted(year.to_string(), theme)))
        .child(
            button(
                if favorite {
                    "إزالة من المفضلة"
                } else {
                    "إضافة إلى المفضلة"
                },
                theme,
                move |watch: &mut Watch| watch.change(Change::Favorite(work_id, !favorite)),
            )
            .key(if favorite { "unfavorite" } else { "favorite" }),
        );
    let hero = surface(theme)
        .padding(14.0)
        .child(
            row()
                .w_full()
                .gap(14.0)
                .items_start()
                .child(cards::work_art(
                    watch,
                    work,
                    if width < 440.0 { 76.0 } else { 108.0 },
                    theme,
                ))
                .child(overview),
        )
        .children((!work.summary.is_empty()).then(|| label(&work.summary, theme)));
    let mut content = col().key("work-page").gap(16.0).w_full().child(hero);
    if !detail.installments.is_empty() {
        let mut releases = col().w_full().gap(8.0);
        for installment in &detail.installments {
            let id = installment.id;
            let selected = watch.installment == Some(id);
            releases = releases.child(
                rune_kit::shell::SidebarRow::new(&installment.title)
                    .selected(selected)
                    .on_select(move |watch: &mut Watch, _| {
                        watch.installment = (!selected).then_some(id);
                        watch.episode = None;
                        watch.sources = None;
                    })
                    .build(theme)
                    .expanded(selected)
                    .key(format!("installment-{id}")),
            );
            if !selected {
                continue;
            }
            let target = Target {
                work: work_id,
                installment_id: id,
                episode_id: None,
            };
            releases = releases.children(
                (!installment.summary.is_empty()).then(|| muted(&installment.summary, theme)),
            );
            if installment.episodes.is_empty() {
                releases = releases.child(media(watch, target, theme));
            }
            for episode in &installment.episodes {
                let target = Target {
                    episode_id: Some(episode.id),
                    ..target
                };
                let expanded = watch.episode == target.episode_id;
                let played = state.unit(target).is_some_and(|unit| unit.is_played);
                releases = releases
                    .child(Card::episode(episode, target, played).compact(watch, expanded, theme))
                    .children(expanded.then(|| {
                        surface(theme)
                            .key("episode-details")
                            .children(
                                (!episode.summary.is_empty())
                                    .then(|| label(&episode.summary, theme)),
                            )
                            .child(media(watch, target, theme))
                    }));
            }
        }
        content = content.child(shelf("releases", "المواسم والإصدارات", releases, theme));
    }
    for (kind, api_kind) in [
        (EntityKind::Person, "person"),
        (EntityKind::Studio, "organization"),
    ] {
        let mut seen = HashSet::new();
        let credits = detail
            .contributions
            .iter()
            .filter(|credit| credit.kind == api_kind && seen.insert(credit.id))
            .map(|credit| {
                let caption = detail
                    .contributions
                    .iter()
                    .filter(|row| row.id == credit.id)
                    .filter_map(|row| {
                        row.role_label_ar
                            .as_deref()
                            .filter(|label| !label.is_empty())
                            .or(row.role_label_en.as_deref())
                    })
                    .collect::<Vec<_>>()
                    .join(" · ");
                Card::credit(kind, credit, caption)
            })
            .collect::<Vec<_>>();
        if !credits.is_empty() {
            content = content.child(shelf(
                kind.facet(),
                kind.title(),
                cards::grid(credits, kind.into(), watch, width, theme),
                theme,
            ));
        }
    }
    content
}
