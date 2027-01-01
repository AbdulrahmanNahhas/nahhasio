use nahhas_ui::{button, heading, label, muted};
use rune::{El, SurfaceFit, col, el, row};
use rune_kit::Kit;
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::Destination,
    connection::{CheckError, Session},
    navigation::Section,
};

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Member {
    id: Uuid,
    name: String,
    avatar_key: String,
    #[serde(default)]
    bio: String,
}

#[derive(Deserialize)]
struct Stat {
    key: String,
    label: String,
    value: u64,
}

#[derive(Deserialize)]
struct Overview {
    stats: Vec<Stat>,
    viewing: Option<Viewing>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Viewing {
    episodes: u64,
    movies: u64,
    recorded_seconds: u64,
}

pub struct Profile {
    member: Member,
    overview: Option<Overview>,
    favorites: Option<Entries>,
}

impl Profile {
    pub fn load(session: &Session, id: Uuid) -> Result<Self, CheckError> {
        let member = if id == session.user.account_id {
            let user = session.account()?;
            Member {
                id,
                name: user.name,
                avatar_key: user.avatar_key,
                bio: user.bio,
            }
        } else {
            session.get(&format!("/api/v1/profiles/{id}"), &[])?
        };
        let overview: Option<Overview> =
            match session.get(&format!("/api/v1/profiles/{id}/overview"), &[]) {
                Ok(data) => Some(data),
                Err(CheckError::Forbidden) => None,
                Err(error) => return Err(error),
            };
        let favorites = if overview
            .as_ref()
            .is_some_and(|v| v.stats.iter().any(|s| s.key == "favorites" && s.value > 0))
        {
            Some(session.get(
                &format!("/api/v1/profiles/{id}/entries"),
                &[("section", "favorites")],
            )?)
        } else {
            None
        };
        Ok(Self {
            member,
            overview,
            favorites,
        })
    }
}

fn avatar(watch: &Watch, member: &Member, size: f32, theme: &Kit) -> El {
    let mut face = row()
        .size(size, size)
        .clip_rounded(size / 2.0)
        .center()
        .fill(theme.c.layer_02)
        .child(label(
            member.name.chars().next().unwrap_or('ن').to_string(),
            theme,
        ));
    if !member.avatar_key.is_empty()
        && let (Some(cache), Some(session)) = (&watch.artwork, &watch.session)
    {
        let image = cache.avatar(session, &member.avatar_key);
        face = face.child(
            el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                .pixels_fit(image.pixels(), SurfaceFit::Fill),
        );
    }
    face
}

pub fn people(watch: &Watch, members: &[Member], theme: &Kit) -> El {
    let tiles = members
        .iter()
        .map(|member| {
            let id = member.id;
            theme.interactive(
                col()
                    .w(88.0)
                    .items_center()
                    .padding(4.0)
                    .gap(5.0)
                    .radius(12.0)
                    .key(format!("member-{id}"))
                    .label(&member.name)
                    .child(avatar(watch, member, 52.0, theme))
                    .child(label(&member.name, theme).truncate())
                    .on_press(move |w: &mut Watch| {
                        w.selected_catalog_card = Some(format!("member-{id}"));
                        w.follow(Destination::Member(id));
                    }),
            )
        })
        .collect();
    crate::cards::strip("family-members", 0.0, tiles)
}

pub fn profile(watch: &Watch, data: &Profile, theme: &Kit) -> El {
    let id = data.member.id;
    let own = watch
        .session
        .as_ref()
        .is_some_and(|s| s.user.account_id == id);
    let mut page = col().key("account-page").gap(18.0).child(
        row()
            .center_y()
            .gap(16.0)
            .child(avatar(watch, &data.member, 80.0, theme))
            .child(
                col()
                    .gap(4.0)
                    .child(heading(&data.member.name, theme))
                    .child(muted(
                        if own {
                            "ملفي"
                        } else {
                            "من العائلة"
                        },
                        theme,
                    )),
            ),
    );
    if !data.member.bio.is_empty() {
        page = page.child(label(&data.member.bio, theme));
    }
    if let Some(overview) = &data.overview {
        if let Some(v) = &overview.viewing {
            page = page.child(label(
                format!(
                    "{} حلقة  ·  {} فيلم  ·  {} ساعة مسجّلة",
                    v.episodes,
                    v.movies,
                    v.recorded_seconds / 3600
                ),
                theme,
            ));
        }
        let sections = [
            "favorites",
            "watching",
            "watched",
            "saved",
            "history",
            "reviews",
            "comments",
            "collections",
            "recommendations",
        ];
        let chips = sections
            .iter()
            .filter_map(|key| overview.stats.iter().find(|s| &s.key == key))
            .map(|stat| {
                let key = stat.key.clone();
                button(
                    &format!("{} · {}", stat.label, stat.value),
                    theme,
                    move |w: &mut Watch| w.follow(Destination::Activity(id, key.clone(), 1)),
                )
                .key(format!("profile-{}", stat.key))
            });
        page = page.child(row().w_full().flex_wrap().gap(8.0).children(chips));
    }
    if let Some(favorites) = &data.favorites {
        page = page.child(label("أعمال مفضلة", theme)).child(
            row().w_full().flex_wrap().gap(10.0).children(
                favorites.items.iter().take(6).filter_map(|entry| {
                    let id = entry.work_id?;
                    let art = el().size(90.0, 132.0).radius(8.0).fill(theme.c.layer_02);
                    let art = match artwork::cached(watch, entry.artwork_id, 160) {
                        Some(image) => art.pixels_fit(image.pixels(), SurfaceFit::Fill),
                        None => art,
                    };
                    Some(
                        theme.interactive(
                            col()
                                .w(90.0)
                                .gap(4.0)
                                .label(&entry.name)
                                .child(art)
                                .child(label(&entry.name, theme).truncate())
                                .on_press(move |w: &mut Watch| w.follow(Destination::Work(id))),
                        ),
                    )
                }),
            ),
        );
    }
    if own {
        page = page.child(
            row()
                .flex_wrap()
                .gap(8.0)
                .child(button(
                    "تنزيلات الجهاز",
                    theme,
                    |w: &mut Watch| w.follow(Section::DeviceDownloads.destination()),
                ))
                .child(button("الإعدادات", theme, |w: &mut Watch| {
                    w.follow(Section::Settings.destination())
                }))
                .child(crate::settings::sign_out_button(watch, theme)),
        );
    }
    page
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Entries {
    items: Vec<Entry>,
    total: u64,
    page: u64,
    page_size: u64,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Entry {
    name: String,
    work_id: Option<Uuid>,
    artwork_id: Option<Uuid>,
    detail: Option<String>,
}

pub fn activity(watch: &Watch, entries: &Entries, theme: &Kit) -> El {
    let Some(Destination::Activity(id, key, _)) = &watch.destination else {
        return el();
    };
    let title = match key.as_str() {
        "favorites" => "المفضلة",
        "watching" => "قيد المشاهدة",
        "watched" => "المشاهدة المكتملة",
        "saved" => "المحفوظات",
        "history" => "زيارات الأعمال",
        "reviews" => "المراجعات",
        "comments" => "التعليقات",
        "collections" => "القوائم",
        "recommendations" => "ترشيحات العائلة",
        _ => "النشاط",
    };
    let mut page = col()
        .key("profile-activity")
        .gap(10.0)
        .child(heading(title, theme));
    if entries.items.is_empty() {
        page = page.child(muted("لا توجد عناصر هنا بعد.", theme));
    }
    for entry in &entries.items {
        let mut tile = row().center_y().gap(12.0).padding(8.0).radius(12.0);
        if let Some(image) = artwork::cached(watch, entry.artwork_id, 160) {
            tile = tile.child(
                el().size(42.0, 62.0)
                    .radius(6.0)
                    .pixels_fit(image.pixels(), SurfaceFit::Fill),
            );
        }
        tile = tile.child(
            col()
                .child(label(&entry.name, theme))
                .children(entry.detail.as_ref().map(|v| muted(v, theme))),
        );
        page = page.child(if let Some(work) = entry.work_id {
            theme.interactive(tile.on_press(move |w: &mut Watch| w.follow(Destination::Work(work))))
        } else {
            tile
        });
    }
    let pager = |title, number| {
        let destination = Destination::Activity(*id, key.clone(), number);
        button(title, theme, move |w: &mut Watch| {
            w.load(destination.clone())
        })
    };
    page.child(
        row()
            .gap(8.0)
            .children((entries.page > 1).then(|| pager("السابق", entries.page - 1)))
            .children(
                (entries.page * entries.page_size < entries.total)
                    .then(|| pager("التالي", entries.page + 1)),
            ),
    )
}
