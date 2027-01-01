use nahhas_ui::{button, field, heading, icons, label, muted, primary};
use rune::{
    Color, Cx, Direction, El, Icon, Latest, ScrollSpec, SurfaceFit, TextEdit, TextStyle, Waker,
    col, el, icon, row,
};
use rune_kit::{
    Button, ButtonSkin, ButtonVariant, ControlSize, IconButton, IconButtonVariant, Kit, Sheet,
    SheetDesktopPresentation, SheetDetent, SheetState,
};
use serde::Deserialize;
use uuid::Uuid;

mod ratings;

use crate::{
    Watch, artwork,
    cards::{self, Card},
    catalog::{
        Change, Episode, Installment, Page, Recommendations, ViewerState, WorkDetail,
        assigned_artwork, episode_label,
    },
    catalog_view,
    connection::{CheckError, Session},
    sources::Target,
    view::media,
};

#[derive(Clone, Copy)]
enum Panel {
    Details,
    Rating,
    Guide,
}

impl Panel {
    fn label(self) -> &'static str {
        match self {
            Self::Details => "تفاصيل العمل",
            Self::Rating => "التقييم",
            Self::Guide => "دليل الوالدين",
        }
    }

    fn key(self) -> &'static str {
        match self {
            Self::Details => "work-details",
            Self::Rating => "work-rating",
            Self::Guide => "work-guide",
        }
    }
}

#[derive(Default)]
pub struct State {
    sheet: SheetState,
    panel: Option<Panel>,
    pub scroll_y: f32,
    pub return_episode: Option<Uuid>,
    newest_first: bool,
    show_all: bool,
    rating_part: Option<Uuid>,
    discussion_open: bool,
    pub recommendations: Option<Recommendations>,
    suggested: Latest<Result<Recommendations, CheckError>>,
    discussion: Option<Result<Activity, CheckError>>,
    activity: Latest<Result<Activity, CheckError>>,
    posting: Latest<Result<(), CheckError>>,
    comment: TextEdit,
    spoiler: bool,
    reply_to: Option<Uuid>,
    revealed: Option<Uuid>,
    post_failed: bool,
}

impl State {
    pub fn set_waker(&mut self, waker: Waker) {
        self.suggested.set_waker(waker.clone());
        self.activity.set_waker(waker.clone());
        self.posting.set_waker(waker);
    }

