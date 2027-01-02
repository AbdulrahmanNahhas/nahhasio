use std::{cell::Cell, collections::HashSet, rc::Rc};

use nahhas_ui::{button, heading, icons, label, muted};
use rune::{El, ScrollGlide, ScrollPos, Spring, SurfaceFit, col, el, row};
use rune_kit::{ControlSize, IconButton, Kit};

use crate::{
    Watch, artwork, calendar,
    cards::{
        self, Card,
        episode::{EpisodeCard, Options},
    },
    catalog::{
        Browse, BrowsePreset, Destination, EntityKind, EpisodeQuery, FamilyActivity, HomeFeed,
        WorkDetail,
    },
    home_data::Winner,
    home_feature, navigation,
};

pub fn home(watch: &Watch, feed: &HomeFeed, width: f32, theme: &Kit, overlays: &mut Vec<El>) -> El {
    let continuing = home_feature::items(feed);
    let compact = width < 700.0;
    let gutter = navigation::content_padding(compact);
    let inner_width = (width - 2.0 * gutter).max(1.0);
    let episode_width = (inner_width * 0.84).min(310.0);
    let poster_width = (inner_width * 0.6).min(192.0);
    let posters = cards::Display {
        score: false,
        watch_overlay: true,
        ..Default::default()
    };
    let mut strips = HomeShelves {
        width,
        theme,
        view: col()
            .w_full()
            .gap(if compact { 26.0 } else { 34.0 })
            .pb(30.0),
    };

    if matches!(watch.destination, Some(Destination::Viewing)) {
        strips.add(
            "resume",
            "تابع مشاهدتك",
            None,
            None,
            episode_width,
            continuing.iter().map(|item| {
                let (width, options) = if item.episode_id.is_some() {
                    (episode_width, Options::WITH_QUICK_PLAY)
                } else {
                    (poster_width, Options::MOVIE_WITH_QUICK_PLAY)
                };
                EpisodeCard::viewing("resume", item).tile(watch, width, options, theme)
            }),
        );
        return col()
            .key("viewing-page")
            .w_full()
            .child(strips.or_empty(continuing.is_empty(), theme));
    }

    strips.view = strips.view.child(
        col()
            .w_full()
            .px(gutter)
            .pt(if compact { 12.0 } else { 22.0 })
            .child(home_feature::view(
                watch,
                &continuing,
                inner_width,
                theme,
                overlays,
            )),
    );
    if let Some(extra) = &watch.home_shelves {
        strips.add(
            "latest-releases",
            "أفلام صدرت حديثًا",
            Some(Destination::Episodes(EpisodeQuery::movies())),
            None,
            poster_width,
            extra.movies.iter().map(|movie| {
                EpisodeCard::viewing("release", movie).tile(
                    watch,
                    poster_width,
                    Options::MOVIES,
                    theme,
                )
            }),
        );
    }
    let outside_resume = |item: &crate::catalog::Viewing| {
        !continuing
            .iter()
            .any(|current| current.work.id == item.work.id)
    };
    let has_following = feed.following_episodes.iter().any(outside_resume);
    let show_following = !watch.all_home_episodes && has_following;
    let scope = (has_following && !feed.recent_episodes.is_empty()).then(|| {
        button(
            if show_following {
                "كل المكتبة"
            } else {
                "متابعتي"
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
        (if show_following {
            &feed.following_episodes
        } else {
            &feed.recent_episodes
        })
        .iter()
        .filter(|item| !show_following || outside_resume(item))
        .map(|item| {
            EpisodeCard::viewing("recent", item).tile(
                watch,
                episode_width,
                Options::WITH_QUICK_PLAY,
                theme,
            )
        }),
    );
    strips.view = strips
        .view
        .child(home_activity(watch, feed, inner_width, gutter, theme));
    if let Some(picks) = &feed.recommendations {
        let banners = cards::Display {
            aspect_ratio: Some(16.0 / 9.0),
            ..posters
        };
        strips.add(
            "picks",
            "مختارات المكتبة",
            Some(Destination::Browse(Browse {
                number: 1,
                preset: BrowsePreset::Picks,
                shelf: crate::catalog::Shelf::Unwatched,
                ..Browse::default()
            })),
            None,
            episode_width,
            picks.items.iter().take(12).map(|item| {
                Card::work(item, None)
                    .in_shelf("picks")
                    .with_banner(item.banner)
                    .tile(watch, episode_width, banners, theme)
            }),
        );
    }
    if let Some(extra) = &watch.home_shelves {
        strips.add(
            "latest-added",
            "أضيف حديثًا",
            Some(Destination::Browse(Browse {
                number: 1,
                sort: Some("added-desc"),
                ..Browse::default()
            })),
            None,
            poster_width,
            extra.added.iter().map(|entry| {
                Card::work(&entry.work, entry.watch_state.as_deref())
                    .in_shelf("latest-added")
                    .tile(watch, poster_width, posters, theme)
            }),
        );
    }
    col().key("home-page").w_full().child(strips.view)
}

fn home_activity(watch: &Watch, feed: &HomeFeed, width: f32, gutter: f32, theme: &Kit) -> El {
    let panel = |key: &str| {
        col()
            .key(key)
            .min_w(0.0)
            .gap(8.0)
            .padding(14.0)
            .radius(14.0)
            .fill(theme.c.layer_01)
            .border(1.0, theme.c.border_muted)
    };
    let family = panel("family-activity")
        .child(heading("من العائلة", theme))
        .children(
            feed.comments
                .iter()
                .take(3)
                .map(|event| family_row(watch, event, theme)),
        )
        .children(
            feed.comments
                .is_empty()
                .then(|| muted("لا توجد مراجعات أو تعليقات حديثة.", theme).py(12.0)),
        );
    let upcoming = panel("upcoming").child(
        row()
            .w_full()
            .gap(8.0)
            .center_y()
            .justify_between()
            .flex_wrap()
            .child(heading("قريبًا", theme))
            .child(section_link(
                "التقويم",
                "open-upcoming",
                Destination::Calendar(calendar::Query::upcoming()),
                theme,
            )),
    );
    let upcoming = match &watch.home_shelves {
        Some(shelves) => match shelves.upcoming.as_deref() {
            Some([]) => upcoming.child(muted("لا توجد مواعيد قريبة.", theme).py(12.0)),
            Some(items) => upcoming.children(
                items
                    .iter()
                    .map(|entry| calendar::upcoming_row(watch, entry, theme)),
            ),
            None => upcoming.child(muted("تعذّر تحميل المواعيد.", theme).py(12.0)),
        },
        None => upcoming.child(muted("تُحمّل المواعيد…", theme).py(12.0)),
    };
    let panels = if width >= 720.0 {
        row()
            .w_full()
            .gap(14.0)
            .child(family.w(0.0).grow(1.0))
            .child(upcoming.w(0.0).grow(1.0))
    } else {
        col()
            .w_full()
            .gap(12.0)
            .child(family.w_full())
            .child(upcoming.w_full())
    };
    col().key("home-activity").w_full().px(gutter).child(panels)
}

fn family_row(watch: &Watch, event: &FamilyActivity, theme: &Kit) -> El {
    let key = format!("home-{}-{}", event.kind, event.id);
    let focus_key = key.clone();
    let work = event.work.id;
    let review = event.kind == "review";
    let activity = format!(
        "{}: {}",
        if review {
            "راجع"
        } else {
            "علّق على"
        },
        event.work.title(),
    );
    let date = event
        .created_at
        .as_deref()
        .and_then(calendar::activity_date);
    let meta = if let Some(rating) = event.rating.filter(|_| review) {
        match date {
            Some(date) => format!("★ \u{2066}{rating}/5\u{2069} · {date}"),
            None => format!("★ \u{2066}{rating}/5\u{2069}"),
        }
    } else {
        date.unwrap_or_default()
    };
    let poster = artwork::cached(
        watch,
        event.work.poster.or(event.work.banner).map(|art| art.id),
        320,
    );
    let cover = el()
        .size(38.0, 57.0)
        .radius(7.0)
        .fill(theme.c.layer_02)
        .a11y_hidden();
    let cover = if let Some(image) = poster {
        cover.pixels_fit(image.pixels(), SurfaceFit::Fill)
    } else {
        cover
    };
    theme.interactive(
        row()
            .key(key)
            .w_full()
            .min_w(0.0)
            .min_h(72.0)
            .center_y()
            .gap(10.0)
            .padding(5.0)
            .radius(10.0)
            .role("button")
            .label(&event.author_name)
            .description(if meta.is_empty() {
                activity.clone()
            } else {
                format!("{activity} · {meta}")
            })
            .focusable(true)
            .disabled(watch.busy)
            .on_press(move |watch: &mut Watch| {
                watch.selected_catalog_card = Some(focus_key.clone());
                watch.follow(Destination::Work(work));
            })
            .child(
                crate::family::avatar_for(
                    watch,
                    &event.author_name,
                    event.avatar_key.as_deref(),
                    38.0,
                    theme,
                )
                .a11y_hidden(),
            )
            .child(
                col()
                    .w(0.0)
                    .grow(1.0)
                    .min_w(0.0)
                    .gap(2.0)
                    .a11y_hidden()
                    .child(
                        label(&event.author_name, theme)
                            .font(theme.ty.body_medium)
                            .max_lines(1),
                    )
                    .child(muted(activity, theme).max_lines(2))
                    .children(
                        (!meta.is_empty())
                            .then(|| muted(meta, theme).font(theme.ty.small).max_lines(1)),
                    ),
            )
            .child(cover),
    )
}

fn section_link(label: &str, key: &str, destination: Destination, theme: &Kit) -> El {
    nahhas_ui::quiet(label)
        .control_size(ControlSize::Regular)
        .trailing(
            rune::icon(&icons::ARROW_LEFT, 13.0)
                .color(theme.c.icon_muted)
                .a11y_hidden(),
        )
        .on_press(move |watch: &mut Watch| watch.follow(destination.clone()))
        .build(theme)
        .key(key)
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
        let controls = (tiles.len() as f32 * tile_width
            + (tiles.len() - 1) as f32 * cards::SHELF_GAP
            + gutter * 2.0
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
        let link = destination.map(|destination| {
            section_link("عرض الكل", &format!("open-{key}"), destination, theme)
        });
        let mut shelf = col().key(key).w_full().gap(10.0).child(
            row()
                .w_full()
                .center_y()
                .justify_between()
                .gap(6.0)
                .flex_wrap()
                .px(gutter)
                .child(
                    row()
                        .key("shelf-heading")
                        .center_y()
                        .gap(5.0)
                        .child(heading(title, theme))
                        .children(scope),
                )
                .child(row().center_y().gap(6.0).children(link).children(controls)),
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
