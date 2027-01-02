use nahhas_ui::{heading, icons, label, muted};
use rune::{El, SurfaceFit, col, el, icon, row};
use rune_kit::{Kit, SegmentedControl};
use serde::Deserialize;
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::{Destination, WorkSummary},
    connection::{CheckError, Session},
};

#[derive(Clone, Copy)]
pub struct Query {
    media: usize,
    page: u64,
}

impl Default for Query {
    fn default() -> Self {
        Self { media: 0, page: 1 }
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Page {
    items: Vec<Item>,
    total: u64,
    page_size: u64,
}

#[derive(Deserialize)]
struct Item {
    work: WorkSummary,
    trailer: Trailer,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Trailer {
    id: Uuid,
    title: String,
    youtube_video_id: String,
}

impl Query {
    pub fn load(self, session: &Session) -> Result<Page, CheckError> {
        let page = self.page.to_string();
        let mut params = vec![("page", page.as_str())];
        if self.media != 0 {
            params.push(("media", ["", "music", "trailer"][self.media]));
        }
        session.get("/api/v1/catalog/trailers", &params)
    }
}

pub fn view(watch: &Watch, query: Query, page: &Page, width: f32, theme: &Kit) -> El {
    let columns = if width >= 850.0 {
        3
    } else if width >= 510.0 {
        2
    } else {
        1
    };
    let card_width = crate::cards::column_width(width, columns);
    let media = SegmentedControl::new(&["الكل", "الأغاني والشارات", "الإعلانات"], Some(query.media))
        .fit()
        .on_pick(|watch: &mut Watch, media, _| {
            watch.load(Destination::Trailers(Query { media, page: 1 }));
        })
        .build(theme);
    let step = |title, number| {
        nahhas_ui::button(title, theme, move |watch: &mut Watch| {
            watch.load(Destination::Trailers(Query {
                page: number,
                ..query
            }));
        })
    };
    col()
        .key("trailers-page")
        .w_full()
        .gap(14.0)
        .child(heading("الشارات والإعلانات", theme))
        .child(
            row()
                .w_full()
                .gap(8.0)
                .center_y()
                .flex_wrap()
                .justify_between()
                .child(media)
                .child(muted(format!("{} مقطع", page.total), theme)),
        )
        .children(
            page.items
                .is_empty()
                .then(|| muted("لا توجد مقاطع في هذه الفئة.", theme)),
        )
        .children(page.items.chunks(columns).map(|items| {
            row().w_full().gap(12.0).children(items.iter().map(|item| {
                let name = if item.trailer.title.trim().is_empty() {
                    item.work.title()
                } else {
                    &item.trailer.title
                };
                let url = crate::search::video_url(&item.trailer.youtube_video_id);
                let back = item.work.banner.or(item.work.poster).map(|art| art.id);
                theme.interactive(
                    col()
                        .w(card_width)
                        .gap(5.0)
                        .radius(theme.radius.lg)
                        .clip_rounded(theme.radius.lg)
                        .fill(theme.c.layer_01)
                        .border(1.0, theme.c.border_muted)
                        .hover_group()
                        .role("button")
                        .label(name)
                        .description("افتح المقطع في يوتيوب")
                        .key(format!("trailer-{}", item.trailer.id))
                        .disabled(url.is_none())
                        .child(
                            row()
                                .w_full()
                                .h((card_width * 0.48).clamp(74.0, 160.0))
                                .clip_rounded(0.0)
                                .center()
                                .fill(theme.c.layer_02)
                                .children(artwork::cached(watch, back, 384).map(|image| {
                                    el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                                        .pixels_fit(image.pixels(), SurfaceFit::Fill)
                                }))
                                .child(
                                    row()
                                        .size(42.0, 42.0)
                                        .center()
                                        .radius(21.0)
                                        .fill(rune::Color::BLACK.alpha(0.75))
                                        .group_scale(1.12)
                                        .child(
                                            icon(&icons::OUTLINE_VIDEO, 21.0)
                                                .color(rune::Color::WHITE),
                                        ),
                                )
                                .a11y_hidden(),
                        )
                        .child(
                            col()
                                .w_full()
                                .gap(2.0)
                                .padding(9.0)
                                .child(label(name, theme).font(theme.ty.body_medium).truncate())
                                .child(
                                    muted(item.work.title(), theme)
                                        .font(theme.caption())
                                        .truncate(),
                                ),
                        )
                        .on_press(move |_: &mut Watch, tx: &mut rune::Tx| {
                            if let Some(url) = &url {
                                let _ = tx.open_url(url);
                            }
                        }),
                )
            }))
        }))
        .child(
            row()
                .gap(8.0)
                .children((query.page > 1).then(|| step("السابق", query.page - 1)))
                .children(
                    (query.page * page.page_size < page.total)
                        .then(|| step("التالي", query.page + 1)),
                ),
        )
}