    pub fn reset(&mut self) {
        drop(self.sheet.close());
        self.panel = None;
        self.scroll_y = 0.0;
        self.return_episode = None;
        self.newest_first = false;
        self.show_all = false;
        self.rating_part = None;
        self.discussion_open = false;
        self.recommendations = None;
        self.suggested.cancel();
        self.discussion = None;
        self.activity.cancel();
        self.posting.cancel();
        self.comment = TextEdit::default();
        self.spoiler = false;
        self.reply_to = None;
        self.revealed = None;
        self.post_failed = false;
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Activity {
    work_id: Uuid,
    page: u32,
    page_size: u32,
    total: u32,
    items: Vec<Comment>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Comment {
    id: Uuid,
    kind: String,
    author: Author,
    body: Option<String>,
    contains_spoilers: bool,
    rating: Option<u32>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Author {
    display_name: String,
}

impl Watch {
    pub fn open_work_unit(&mut self, target: Target) {
        self.installment = Some(target.installment_id);
        if self.episode.is_none() {
            self.work_ui.return_episode = target.episode_id;
        }
        self.episode = target.episode_id;
        self.sources = None;
    }

    pub fn load_work_recommendations(&mut self, id: Uuid) {
        if let Some(session) = self.session.clone() {
            self.work_ui.suggested.request(session, move |session| {
                session.get(
                    "/api/v1/catalog/recommendations",
                    &[("workId", &id.to_string())],
                )
            });
        }
    }

    pub fn poll_work(&mut self) -> bool {
        let mut changed = false;
        if let Some(result) = self.work_ui.suggested.take() {
            self.work_ui.recommendations = result.ok();
            changed = true;
        }
        if let Some(result) = self.work_ui.activity.take() {
            self.work_ui.discussion = Some(result);
            changed = true;
        }
        if let Some(result) = self.work_ui.posting.take() {
            self.work_ui.post_failed = result.is_err();
            if result.is_ok() {
                self.work_ui.comment = TextEdit::default();
                self.work_ui.spoiler = false;
                self.work_ui.reply_to = None;
                self.load_discussion(1);
            }
            changed = true;
        }
        changed
    }

    fn discussion_context(&self) -> Option<(Uuid, Session)> {
        let Some(Page::Work(detail, _)) = &self.page else {
            return None;
        };
        Some((detail.work.id, self.session.clone()?))
    }

    fn load_discussion(&mut self, page: u32) {
        if let Some((id, session)) = self.discussion_context() {
            self.work_ui.activity.request(session, move |session| {
                let result: Activity = session.get(
                    &format!("/api/v1/works/{id}/activity"),
                    &[("page", &page.to_string())],
                )?;
                if result.work_id != id || result.page != page {
                    return Err(CheckError::InvalidResponse);
                }
                Ok(result)
            });
        }
    }

    fn post_comment(&mut self) {
        let state = &self.work_ui;
        let body = state.comment.text.trim();
        if body.is_empty() || body.chars().count() > 1200 || state.posting.is_busy() {
            return;
        }
        if let Some((id, session)) = self.discussion_context() {
            let data = serde_json::json!({
                "action": "create", "body": body,
                "containsSpoilers": state.spoiler, "parentId": state.reply_to
            });
            self.work_ui.post_failed = false;
            self.work_ui.posting.request(session, move |session| {
                session.get_json::<serde_json::Value>(
                    session
                        .request(
                            reqwest::Method::POST,
                            &format!("/api/v1/works/{id}/comments"),
                        )
                        .json(&data),
                )?;
                Ok(())
            });
        }
    }

    fn open_work_panel(&mut self, panel: Panel) {
        self.work_ui.panel = Some(panel);
        drop(self.work_ui.sheet.open_at(SheetDetent::Large));
    }

    fn open_discussion(&mut self, tx: &mut rune::Tx) {
        self.work_ui.discussion_open = true;
        if self.work_ui.discussion.is_none() && !self.work_ui.activity.is_busy() {
            self.load_discussion(1);
        }
        tx.scroll_into_view("work-discussion-heading");
    }
}

pub fn view(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    [width, height]: [f32; 2],
    theme: &Kit,
) -> El {
    let part = detail
        .installments
        .iter()
        .find(|part| Some(part.id) == watch.installment)
        .or_else(|| detail.installments.first());
    if let Some(part) = part
        && let Some(index) = part
            .episodes
            .iter()
            .position(|episode| Some(episode.id) == watch.episode)
    {
        return episode_page(watch, detail, state, part, index, width, theme);
    }
    let gutter = if width >= 920.0 { 40.0 } else { 16.0 };
    col()
        .key("work-page")
        .w_full()
        .pb(34.0)
        .fill(theme.c.page)
        .child(hero(
            watch,
            detail,
            state,
            part,
            [width, height, gutter],
            theme,
        ))
        .child(overview(watch, detail, state, part, width, gutter, theme))
        .child(catalog_view::work_shelves(watch, detail, width, theme))
}

fn target(work: Uuid, part: &Installment, episode_id: Option<Uuid>) -> Target {
    Target {
        work,
        installment_id: part.id,
        episode_id,
    }
}

fn hero(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    part: Option<&Installment>,
    [width, height, gutter]: [f32; 3],
    theme: &Kit,
) -> El {
    let work = &detail.work;
    let dark = nahhas_ui::kit(true);
    let wide = width >= 920.0;
    let banner = artwork::cached(watch, work.banner.map(|art| art.id), 1280);
    let banner_ready = banner.as_ref().is_some_and(|image| image.size().is_some());
    let poster = (!banner_ready)
        .then(|| artwork::cached(watch, work.poster.map(|art| art.id), 640))
        .flatten();
    let logo = artwork::cached(watch, work.logo.map(|art| art.id), 640);
    let logo_size = logo.as_ref().and_then(|image| image.size());
    let logo_height = if wide { 125.0 } else { 84.0 };
    let logo_width = (width * 0.58).min(if wide { 345.0 } else { 235.0 });
    let title_size = if wide { 49.0 } else { 32.0 };
    let title = if let (Some(image), Some([w, h])) = (&logo, logo_size) {
        el().key("work-logo")
            .w((logo_height * w as f32 / h as f32).min(logo_width))
            .h(logo_height)
            .pixels_fit(image.pixels(), SurfaceFit::Fit)
            .role("img")
            .label(work.title())
    } else {
        label(work.title(), dark)
            .key("work-title")
            .font(TextStyle::new(title_size, 600.0).lh(title_size * 1.24))
            .color(Color::WHITE)
            .role("heading")
            .max_lines(3)
    };
    let units = state.units().filter(|(_, unit)| unit.is_released);
    let selected_film = part
        .filter(|part| {
            part.kind
                .as_deref()
                .is_some_and(|kind| matches!(kind, "movie" | "special"))
        })
        .and_then(|part| {
            units
                .clone()
                .find(|(unit, _)| unit.installment_id == part.id)
        });
    let next = selected_film.or_else(|| {
        units
            .clone()
            .find(|(_, unit)| !unit.is_played && unit.position_seconds > 0)
            .or_else(|| units.clone().find(|(_, unit)| !unit.is_played))
            .or_else(|| units.clone().next())
    });
    let watched = units.clone().filter(|(_, unit)| unit.is_played).count();
    let released = units.count();
    let favorite = state.is_favorite;
    let id = work.id;
    let episodes: usize = detail
        .installments
        .iter()
        .map(|part| part.episodes.len())
        .sum();
    let facts = [
        work.age.as_deref().map(age_label),
        work.release_year.map(|year| year.to_string()),
        if episodes > 0 {
            Some(format!("{episodes} حلقة"))
        } else {
            part.and_then(|part| part.runtime_minutes)
                .map(|minutes| format!("{minutes} دقيقة"))
        },
    ];
    let favorite_title = if favorite {
        "إزالة من المفضلة"
    } else {
        "إضافة إلى المفضلة"
    };
    let next_caption = next.and_then(|(target, _)| {
        let part = detail
            .installments
            .iter()
            .find(|part| part.id == target.installment_id)?;
        Some(
            target
                .episode_id
                .and_then(|id| part.episodes.iter().find(|episode| episode.id == id))
                .map_or_else(|| part.title.clone(), episode_title),
        )
    });
    let identity = col()
        .key("work-identity")
        .gap(10.0)
        .items_start()
        .children(logo.as_ref().filter(|_| logo_size.is_none()).map(|image| {
            el().pin(Some(0.0), Some(0.0), None, None)
                .size(1.0, 1.0)
                .pixels_fit(image.pixels(), SurfaceFit::Fit)
                .opacity(0.0)
                .a11y_hidden()
        }))
        .child(title)
        .child(
            row().gap(6.0).flex_wrap().children(
                facts
                    .into_iter()
                    .flatten()
                    .map(|fact| badge(fact, dark, Color::BLACK.alpha(0.34))),
            ),
        )
        .children((!detail.genres.is_empty()).then(|| {
            row().key("work-genres").gap(6.0).flex_wrap().children(
                detail
                    .genres
                    .iter()
                    .take(5)
                    .map(|genre| badge(genre_name(genre), dark, dark.c.layer_01.alpha(0.88))),
            )
        }))
        .child(
            row()
                .key("work-actions")
                .gap(8.0)
                .center_y()
                .flex_wrap()
                .children(next.map(|(target, unit)| {
                    let title = if !unit.is_played && unit.position_seconds > 0 {
                        "تابع المشاهدة"
                    } else if target.episode_id.is_some() && watched > 0 && !unit.is_played {
                        "الحلقة التالية"
                    } else {
                        "شاهد الآن"
                    };
                    let skin = ButtonSkin::for_variant(dark, ButtonVariant::Contrast)
                        .fill(Color::WHITE)
                        .ink(Color::BLACK)
                        .icon(Color::BLACK)
                        .sheen(None);
                    Button::new(title)
                        .control_size(ControlSize::ExtraLarge)
                        .skin(skin)
                        .leading_with(|color| {
                            icon(&icons::OUTLINE_VIDEO, 17.0).color(color).a11y_hidden()
                        })
                        .disabled(watch.busy)
                        .on_press(move |watch: &mut Watch| watch.select_playback_source(target))
                        .build(dark)
                        .radius(24.0)
                        .key("work-play")
                }))
                .child(
                    pill("نقاش العائلة", &icons::COMMENT, dark)
                        .on_press(Watch::open_discussion)
                        .build(dark)
                        .radius(22.0)
                        .key("work-discussion"),
                )
                .child(
                    IconButton::new(if favorite {
                        &icons::CHECK
                    } else {
                        &FAVORITE_ICON
                    })
                    .label(favorite_title)
                    .variant(IconButtonVariant::Neutral)
                    .control_size(ControlSize::ExtraLarge)
                    .disabled(watch.busy)
                    .on_press(move |watch: &mut Watch| {
                        watch.change(Change::Favorite(id, !favorite))
                    })
                    .build(dark)
                    .radius(24.0)
                    .key(if favorite { "unfavorite" } else { "favorite" }),
                ),
        );
    let status = viewing_card(detail, next_caption, watched, released, dark);
    let copy = if wide {
        row()
            .w_full()
            .gap(20.0)
            .items_end()
            .child(identity.w(0.0).grow(1.0).min_w(0.0))
            .child(status.w(304.0))
    } else {
        col()
            .w_full()
            .gap(14.0)
            .child(identity.w_full())
            .child(status.w_full().max_w(360.0))
    };
    let minimum = if wide {
        (height * 0.82).clamp(480.0, 890.0)
    } else {
        (width * 1.12).clamp(380.0, 610.0)
    };
    let bg = theme.c.page;
    let shade = Color::BLACK;
    col()
        .key("work-hero")
        .w_full()
        .min_h(minimum)
        .justify_end()
        .clip_rounded(0.0)
        .fill(dark.c.page)
        .children(poster.map(|image| {
            hero_layer()
                .key("work-hero-poster")
                .pixels_fit(image.pixels(), SurfaceFit::Fill)
        }))
        .children(banner.map(|image| {
            hero_layer()
                .key(if banner_ready {
                    "work-hero-banner"
                } else {
                    "work-hero-banner-loading"
                })
                .pixels_fit(image.pixels(), SurfaceFit::Fill)
        }))
        .children(wide.then(|| {
            hero_layer().linear_gradient(
                std::f32::consts::FRAC_PI_2,
                [
                    (0.0, shade.alpha(0.16)),
                    (0.42, shade.alpha(0.02)),
                    (1.0, shade.alpha(0.66)),
                ],
            )
        }))
        .child(hero_layer().linear_gradient(
            std::f32::consts::PI,
            [
                (0.0, shade.alpha(0.15)),
                (0.32, shade.alpha(0.0)),
                (0.73, shade.alpha(0.56)),
                (0.91, dark.c.page.alpha(0.95)),
                (1.0, bg),
            ],
        ))
        .children((!watch.history.is_empty()).then(|| {
            row()
                .pin(Some(gutter), Some(16.0), Some(gutter), None)
                .items_start()
                .child(
                    pill("رجوع", &icons::ARROW_RIGHT, dark)
                        .on_press(Watch::back)
                        .build(dark)
                        .radius(22.0)
                        .key("page-back"),
                )
        }))
        .child(
            copy.px(gutter)
                .pt(if wide {
                    72.0
                } else {
                    (width * 0.55).clamp(150.0, 250.0)
                })
                .pb(if wide { 52.0 } else { 26.0 }),
        )
}

static FAVORITE_ICON: Icon = Icon {
    name: "favorite",
    view: 16.0,
    body: r#"<path d="m8 13-5-4.8C-.2 5 4.1 1.2 8 5.2c3.9-4 8.2-.2 5 3L8 13Z" fill="none" stroke="currentColor" stroke-linejoin="round"/>"#,
};

fn hero_layer() -> El {
    el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
        .a11y_hidden()
}

fn badge(title: impl Into<String>, theme: &Kit, fill: Color) -> El {
    row()
        .px(10.0)
        .py(3.0)
        .radius(18.0)
        .fill(fill)
        .border(1.0, theme.c.border_muted)
        .child(label(title, theme).font(theme.ty.body_medium))
}

fn pill(title: &str, glyph: &'static Icon, theme: &Kit) -> Button {
    Button::new(title)
        .control_size(ControlSize::Large)
        .skin(
            ButtonSkin::for_variant(theme, ButtonVariant::Neutral)
                .fill(theme.c.layer_02.alpha(0.94)),
        )
        .leading_with(move |color| icon(glyph, 16.0).color(color).a11y_hidden())
}

fn viewing_card(
    detail: &WorkDetail,
    next: Option<String>,
    watched: usize,
    released: usize,
    theme: &Kit,
) -> El {
    let score = detail.work.score.as_ref().and_then(|score| score.points());
    let complete = released > 0 && watched == released;
    col()
        .key("work-viewing-card")
        .gap(10.0)
        .padding(14.0)
        .radius(20.0)
        .fill(theme.c.layer_01.alpha(0.95))
        .border(1.0, theme.c.border_muted)
        .children(next.map(|next| {
            col()
                .w_full()
                .gap(2.0)
                .child(muted(
                    if complete {
                        "اكتملت المشاهدة"
                    } else {
                        "التالي للمشاهدة"
                    },
                    theme,
                ))
                .child(label(next, theme).font(theme.ty.body_medium).max_lines(2))
        }))
        .children((released > 0).then(|| {
            col()
                .w_full()
                .gap(6.0)
                .child(muted(format!("شوهد {watched} من {released}"), theme))
                .child(meter(
                    watched as f32 / released as f32,
                    Color::srgb(0x71d7a6),
                    theme,
                ))
        }))
        .child(
            row()
                .w_full()
                .gap(6.0)
                .flex_wrap()
                .child(
                    pill(Panel::Details.label(), &icons::INFO, theme)
                        .on_press(|watch: &mut Watch| watch.open_work_panel(Panel::Details))
                        .build(theme)
                        .radius(18.0)
                        .key(Panel::Details.key()),
                )
                .children(score.map(|score| {
                    Button::new(Panel::Rating.label())
                        .variant(ButtonVariant::Outline)
                        .leading(score_badge(score))
                        .control_size(ControlSize::Large)
                        .on_press(|watch: &mut Watch| watch.open_work_panel(Panel::Rating))
                        .build(theme)
                        .radius(18.0)
                        .key(Panel::Rating.key())
                })),
        )
}

fn score_badge(score: u8) -> El {
    let color = match score {
        90..=100 => 0x8ed2ff,
        78..=89 => 0x71d7a6,
        _ => 0xf1c576,
    };
    el().size(24.0, 24.0)
        .center()
        .radius(12.0)
        .fill(Color::srgb(color))
        .child(label(score.to_string(), nahhas_ui::kit(false)).color(Color::BLACK))
}

fn episode_title(episode: &Episode) -> String {
    episode
        .title
        .as_deref()
        .filter(|title| !title.trim().is_empty())
        .map(str::to_owned)
        .unwrap_or_else(|| episode_label(&episode.number))
}

fn overview(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    part: Option<&Installment>,
    width: f32,
    gutter: f32,
    theme: &Kit,
) -> El {
    let content_width = (width - gutter * 2.0).max(1.0);
    let wide = content_width >= 850.0;
    let side_width = (content_width * 0.21).clamp(220.0, 275.0);
    let main_width = if wide {
        content_width - side_width - 24.0
    } else {
        content_width
    };
    let tags = detail
        .tones
        .iter()
        .chain(&detail.tags)
        .take(8)
        .collect::<Vec<_>>();
    let main = col()
        .gap(20.0)
        .min_w(0.0)
        .children((!detail.work.summary.trim().is_empty()).then(|| {
            label(&detail.work.summary, theme).key("work-summary").font(
                TextStyle::new(if wide { 21.0 } else { 17.0 }, 400.0).lh(if wide {
                    33.0
                } else {
                    26.0
                }),
            )
        }))
        .children((!tags.is_empty()).then(|| {
            row().gap(6.0).flex_wrap().children(
                tags.into_iter()
                    .map(|tag| badge(detail_name(tag), theme, theme.c.layer_01)),
            )
        }));
    let selected = part.map(|part| releases(watch, detail, state, part, main_width, theme));
    let body = if wide {
        row()
            .w_full()
            .gap(24.0)
            .items_start()
            .child(main.w(0.0).grow(1.0).children(selected))
            .child(guide_card(detail, theme).w(side_width))
    } else {
        main.w_full()
            .child(
                row()
                    .w_full()
                    .gap(8.0)
                    .center_y()
                    .flex_wrap()
                    .child(guide_button(theme))
                    .children(
                        detail
                            .work
                            .age
                            .as_deref()
                            .map(|age| badge(age_label(age), theme, theme.c.layer_02)),
                    ),
            )
            .children(selected)
    };
    col()
        .key("work-overview")
        .w_full()
        .px(gutter)
        .pt(12.0)
        .gap(28.0)
        .child(body)
        .child(discussion_section(&watch.work_ui, theme))
}

fn guide_card(detail: &WorkDetail, theme: &Kit) -> El {
    col()
        .key("work-guide-card")
        .padding(14.0)
        .gap(11.0)
        .radius(18.0)
        .fill(theme.c.layer_01)
        .border(1.0, theme.c.border_muted)
        .child(
            row()
                .w_full()
                .gap(5.0)
                .center_y()
                .justify_between()
                .child(
                    label(Panel::Guide.label(), theme)
                        .font(TextStyle::new(19.0, 600.0).lh(26.0))
                        .role("heading"),
                )
                .children(
                    detail
                        .work
                        .age
                        .as_deref()
                        .map(|age| badge(age_label(age), theme, theme.c.layer_02)),
                ),
        )
        .children(audience(detail).map(|audience| muted(audience, theme)))
        .children(
            risks(detail)
                .into_iter()
                .map(|(name, value)| risk_row(name, value, theme)),
        )
        .child(guide_button(theme))
}

fn guide_button(theme: &Kit) -> El {
    pill("تفاصيل دليل الوالدين", &icons::SHIELD, theme)
        .on_press(|watch: &mut Watch| watch.open_work_panel(Panel::Guide))
        .build(theme)
        .radius(20.0)
        .key(Panel::Guide.key())
}

fn detail_name(value: &crate::catalog::DetailLabel) -> &str {
    value
        .label_ar
        .as_deref()
        .map(str::trim)
        .filter(|label| !label.is_empty())
        .unwrap_or(&value.label_en)
}

fn genre_name(genre: &crate::catalog::DetailLabel) -> &str {
    let name = detail_name(genre);
    if !name.eq_ignore_ascii_case(&genre.slug) {
        return name;
    }
    match genre.slug.as_str() {
        "action" => "أكشن",
        "adventure" => "مغامرة",
        "comedy" => "كوميديا",
        "crime" => "جريمة",
        "drama" => "دراما",
        "fantasy" => "فانتازيا",
        "historical" => "تاريخي",
        "horror" => "رعب",
        "mecha" => "ميكا",
        "music" => "موسيقى",
        "mystery" => "غموض",
        "psychological" => "نفسي",
        "romance" => "رومانسي",
        "science-fiction" => "خيال علمي",
        "slice-of-life" => "شريحة من الحياة",
        "sports" => "رياضة",
        "supernatural" => "خارق للطبيعة",
        "thriller" => "إثارة",
        "war" => "حرب",
        _ => name,
    }
}

fn releases(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    part: &Installment,
    width: f32,
    theme: &Kit,
) -> El {
    let work = detail.work.id;
    let newest = watch.work_ui.newest_first;
    let columns = ((width + 14.0) / 230.0).floor().clamp(1.0, 4.0) as usize;
    let initial = columns * 3;
    let is_season = part.kind.as_deref() == Some("season") || !part.episodes.is_empty();
    let tabs = row()
        .gap(5.0)
        .flex_wrap()
        .children(detail.installments.iter().map(|entry| {
            let id = entry.id;
            Button::new(&entry.title)
                .variant(if id == part.id {
                    ButtonVariant::Neutral
                } else {
                    ButtonVariant::GhostMuted
                })
                .pressed(id == part.id)
                .on_press(move |watch: &mut Watch| {
                    if watch.installment != Some(id) {
                        watch.open_work_unit(Target {
                            work,
                            installment_id: id,
                            episode_id: None,
                        });
                        watch.work_ui.show_all = false;
                    }
                })
                .build(theme)
                .radius(16.0)
                .key(format!("installment-{id}"))
        }));
    let mut toolbar = row()
        .key("work-release-toolbar")
        .w_full()
        .center_y()
        .justify_between()
        .gap(10.0)
        .flex_wrap()
        .child(
            row()
                .gap(10.0)
                .center_y()
                .flex_wrap()
                .child(
                    label(
                        if is_season {
                            "الحلقات"
                        } else {
                            "الإصدارات"
                        },
                        theme,
                    )
                    .font(TextStyle::new(22.0, 600.0).lh(30.0))
                    .role("heading"),
                )
                .child(tabs),
        );
    if part.episodes.len() > 1 {
        toolbar = toolbar.child(
            pill(
                if newest {
                    "الأحدث أولًا"
                } else {
                    "الأقدم أولًا"
                },
                &icons::CHECKLIST,
                theme,
            )
            .on_press(|watch: &mut Watch| watch.work_ui.newest_first = !watch.work_ui.newest_first)
            .build(theme)
            .radius(20.0)
            .key("work-episode-order"),
        );
    }
    let mut section = col()
        .key("releases")
        .w_full()
        .gap(16.0)
        .child(
            el().w_full()
                .h(1.0)
                .fill(theme.c.border_muted)
                .a11y_hidden(),
        )
        .child(toolbar);
    let art = part
        .artwork
        .iter()
        .find(|art| art.role == "poster" && art.is_primary)
        .or_else(|| part.artwork.iter().find(|art| art.role == "poster"))
        .map(|art| art.id)
        .or(detail.work.poster.map(|art| art.id));
    let units = state
        .units()
        .filter(|(target, unit)| target.installment_id == part.id && unit.is_released);
    let released = units.clone().count();
    let watched = units.filter(|(_, unit)| unit.is_played).count();
    let summary = part.summary.trim();
    let details = col()
        .grow(1.0)
        .w(0.0)
        .min_w(0.0)
        .gap(6.0)
        .child(
            label(&part.title, theme)
                .font(TextStyle::new(22.0, 600.0).lh(28.0))
                .role("heading"),
        )
        .child(
            row()
                .w_full()
                .gap(6.0)
                .center_y()
                .flex_wrap()
                .children(
                    part.status
                        .as_deref()
                        .and_then(status_label)
                        .map(|status| badge(status, theme, theme.c.layer_02)),
                )
                .child(muted(
                    metadata(part.release_date.as_deref(), part.runtime_minutes, None),
                    theme,
                )),
        )
        .children(
            (!summary.is_empty() && summary != detail.work.summary.trim())
                .then(|| muted(summary, theme).max_lines(3)),
        )
        .children((released > 0).then(|| {
            col()
                .w_full()
                .gap(4.0)
                .child(muted(format!("شوهد {watched} من {released}"), theme))
                .child(meter(
                    watched as f32 / released as f32,
                    Color::srgb(0x57b98a),
                    theme,
                ))
        }));
    section = section.child(
        col()
            .key("work-release-card")
            .w_full()
            .padding(13.0)
            .radius(18.0)
            .fill(theme.c.layer_01)
            .border(1.0, theme.c.border_muted)
            .child(
                row()
                    .w_full()
                    .gap(12.0)
                    .items_start()
                    .children(art.map(|id| {
                        picture(watch, Some(id), 70.0, 105.0, theme).key("work-release-poster")
                    }))
                    .child(details),
            ),
    );
    if part.episodes.is_empty() {
        let unit = target(work, part, None);
        return section.child(if part.kind.as_deref() == Some("season") {
            muted("لا توجد حلقات في هذا الموسم بعد.", theme)
        } else if state.unit(unit).is_some_and(|unit| unit.is_released) {
            media(watch, unit, theme)
        } else {
            muted("هذا الإصدار غير متاح للمشاهدة بعد.", theme)
        });
    }
    let mut episodes = part.episodes.iter().collect::<Vec<_>>();
    if newest {
        episodes.reverse();
    }
    if !watch.work_ui.show_all {
        episodes.truncate(initial);
    }
    let tile_width = cards::column_width(width, columns);
    section
        .child(
            col()
                .w_full()
                .gap(16.0)
                .children(episodes.chunks(columns).map(|episodes| {
                    row()
                        .w_full()
                        .gap(cards::GAP)
                        .children(episodes.iter().map(|episode| {
                            let target = target(work, part, Some(episode.id));
                            let unit = state.unit(target);
                            let played = unit.is_some_and(|unit| unit.is_played);
                            let released = unit.is_some_and(|unit| unit.is_released);
                            col()
                                .w(tile_width)
                                .gap(3.0)
                                .child(Card::episode(episode, target, played).tile(
                                    watch,
                                    tile_width,
                                    Default::default(),
                                    theme,
                                ))
                                .children(
                                    (!episode.summary.trim().is_empty()).then(|| {
                                        muted(&episode.summary, theme).max_lines(2).px(3.0)
                                    }),
                                )
                                .children(released.then(|| {
                                    IconButton::new(&icons::CHECK)
                                        .label(if played {
                                            "إلغاء علامة المشاهدة"
                                        } else {
                                            "وضع علامة تمت المشاهدة"
                                        })
                                        .variant(if played {
                                            IconButtonVariant::Contrast
                                        } else {
                                            IconButtonVariant::GhostMuted
                                        })
                                        .control_size(ControlSize::Regular)
                                        .disabled(watch.busy)
                                        .on_press(move |watch: &mut Watch| {
                                            watch.change(Change::Watched(target, !played))
                                        })
                                        .build(theme)
                                        .radius(16.0)
                                        .key(format!("work-watch-{}", episode.id))
                                }))
                        }))
                })),
        )
        .children(
            (!watch.work_ui.show_all && part.episodes.len() > initial).then(|| {
                button(
                    &format!("عرض كل الحلقات ({})", part.episodes.len()),
                    theme,
                    |watch: &mut Watch| watch.work_ui.show_all = true,
                )
                .key("work-all-episodes")
            }),
        )
}

fn episode_page(
    watch: &Watch,
    detail: &WorkDetail,
    state: &ViewerState,
    part: &Installment,
    index: usize,
    width: f32,
    theme: &Kit,
) -> El {
    let episode = &part.episodes[index];
    let work = detail.work.id;
    let unit = target(work, part, Some(episode.id));
    let adjacent = |episode: &Episode, name: &str, key: &'static str| {
        let target = target(work, part, Some(episode.id));
        button(
            &format!("{name} · {}", episode_label(&episode.number)),
            theme,
            move |watch: &mut Watch| watch.open_work_unit(target),
        )
        .key(key)
    };
    let title = episode_title(episode);
    let art_width = width.min(950.0);
    let art = assigned_artwork(&episode.artwork, "still").or(detail.work.banner.map(|art| art.id));
    let has_sources = watch
        .sources
        .as_ref()
        .is_some_and(|choices| choices.target == unit);
    let released = state.unit(unit).is_some_and(|unit| unit.is_released);
    let strip = part
        .episodes
        .iter()
        .enumerate()
        .map(|(i, episode)| {
            let target = target(work, part, Some(episode.id));
            Button::new(episode_label(&episode.number))
                .variant(if i == index {
                    ButtonVariant::Contrast
                } else {
                    ButtonVariant::Outline
                })
                .on_press(move |watch: &mut Watch| watch.open_work_unit(target))
                .build(theme)
                .key(format!("episode-jump-{}", episode.id))
        })
        .collect();
    col()
        .key("episode-details")
        .w_full()
        .max_w(950.0)
        .gap(14.0)
        .child(
            row()
                .w_full()
                .center_y()
                .gap(8.0)
                .flex_wrap()
                .child(button("العودة إلى العمل", theme, Watch::back).key("episode-back"))
                .child(muted(
                    format!("{} · {}", detail.work.title(), part.title),
                    theme,
                )),
        )
        .child(picture(watch, art, art_width, art_width * 9.0 / 16.0, theme).key("episode-art"))
        .child(
            row()
                .w_full()
                .justify_between()
                .gap(6.0)
                .flex_wrap()
                .children(
                    index
                        .checked_sub(1)
                        .map(|i| adjacent(&part.episodes[i], "السابقة", "episode-previous")),
                )
                .children(
                    part.episodes
                        .get(index + 1)
                        .map(|episode| adjacent(episode, "التالية", "episode-next")),
                ),
        )
        .child(muted(episode_label(&episode.number), theme))
        .child(heading(&title, theme))
        .child(muted(
            metadata(
                episode.release_date.as_deref(),
                episode.runtime_minutes,
                None,
            ),
            theme,
        ))
        .children((!episode.summary.trim().is_empty()).then(|| label(&episode.summary, theme)))
        .children((!has_sources && released).then(|| {
            primary(
                "اختر مصدر المشاهدة",
                theme,
                watch.busy,
                move |watch: &mut Watch| watch.select_playback_source(unit),
            )
            .key("episode-play")
        }))
        .child(if released {
            media(watch, unit, theme)
        } else {
            muted("هذه الحلقة غير متاحة للمشاهدة بعد.", theme)
        })
        .child(heading(
            &format!("الحلقات · {} / {}", index + 1, part.episodes.len()),
            theme,
        ))
        .child(cards::strip("work-episode-strip", 0.0, strip))
}

fn picture(watch: &Watch, id: Option<Uuid>, width: f32, height: f32, theme: &Kit) -> El {
    let mut art = el()
        .w(width)
        .h(height)
        .radius(theme.radius.lg)
        .clip_rounded(theme.radius.lg)
        .fill(theme.c.layer_02)
        .a11y_hidden();
    if let Some(image) = artwork::cached(watch, id, width.ceil() as u32) {
        if image.size().is_some() {
            art = art.child(el().key("work-picture-ready").a11y_hidden());
        }
        art = art.pixels_fit(image.pixels(), SurfaceFit::Fill);
    }
    art
}

fn metadata(date: Option<&str>, minutes: Option<u32>, other: Option<&str>) -> String {
    [
        date.map(str::to_owned),
        minutes.map(|minutes| format!("{minutes} دقيقة")),
        other.map(str::to_owned),
    ]
    .into_iter()
    .flatten()
    .collect::<Vec<_>>()
    .join(" · ")
}

fn status_label(status: &str) -> Option<&'static str> {
    match status {
        "announced" | "planned" => Some("معلن"),
        "ongoing" | "airing" => Some("يُعرض الآن"),
        "completed" | "released" => Some("مكتمل"),
        "cancelled" => Some("ملغى"),
        _ => None,
    }
}

fn age_label(age: &str) -> String {
    if age == "all" {
        "كل الأعمار".into()
    } else {
        format!("\u{2066}{age}\u{2069}")
    }
}

pub fn overlays(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    let (Some(panel), Some(Page::Work(detail, _))) = (watch.work_ui.panel, &watch.page) else {
        return;
    };
    if !watch.work_ui.sheet.is_open() {
        return;
    }
    let (width, height) = cx.window_size();
    let wide = width >= 720.0;
    let (dialog_width, subtitle) = match panel {
        Panel::Details => (720.0, detail.work.title().to_owned()),
        Panel::Rating => (675.0, detail.work.title().to_owned()),
        Panel::Guide => (
            490.0,
            [
                detail.work.age.as_deref().map(age_label),
                audience(detail).map(str::to_owned),
            ]
            .into_iter()
            .flatten()
            .collect::<Vec<_>>()
            .join(" · "),
        ),
    };
    let body = match panel {
        Panel::Details => information(detail, wide, theme),
        Panel::Rating => ratings::view(detail, watch.work_ui.rating_part, wide, theme),
        Panel::Guide => guide(detail, theme),
    };
    let body = body
        .pt(12.0)
        .border_sides([1.0, 0.0, 0.0, 0.0], theme.c.border_muted);
    let body = if width >= crate::navigation::COMPACT_BREAKPOINT {
        body.max_h((height - 155.0).clamp(100.0, 680.0))
            .scroll(ScrollSpec::default())
    } else {
        body
    };
    let mut panel_theme = theme.clone();
    let metrics = theme
        .metrics
        .dialog
        .unwrap_or_else(|| rune_kit::DialogMetrics::kit(theme));
    panel_theme.metrics.dialog = Some(rune_kit::DialogMetrics {
        radius: 20.0,
        title: Some(TextStyle::new(17.0, 600.0).lh(22.0)),
        ..metrics
    });
    Sheet::new("work-panel", &watch.work_ui.sheet)
        .bind(|watch: &mut Watch| &mut watch.work_ui.sheet)
        .title(panel.label())
        .description(subtitle)
        .close_button(true)
        .close_label("إغلاق")
        .focus_return(panel.key())
        .desktop_presentation(SheetDesktopPresentation::Dialog)
        .dialog_width(dialog_width)
        .child(body)
        .build(&panel_theme, cx, overlays);
}

fn discussion_section(state: &State, theme: &Kit) -> El {
    let open = state.discussion_open;
    col()
        .key("work-discussion-section")
        .w_full()
        .max_w(780.0)
        .gap(12.0)
        .child(
            row()
                .key("work-discussion-heading")
                .w_full()
                .gap(8.0)
                .center_y()
                .justify_between()
                .child(section_title("نقاش العائلة", &icons::COMMENT, theme))
                .child(
                    Button::new(if open {
                        "طيّ النقاش"
                    } else {
                        "عرض النقاش"
                    })
                    .variant(ButtonVariant::GhostMuted)
                    .on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
                        if open {
                            watch.work_ui.discussion_open = false;
                        } else {
                            watch.open_discussion(tx);
                        }
                    })
                    .build(theme)
                    .expanded(open)
                    .key("work-discussion-toggle"),
                ),
        )
        .children(open.then(|| {
            col()
                .w_full()
                .gap(14.0)
                .child(discussion(state, theme))
                .child(composer(state, theme))
        }))
}

