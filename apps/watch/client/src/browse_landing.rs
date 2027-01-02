use std::collections::BTreeMap;

use nahhas_ui::{icons, label, muted};
use rune::{Color, El, Key, SurfaceFit, Transition, Tx, col, el, icon, row};
use rune_kit::{Kit, headless::Dialog};
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    Watch, artwork,
    browse::{LIBRARIES, QueryOptions, SCOPES},
    cards,
    catalog::{Browse, Destination},
    connection::{CheckError, Session},
    family::{self, Member},
    navigation::{self, Section},
};

const GAP: f32 = 12.0;
const MAX_WIDTH: f32 = 1192.0;

#[derive(Default, Deserialize)]
pub struct Library {
    total: u64,
    posters: Vec<Poster>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Poster {
    id: Uuid,
    title: String,
    poster_id: Option<Uuid>,
}

pub type Libraries = BTreeMap<String, Library>;

pub fn load(session: Session) -> Result<Libraries, CheckError> {
    session.get("/api/v1/catalog/libraries", &[])
}

pub fn view(watch: &Watch, members: &[Member], width: f32, theme: &Kit) -> El {
    let width = width.min(MAX_WIDTH);
    let columns = if width >= 610.0 {
        4
    } else if width >= 460.0 {
        3
    } else if width >= 260.0 {
        2
    } else {
        1
    };
    let tile_width = ((width - GAP * (columns - 1) as f32) / columns as f32).floor();
    let order = [0, 1, 2, 7, 6, 3, 4, 5];
    let libraries = col()
        .w_full()
        .gap(GAP)
        .children(order.chunks(columns).map(|indices| {
            row().w_full().gap(GAP).children(
                indices
                    .iter()
                    .map(|&index| library_card(watch, index, tile_width, theme)),
            )
        }));
    let discovery_columns = if width >= 920.0 {
        5
    } else if width >= 620.0 {
        3
    } else if width >= 280.0 {
        2
    } else {
        1
    };
    let discovery = [
        (
            Section::Planets,
            "الكواكب",
            "عوالم نحّاس وتصنيفاتها",
            0x7764d8,
        ),
        (
            Section::Studios,
            "الاستوديوهات",
            "بيوت الإنتاج والرسوم",
            0x187f98,
        ),
        (
            Section::People,
            "الصنّاع",
            "وجوه وأسماء خلف الأعمال",
            0xbb5973,
        ),
        (
            Section::Awards,
            "الأعمال الفائزة",
            "أعمال كرّمتها الجوائز",
            0xa66a26,
        ),
        (
            Section::Trailers,
            "الشارات والإعلانات",
            "الأغاني والمقاطع الدعائية",
            0x438264,
        ),
    ];
    let discovery = col()
        .w_full()
        .gap(GAP)
        .children(discovery.chunks(discovery_columns).map(|items| {
            row()
                .w_full()
                .gap(GAP)
                .children(items.iter().map(|&(page, title, detail, tint)| {
                    discovery_card(page, title, detail, Color::srgb(tint), theme)
                }))
        }));
    col()
        .key("browse-landing")
        .w(width)
        .self_center_clamped()
        .gap(24.0)
        .child(
            col()
                .w_full()
                .gap(6.0)
                .child(section_heading("العائلة", theme))
                .child(family::people(watch, members, width, theme)),
        )
        .child(
            col()
                .w_full()
                .gap(12.0)
                .child(section_heading("مكتبة الأعمال", theme))
                .child(libraries)
                .children(matches!(watch.libraries, Some(Err(_))).then(|| {
                    nahhas_ui::quiet("تعذّر تحميل أعداد الأعمال والملصقات · أعد المحاولة")
                        .on_press(Watch::load_libraries)
                        .build(theme)
                        .key("library-retry")
                })),
        )
        .child(
            col()
                .w_full()
                .gap(12.0)
                .child(section_heading("اكتشف المكتبة", theme))
                .child(discovery),
        )
}

fn section_heading(title: &str, theme: &Kit) -> El {
    label(title, theme)
        .font(theme.ty.body_medium)
        .color(theme.c.text_strong)
        .role("heading")
}

fn library_key(index: usize) -> String {
    if index == 0 {
        "all-works".into()
    } else {
        format!("library-{index}")
    }
}

fn library_card(watch: &Watch, index: usize, width: f32, theme: &Kit) -> El {
    let library = watch.libraries.as_ref().and_then(|data| data.as_ref().ok());
    let data = library.and_then(|entries| entries.get(SCOPES[index]));
    let posters: Vec<_> = data
        .into_iter()
        .flat_map(|entry| &entry.posters)
        .filter(|poster| poster.poster_id.is_some())
        .collect();
    let count = library.map_or_else(
        || "—".into(),
        |_| format!("{} عمل", data.map_or(0, |data| data.total)),
    );
    let key = library_key(index);
    let open_key = key.clone();
    let poster_w = (width * 0.34).min(86.0);
    let poster_h = poster_w * 1.5;
    let area_h = poster_h + 32.0;
    let hovered = watch.library_hovered == Some(index);
    let focused = watch.library_focused == Some(index);
    let art = el()
        .key("poster-stage")
        .w_full()
        .h(area_h)
        .scale(if focused { 0.96 } else { 1.0 })
        .scale_motion(cards::PREVIEW_FLIGHT)
        .children(
            posters
                .iter()
                .enumerate()
                .rev()
                .filter(|_| watch.library_preview != Some(index))
                .map(|(slot, poster)| {
                    let (offset, top, angle) = match (posters.len(), slot) {
                        (2, 0) => (0.30, 10.0, 0.12),
                        (2, _) => (-0.30, 17.0, -0.17),
                        (_, 1) => (-0.66, 19.0, -0.19),
                        (_, 2) => (0.66, 17.0, 0.18),
                        _ => (0.0, 9.0, 0.0),
                    };
                    let start = (width - poster_w) * 0.5 + poster_w * offset;
                    poster_face(watch, index, poster, poster_w, theme)
                        .key(format!("poster-{slot}"))
                        .pin(Some(start), Some(top), None, None)
                        .rotate(angle * if hovered { 1.3 } else { 1.0 })
                        .rotate_motion(cards::PREVIEW_FLIGHT)
                }),
        )
        .a11y_hidden();
    let mut card = col()
        .key(&key)
        .w_full()
        .role("button")
        .focusable(true)
        .focus_ring(2.0, 2.0, theme.c.border_focus)
        .label(LIBRARIES[index])
        .description(&count)
        .child(art)
        .child(
            col()
                .w_full()
                .items_center()
                .gap(2.0)
                .pb(8.0)
                .child(
                    label(LIBRARIES[index], theme)
                        .font(theme.ty.body_medium)
                        .align(rune::Align::Center),
                )
                .child(muted(count, theme).font(theme.caption())),
        )
        .on_press(move |watch: &mut Watch| {
            if !watch.busy {
                watch.selected_catalog_card = Some(open_key.clone());
                open_library(watch, index);
            }
        });
    if posters.is_empty() {
        return el().w(width).child(card);
    }
    card = card
        .press_scale(0.96)
        .on_hover_change(move |watch: &mut Watch, inside, _| {
            if inside || watch.library_hovered == Some(index) {
                watch.library_hovered = inside.then_some(index);
            }
        })
        .on_focus_change(move |watch: &mut Watch, inside, _| {
            if inside || watch.library_focused == Some(index) {
                watch.library_focused = inside.then_some(index);
            }
        })
        .on_long_press(move |watch: &mut Watch, _, tx| expand(watch, index, tx))
        .on_secondary_press(move |watch: &mut Watch, _, tx| expand(watch, index, tx))
        .on_key(move |watch: &mut Watch, event, tx| {
            if event.key == Key::ContextMenu || (event.key == Key::Function(10) && event.mods.shift)
            {
                expand(watch, index, tx);
                return true;
            }
            false
        });
    el().w(width).child(card).child(
        navigation::toolbar_icon(&icons::OUTLINE_EXPAND, "معاينة أحدث الأعمال")
            .on_press(move |watch: &mut Watch, tx: &mut Tx| expand(watch, index, tx))
            .build(theme)
            .key(format!("{key}-preview"))
            .pin(None, Some(5.0), Some(5.0), None),
    )
}

fn expand(watch: &mut Watch, index: usize, tx: &mut Tx) {
    if !watch.busy {
        watch.library_preview = Some(index);
        tx.unclipped_flights();
        tx.animated();
    }
}

fn close_preview(watch: &mut Watch, tx: &mut Tx) {
    watch.library_preview = None;
    tx.unclipped_flights();
    tx.animated();
}

fn poster_face(watch: &Watch, index: usize, poster: &Poster, width: f32, theme: &Kit) -> El {
    let radius = theme.radius.sm;
    el().size(width, width * 1.5)
        .radius(radius)
        .clip_rounded(radius)
        .matched(format!("library-{index}-{}", poster.id))
        .matched_motion(cards::PREVIEW_FLIGHT)
        .children(artwork::cached(watch, poster.poster_id, 384).map(|image| {
            el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                .pixels_fit(image.pixels(), SurfaceFit::Fill)
        }))
        .a11y_hidden()
}

fn open_library(watch: &mut Watch, index: usize) {
    watch.follow(Destination::Browse(Browse {
        number: 1,
        options: QueryOptions::library(index),
        ..Default::default()
    }));
}

pub fn preview(watch: &Watch, width: f32, height: f32, theme: &Kit, overlays: &mut Vec<El>) {
    let Some(index) = watch.library_preview else {
        return;
    };
    let Some(library) = watch
        .libraries
        .as_ref()
        .and_then(|data| data.as_ref().ok())
        .and_then(|data| data.get(SCOPES[index]))
    else {
        return;
    };
    let posters: Vec<_> = library
        .posters
        .iter()
        .filter(|poster| poster.poster_id.is_some())
        .collect();
    if posters.is_empty() {
        return;
    }
    let gap = (width * 0.035).clamp(12.0, 28.0);
    let tile = ((width - 32.0 - gap * (posters.len() - 1) as f32) / posters.len() as f32)
        .min(((height - 140.0) / 1.5).max(1.0))
        .min(260.0);
    let key = library_key(index);
    Dialog::new("library-preview")
        .open(true)
        .label(LIBRARIES[index])
        .focus_return(&key)
        .on_close_tx(close_preview)
        .scrim(
            el().fill(Color::BLACK.alpha(0.78))
                .transition(Transition::opacity())
                .transition_motion(cards::PREVIEW_FADE, cards::PREVIEW_FADE),
        )
        .content(
            col()
                .items_center()
                .gap(12.0)
                .child(
                    row()
                        .gap(gap)
                        .center_y()
                        .children(posters.into_iter().map(|poster| {
                            let id = poster.id;
                            theme.interactive(
                                el().size(tile, tile * 1.5)
                                    .radius(theme.radius.md)
                                    .hover_scale(1.045)
                                    .press_scale(0.965)
                                    .focus_ring(2.0, 3.0, Color::WHITE.alpha(0.8))
                                    .key(format!("library-preview-{id}"))
                                    .role("button")
                                    .focusable(true)
                                    .label(&poster.title)
                                    .child(poster_face(watch, index, poster, tile, theme))
                                    .on_press(move |watch: &mut Watch| {
                                        watch.selected_catalog_card = Some(library_key(index));
                                        watch.follow(Destination::Work(id));
                                    }),
                            )
                        })),
                )
                .child(
                    col()
                        .items_center()
                        .gap(3.0)
                        .child(
                            label(LIBRARIES[index], theme)
                                .font(rune::TextStyle::new(20.0, 600.0).lh(26.0))
                                .color(Color::WHITE)
                                .align(rune::Align::Center)
                                .role("heading"),
                        )
                        .child(
                            label(format!("{} عمل", library.total), theme)
                                .color(Color::WHITE.alpha(0.80)),
                        ),
                )
                .child(
                    row()
                        .center_y()
                        .gap(8.0)
                        .child(
                            nahhas_ui::primary(
                                "افتح الفئة",
                                nahhas_ui::kit(true),
                                watch.busy,
                                move |watch: &mut Watch| {
                                    watch.selected_catalog_card = Some(library_key(index));
                                    open_library(watch, index);
                                },
                            )
                            .key("library-preview-open"),
                        )
                        .child(
                            nahhas_ui::quiet("إغلاق")
                                .on_press(close_preview)
                                .build(nahhas_ui::kit(true))
                                .key("library-preview-close"),
                        ),
                ),
        )
        .build(overlays);
}

fn discovery_card(section: Section, title: &str, detail: &str, accent: Color, theme: &Kit) -> El {
    let (key, _, glyph) = section.display();
    theme.interactive(
        col()
            .key(key)
            .w(0.0)
            .grow(1.0)
            .min_h(108.0)
            .padding(12.0)
            .gap(7.0)
            .radius(theme.radius.lg)
            .fill(theme.c.layer_01)
            .border(1.0, theme.c.border_muted)
            .role("button")
            .focusable(true)
            .label(title)
            .description(detail)
            .hover_group()
            .child(
                row()
                    .w_full()
                    .center_y()
                    .justify_between()
                    .child(
                        row()
                            .size(34.0, 34.0)
                            .radius(theme.radius.md)
                            .center()
                            .fill(theme.on(accent.alpha(0.22), theme.c.layer_02))
                            .group_scale(1.10)
                            .child(icon(glyph, 19.0).color(theme.c.text_strong).a11y_hidden()),
                    )
                    .child(
                        icon(&icons::ARROW_LEFT, 16.0)
                            .color(theme.c.icon_muted)
                            .a11y_hidden(),
                    ),
            )
            .child(label(title, theme).font(theme.ty.body_medium))
            .child(muted(detail, theme).font(theme.caption()))
            .on_press(move |watch: &mut Watch| {
                watch.selected_catalog_card = Some(key.into());
                watch.follow(section.destination());
            }),
    )
}
