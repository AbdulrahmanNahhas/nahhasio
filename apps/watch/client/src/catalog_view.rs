use std::{cell::Cell, collections::HashSet, rc::Rc};

use nahhas_ui::{button, heading, icons, label, muted};
use rune::{El, ScrollGlide, ScrollPos, Spring, SurfaceFit, col, el, row};
use rune_kit::{ControlSize, IconButton, Kit};

use crate::{
    Watch, artwork,
    cards::{self, Card},
    catalog::{
        Browse, BrowsePreset, Destination, EntityKind, HomeFeed, Upcoming, Viewing, WorkDetail,
    },
    home_data::Winner,
    home_hero, navigation,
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

    if matches!(watch.destination, Some(Destination::Viewing)) {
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

    let mut page = col().key("home-page").w_full().gap(24.0);
    if !feed.featured.is_empty() && continuing.is_empty() {
        page = page.child(home_hero::view(
            watch,
            &feed.featured,
            &continuing,
            width,
            theme,
        ));
    } else {
        page = page.child(
            col()
                .px(navigation::content_padding(compact))
                .pt(18.0)
                .child(heading("الرئيسية", theme)),
        );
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
    if !continuing.is_empty() && !feed.featured.is_empty() {
        strips.view = strips.view.child(home_hero::view(
            watch,
            &feed.featured,
            &continuing,
            width,
            theme,
        ));
    }
    if continuing.is_empty() {
        strips.view = strips.view.child(
            row().px(navigation::content_padding(compact)).child(
                button(
                    "استكشف أقسام المكتبة",
                    theme,
                    |w: &mut Watch| w.follow(Destination::Discover),
                )
                .key("home-discover"),
            ),
        );
    }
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
    if !feed.comments.is_empty() {
        let mut seen = HashSet::new();
        strips.add(
            "family-activity",
            "من العائلة",
            None,
            None,
            poster_width,
            feed.comments
                .iter()
                .filter(|event| seen.insert(event.work.id))
                .map(|event| {
                    col()
                        .w(poster_width)
                        .child(Card::work(&event.work, None).tile(
                            watch,
                            poster_width,
                            posters,
                            theme,
                        ))
                        .child(muted(
                            format!(
                                "{} · {}",
                                event.author_name,
                                if event.kind == "review" {
                                    "مراجعة"
                                } else {
                                    "تعليق"
                                }
                            ),
                            theme,
                        ))
                }),
        );
    }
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
        Some(Destination::Calendar(crate::calendar::Query::upcoming())),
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
                    |watch: &mut Watch| watch.follow(Destination::Calendar(Default::default())),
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

pub fn work_shelves(watch: &Watch, detail: &WorkDetail, width: f32, theme: &Kit) -> El {
    let tile_width = 150.0;
    let mut shelves = HomeShelves {
        width,
        theme,
        view: col().key("work-shelves").w_full().gap(24.0).pt(28.0),
    };
    let credits = [
        (EntityKind::Studio, "organization"),
        (EntityKind::Person, "person"),
    ]
    .into_iter()
    .flat_map(|(kind, api_kind)| {
        let mut seen = HashSet::new();
        detail
            .contributions
            .iter()
            .filter(move |credit| credit.kind == api_kind && seen.insert(credit.id))
            .map(move |credit| {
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
                Card::credit(kind, credit, caption).tile(
                    watch,
                    tile_width,
                    Default::default(),
                    theme,
                )
            })
    });
    shelves.add(
        "work-credits",
        "الاستوديوهات والأشخاص",
        None,
        None,
        tile_width,
        credits,
    );
    if let Some(recommendations) = &watch.work_ui.recommendations {
        shelves.add(
            "work-recommendations",
            "أعمال قد تعجبك",
            None,
            None,
            tile_width,
            recommendations.items.iter().map(|work| {
                let similarity = recommendations
                    .matches
                    .iter()
                    .find(|item| item.work_id == work.id)
                    .map(|item| item.percentage);
                Card::recommendation(work, similarity).tile(
                    watch,
                    tile_width,
                    Default::default(),
                    theme,
                )
            }),
        );
    }
    shelves.view
}