fn fact(title: &str, value: String, theme: &Kit) -> El {
    col()
        .gap(2.0)
        .items_start()
        .child(muted(title, theme))
        .child(label(format!("\u{2068}{value}\u{2069}"), theme).font(theme.ty.body_medium))
}

fn information(detail: &WorkDetail, wide: bool, theme: &Kit) -> El {
    let work = &detail.work;
    let episodes: usize = detail
        .installments
        .iter()
        .map(|part| part.episodes.len())
        .sum();
    let dates = detail
        .installments
        .iter()
        .flat_map(|part| {
            part.release_date.iter().chain(
                part.episodes
                    .iter()
                    .filter_map(|episode| episode.release_date.as_ref()),
            )
        })
        .collect::<Vec<_>>();
    let facts = [
        (
            "أول إصدار",
            dates
                .iter()
                .min()
                .map(|date| date.to_string())
                .or_else(|| work.release_year.map(|year| year.to_string())),
        ),
        (
            "آخر إصدار مسجل",
            dates.iter().max().map(|date| date.to_string()),
        ),
        (
            "الحالة",
            work.release_status
                .as_deref()
                .and_then(status_label)
                .map(str::to_owned),
        ),
        (
            "نوع العمل",
            match work.format.as_deref() {
                Some("animated") => Some("رسوم متحركة".into()),
                Some("live-action") => Some("تمثيل حي".into()),
                _ => None,
            },
        ),
        ("الفئة العمرية", work.age.as_deref().map(age_label)),
        ("الجمهور", audience(detail).map(str::to_owned)),
        ("الإصدارات", Some(detail.installments.len().to_string())),
        ("الحلقات", (episodes > 0).then(|| episodes.to_string())),
    ];
    let facts = facts
        .into_iter()
        .filter_map(|(name, value)| value.map(|value| (name, value)))
        .collect::<Vec<_>>();
    let columns = if wide { 4 } else { 2 };
    let classifications = [
        (
            "الأنواع الفنية",
            detail.genres.iter().map(genre_name).collect::<Vec<_>>(),
        ),
        ("الطابع", detail.tones.iter().map(detail_name).collect()),
        ("الوسوم", detail.tags.iter().map(detail_name).collect()),
        (
            "لغات العمل",
            detail
                .languages
                .iter()
                .map(|code| crate::discovery::language_label(code))
                .collect(),
        ),
        (
            "البلدان",
            detail.countries.iter().map(country_name).collect(),
        ),
    ]
    .into_iter()
    .filter(|(_, values)| !values.is_empty())
    .collect::<Vec<_>>();
    col()
        .key("work-info-content")
        .w_full()
        .gap(16.0)
        .child(
            col()
                .w_full()
                .gap(8.0)
                .child(section_title("بيانات الإصدار", &icons::CHECKLIST, theme))
                .child(
                    panel_surface(theme).children(facts.chunks(columns).map(|facts| {
                        row()
                            .w_full()
                            .gap(12.0)
                            .children(facts.iter().map(|(name, value)| {
                                fact(name, value.clone(), theme).w(0.0).grow(1.0).min_w(0.0)
                            }))
                            .children(
                                (facts.len()..columns).map(|_| el().w(0.0).grow(1.0).a11y_hidden()),
                            )
                    })),
                ),
        )
        .children((!detail.trivia.is_empty()).then(|| {
            section(
                "حقائق ومعلومات",
                &icons::INFO,
                detail.trivia.iter().map(|item| label(item, theme)),
                theme,
            )
        }))
        .children((!classifications.is_empty()).then(|| {
            section(
                "التصنيفات",
                &icons::FILE_DOCUMENT,
                classifications
                    .chunks(if wide { 2 } else { 1 })
                    .map(|groups| {
                        row()
                            .w_full()
                            .gap(14.0)
                            .children(groups.iter().map(|(name, values)| {
                                col()
                                    .w(0.0)
                                    .grow(1.0)
                                    .min_w(0.0)
                                    .gap(4.0)
                                    .child(muted(*name, theme))
                                    .child(
                                        row().w_full().gap(5.0).flex_wrap().children(
                                            values.iter().map(|value| {
                                                badge(*value, theme, theme.c.layer_01)
                                            }),
                                        ),
                                    )
                            }))
                            .children((wide && groups.len() == 1).then(|| el().w(0.0).grow(1.0)))
                    }),
                theme,
            )
        }))
        .children((!detail.awards.is_empty()).then(|| {
            section(
                "الجوائز والتكريمات",
                &icons::CIRCLE_CHECK,
                detail.awards.iter().map(|award| {
                    col()
                        .gap(4.0)
                        .child(label(&award.category, theme).font(theme.ty.body_medium))
                        .child(muted(&award.organization_name, theme))
                        .child(
                            row()
                                .gap(5.0)
                                .flex_wrap()
                                .children(
                                    award
                                        .result
                                        .as_deref()
                                        .and_then(|result| match result {
                                            "winner" => Some("فائز"),
                                            "nominee" => Some("مرشّح"),
                                            _ => None,
                                        })
                                        .map(|result| badge(result, theme, theme.c.layer_01)),
                                )
                                .children(
                                    award.year.map(|year| {
                                        badge(year.to_string(), theme, theme.c.layer_01)
                                    }),
                                ),
                        )
                }),
                theme,
            )
        }))
}

