use std::collections::HashSet;

use nahhas_ui::{button, heading, label, muted, surface};
use rune::{El, col, row};
use rune_kit::Kit;

use crate::{
    Watch,
    cards::{self, Card},
    catalog::{Change, Destination, Entity, EntityKind, HomeFeed, ViewerState, WorkDetail},
    navigation::Section,
    sources::Target,
    view::media,
};

pub fn home(watch: &Watch, feed: &HomeFeed, width: f32, theme: &Kit) -> El {
    let home = matches!(watch.destination, Some(Destination::Home));
    let (key, title) = if home {
        ("home-page", "الرئيسية")
    } else {
        ("viewing-page", "متابعة المشاهدة")
    };
    let mut content = col()
        .key(key)
        .w_full()
        .gap(24.0)
        .child(heading(title, theme));
    let mut has_content = false;
    let show_featured = || {
        shelf(
            "featured",
            "أعمال مختارة",
            cards::strip(
                feed.featured.iter().map(|work| Card::work(work, None)),
                (width * 0.22).clamp(124.0, 168.0),
                watch,
                theme,
            ),
            theme,
        )
    };
    if !feed.resume.is_empty() {
        has_content = true;
        content = content.child(viewing_shelf(
            "resume",
            "تابع المشاهدة",
            &feed.resume,
            watch,
            width,
            theme,
        ));
    }
    if home && !feed.featured.is_empty() {
        has_content = true;
        content = content.child(show_featured());
    }
    for (key, title, items) in [
        ("next", "التالي", &feed.next_up),
        ("following", "حلقات تتابعها", &feed.following_episodes),
        ("recent", "أحدث الحلقات", &feed.recent_episodes),
    ] {
        if !items.is_empty() {
            has_content = true;
            content = content.child(viewing_shelf(key, title, items, watch, width, theme));
        }
    }
    if !home && !feed.featured.is_empty() {
        has_content = true;
        content = content.child(show_featured());
    }
    if !feed.upcoming.is_empty() {
        has_content = true;
        let mut upcoming = col().gap(6.0);
        for item in &feed.upcoming {
            let title = item.work_title_ar.as_deref().unwrap_or(&item.work_title);
            let work = item.work_id;
            upcoming = upcoming.child(
                button(
                    &format!("{title} · {}", item.title),
                    theme,
                    move |w: &mut Watch| {
                        w.navigate(Destination::Work(work));
                    },
                )
                .key(format!("upcoming-{}", item.id)),
            );
        }
        content = content.child(shelf("upcoming", "قريبًا", upcoming, theme));
    }
    if !has_content {
        content = content
            .child(muted("استعرض الفهرس لاختيار ما تودّ مشاهدته.", theme))
            .child(button(
                "تصفّح المكتبة",
                theme,
                |watch: &mut Watch| {
                    watch.follow(Section::Browse.destination());
                },
            ));
    }
    content
}

fn viewing_shelf(
    key: &str,
    title: &str,
    items: &[crate::catalog::Viewing],
    watch: &Watch,
    width: f32,
    theme: &Kit,
) -> El {
    shelf(
        key,
        title,
        cards::strip(
            items.iter().map(|item| Card::viewing(key, item)),
            (width * 0.32).clamp(185.0, 240.0),
            watch,
            theme,
        ),
        theme,
    )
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

pub fn directory(
    watch: &Watch,
    kind: EntityKind,
    entries: &[Entity],
    width: f32,
    theme: &Kit,
) -> El {
    const PAGE: usize = 24;
    let start = watch.directory_page * PAGE;
    let key = if kind == EntityKind::Person {
        "people-page"
    } else {
        "studios-page"
    };
    let page = col()
        .key(key)
        .w_full()
        .gap(16.0)
        .child(heading(kind.title(), theme));
    if entries.is_empty() {
        return page.child(muted("لا توجد عناصر لعرضها.", theme));
    }
    page.child(muted(format!("عدد النتائج: {}", entries.len()), theme))
        .child(cards::grid(
            entries
                .iter()
                .skip(start)
                .take(PAGE)
                .map(|entry| Card::entity(kind, entry)),
            kind.into(),
            watch,
            width,
            theme,
        ))
        .child(
            row()
                .gap(8.0)
                .children((start > 0).then(|| {
                    button("السابق", theme, |watch: &mut Watch| {
                        watch.directory_page = watch.directory_page.saturating_sub(1);
                    })
                    .key("directory-previous")
                }))
                .children((start + PAGE < entries.len()).then(|| {
                    button("التالي", theme, |watch: &mut Watch| {
                        watch.directory_page += 1;
                    })
                    .key("directory-next")
                })),
        )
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