fn country_name(country: &crate::catalog::DetailLabel) -> &str {
    let label = detail_name(country);
    if label.len() != 2 || !label.bytes().all(|byte| byte.is_ascii_alphabetic()) {
        return label;
    }
    match label.to_ascii_uppercase().as_str() {
        "JP" => "اليابان",
        "US" => "الولايات المتحدة",
        "GB" => "المملكة المتحدة",
        "KR" => "كوريا الجنوبية",
        "CN" => "الصين",
        "FR" => "فرنسا",
        "EG" => "مصر",
        "SA" => "السعودية",
        "DE" => "ألمانيا",
        "CA" => "كندا",
        "IT" => "إيطاليا",
        "IN" => "الهند",
        _ => label,
    }
}

fn panel_surface(theme: &Kit) -> El {
    col()
        .w_full()
        .gap(12.0)
        .padding(13.0)
        .radius(14.0)
        .fill(theme.c.layer_02)
}

fn section_title(title: &str, glyph: &'static Icon, theme: &Kit) -> El {
    row()
        .gap(6.0)
        .center_y()
        .child(icon(glyph, 16.0).color(theme.c.icon_muted).a11y_hidden())
        .child(
            label(title, theme)
                .font(TextStyle::new(16.0, 600.0).lh(23.0))
                .role("heading"),
        )
}

fn section(
    title: &str,
    glyph: &'static Icon,
    items: impl IntoIterator<Item = El>,
    theme: &Kit,
) -> El {
    col()
        .w_full()
        .gap(8.0)
        .child(section_title(title, glyph, theme))
        .child(panel_surface(theme).children(items))
}

fn audience(detail: &WorkDetail) -> Option<&'static str> {
    match detail.audience.as_deref() {
        Some("general") => Some("الجمهور العام"),
        Some("teen") => Some("مراهقون"),
        Some("young-adult") => Some("شباب"),
        Some("adult") => Some("بالغون"),
        _ => None,
    }
}

fn guide(detail: &WorkDetail, theme: &Kit) -> El {
    col()
        .key("work-guide-content")
        .w_full()
        .gap(16.0)
        .child(
            col().w_full().gap(13.0).children(
                risks(detail)
                    .into_iter()
                    .map(|(name, risk)| risk_row(name, risk, theme)),
            ),
        )
        .children(
            detail
                .content_warnings
                .as_deref()
                .filter(|text| !text.trim().is_empty())
                .map(|text| {
                    guide_note(
                        "تنبيه المحتوى",
                        text,
                        &icons::WARNING,
                        theme.c.warning.fg,
                        theme,
                    )
                }),
        )
        .children(
            detail
                .analysis_notes
                .as_deref()
                .filter(|text| !text.trim().is_empty())
                .map(|text| {
                    guide_note(
                        "ملاحظات التحليل",
                        text,
                        &icons::FILE_DOCUMENT,
                        Color::srgb(if theme.dark { 0x71d7a6 } else { 0x236647 }),
                        theme,
                    )
                }),
        )
}

fn guide_note(title: &str, body: &str, glyph: &'static Icon, ink: Color, theme: &Kit) -> El {
    row()
        .w_full()
        .gap(10.0)
        .padding(12.0)
        .items_start()
        .radius(14.0)
        .fill(
            theme
                .c
                .layer_01
                .mix(ink, if theme.dark { 0.095 } else { 0.075 }),
        )
        .child(
            el().size(30.0, 30.0)
                .radius(8.0)
                .center()
                .fill(ink.alpha(0.16))
                .child(icon(glyph, 17.0).color(ink).a11y_hidden()),
        )
        .child(
            col()
                .w(0.0)
                .grow(1.0)
                .min_w(0.0)
                .gap(3.0)
                .child(
                    label(title, theme)
                        .font(theme.ty.body_medium)
                        .role("heading"),
                )
                .child(label(body, theme).color(theme.c.text_muted)),
        )
}

fn risks(detail: &WorkDetail) -> [(&'static str, Option<&str>); 3] {
    [
        ("المحتوى الجنسي", detail.sexuality_risk.as_deref()),
        ("العنف والسلوك", detail.behavioral_risk.as_deref()),
        ("الموضوعات العقدية", detail.theology_risk.as_deref()),
    ]
}

fn risk_row(name: &str, risk: Option<&str>, theme: &Kit) -> El {
    let (text, segments, color) = match risk {
        Some("none") => ("لا يوجد", 0, theme.c.text_muted),
        Some("low") => (
            "منخفض",
            1,
            Color::srgb(if theme.dark { 0x71d7a6 } else { 0x236647 }),
        ),
        Some("medium") => (
            "متوسط",
            2,
            Color::srgb(if theme.dark { 0xf1c576 } else { 0x815a08 }),
        ),
        Some("high") => ("مرتفع", 4, theme.c.danger.fg),
        _ => ("غير مقيّم", 0, theme.c.text_muted),
    };
    col()
        .gap(5.0)
        .child(
            row()
                .w_full()
                .gap(4.0)
                .justify_between()
                .center_y()
                .child(label(name, theme))
                .child(
                    label(text, theme)
                        .font(theme.ty.small)
                        .color(color)
                        .px(6.0)
                        .py(2.0)
                        .radius(6.0)
                        .fill(color.alpha(0.12)),
                ),
        )
        .child(
            row()
                .w_full()
                .gap(4.0)
                .a11y_hidden()
                .children((0..5).map(|index| {
                    el().w(0.0)
                        .grow(1.0)
                        .h(4.0)
                        .radius(2.0)
                        .fill(if index < segments {
                            color
                        } else {
                            theme.c.border_muted
                        })
                })),
        )
}

fn meter(fraction: f32, color: Color, theme: &Kit) -> El {
    row()
        .w_full()
        .h(5.0)
        .radius(3.0)
        .clip_rounded(3.0)
        .fill(theme.c.border_muted)
        .a11y_hidden()
        .child(el().w(0.0).grow(fraction).h(5.0).fill(color))
        .child(el().w(0.0).grow(1.0 - fraction))
}

fn discussion(state: &State, theme: &Kit) -> El {
    let list = col().key("work-discussion-content").w_full().gap(8.0);
    match &state.discussion {
        Some(Ok(activity)) => {
            let page = activity.page;
            list.children(
                activity
                    .items
                    .is_empty()
                    .then(|| muted("لا توجد مشاركات بعد.", theme)),
            )
            .children(activity.items.iter().map(|item| {
                let id = item.id;
                let hidden = item.contains_spoilers && state.revealed != Some(id);
                panel_surface(theme)
                    .gap(5.0)
                    .key(format!("discussion-{id}"))
                    .child(label(&item.author.display_name, theme).font(theme.ty.body_medium))
                    .children(
                        item.rating
                            .map(|rating| muted(format!("التقييم · {rating}"), theme)),
                    )
                    .children(if hidden {
                        Some(button(
                            "إظهار الحرق",
                            theme,
                            move |watch: &mut Watch| watch.work_ui.revealed = Some(id),
                        ))
                    } else {
                        item.body.as_deref().map(|body| label(body, theme))
                    })
                    .children((item.kind == "comment").then(|| {
                        nahhas_ui::quiet("ردّ")
                            .on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
                                watch.work_ui.reply_to = Some(id);
                                tx.scroll_into_view("work-comment");
                                tx.focus("work-comment", true);
                            })
                            .build(theme)
                    }))
            }))
            .child(
                row()
                    .gap(6.0)
                    .children((page > 1).then(|| {
                        button("السابق", theme, move |watch: &mut Watch| {
                            watch.load_discussion(page - 1)
                        })
                    }))
                    .children(
                        (page.saturating_mul(activity.page_size) < activity.total && page < 1000)
                            .then(|| {
                                button("التالي", theme, move |watch: &mut Watch| {
                                    watch.load_discussion(page + 1)
                                })
                            }),
                    ),
            )
        }
        Some(Err(_)) => list.child(button(
            "تعذّر تحميل النقاش · أعد المحاولة",
            theme,
            |watch: &mut Watch| watch.load_discussion(1),
        )),
        None => list.child(muted("جارٍ تحميل النقاش…", theme).role("status")),
    }
}

fn composer(state: &State, theme: &Kit) -> El {
    let busy = state.posting.is_busy();
    let body = state.comment.text.trim();
    let too_long = body.chars().count() > 1200;
    col()
        .w_full()
        .gap(6.0)
        .children(state.reply_to.map(|_| {
            button("إلغاء الردّ", theme, |watch: &mut Watch| {
                watch.work_ui.reply_to = None
            })
        }))
        .children(
            state
                .post_failed
                .then(|| muted("تعذّر إرسال التعليق. أعد المحاولة.", theme).role("alert")),
        )
        .children(too_long.then(|| muted("الحد الأقصى 1200 حرف.", theme).role("alert")))
        .child(
            field(
                &state.comment,
                "التعليق",
                "اكتب تعليقًا",
                Direction::Rtl,
                busy,
                |watch: &mut Watch| &mut watch.work_ui.comment,
            )
            .build(theme)
            .key("work-comment"),
        )
        .child(
            row()
                .w_full()
                .justify_between()
                .gap(6.0)
                .child(
                    Button::new("حرق أحداث")
                        .variant(if state.spoiler {
                            ButtonVariant::Contrast
                        } else {
                            ButtonVariant::Outline
                        })
                        .on_press(|watch: &mut Watch| {
                            watch.work_ui.spoiler = !watch.work_ui.spoiler
                        })
                        .build(theme),
                )
                .child(
                    primary(
                        "إرسال",
                        theme,
                        busy || body.is_empty() || too_long,
                        Watch::post_comment,
                    )
                    .key("work-comment-send"),
                ),
        )
}
