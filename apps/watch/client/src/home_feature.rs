use std::collections::HashSet;

use nahhas_ui::{heading, icons, label, muted};
use rune::{
    Anim, Color, Curve, Direction, Easing, El, SurfaceFit, TextStyle, Transition, col, el, icon,
    row,
};
use rune_kit::{ControlSize, IconButton, Kit, SegmentedControl, Select, SelectOption, SelectState};
use uuid::Uuid;

use crate::{
    Watch, artwork,
    cards::{PLAY, timecode},
    catalog::{Change, Destination, HomeFeed, Viewing, episode_label},
};

#[derive(Clone, Copy, Default, PartialEq, Eq)]
enum Scope {
    #[default]
    All,
    Started,
    Next,
}

impl Scope {
    fn includes(self, item: &Viewing) -> bool {
        match self {
            Self::All => true,
            Self::Started => item.position_seconds > 0,
            Self::Next => item.position_seconds == 0,
        }
    }
}

#[derive(Default)]
pub struct State {
    selected: Option<Uuid>,
    scope: Scope,
    picker: SelectState,
}

impl State {
    pub fn close_menu(&mut self) {
        self.picker = SelectState::default();
    }
}

pub fn items(feed: &HomeFeed) -> Vec<&Viewing> {
    let mut seen = HashSet::new();
    feed.resume
        .iter()
        .chain(&feed.next_up)
        .filter(|item| !item.is_played && seen.insert(item.work.id))
        .take(12)
        .collect()
}

pub fn view(
    watch: &Watch,
    items: &[&Viewing],
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    let title = heading("تابع مشاهدتك", theme);
    if items.is_empty() {
        return col()
            .key("resume")
            .w_full()
            .gap(8.0)
            .child(title)
            .child(muted("ستظهر هنا الأعمال التي بدأت مشاهدتها.", theme));
    }

    let mixed = items.iter().any(|item| Scope::Started.includes(item))
        && items.iter().any(|item| Scope::Next.includes(item));
    let scope = if mixed {
        watch.home_feature.scope
    } else {
        Scope::All
    };
    let visible = items
        .iter()
        .copied()
        .filter(|item| scope.includes(item))
        .collect::<Vec<_>>();
    let index = visible
        .iter()
        .position(|item| Some(item.work.id) == watch.home_feature.selected)
        .unwrap_or(0);
    let item = visible[index];
    let scopes = [Scope::All, Scope::Started, Scope::Next];
    let toggle = mixed.then(|| {
        SegmentedControl::new(
            &["الكل", "بدأتها", "التالي"],
            scopes.iter().position(|&mode| mode == scope),
        )
        .key("continue-scope")
        .segment_key(0, "continue-all")
        .segment_key(1, "continue-started")
        .segment_key(2, "continue-up-next")
        .fit()
        .on_pick(move |watch: &mut Watch, index, _| {
            watch.home_feature.scope = scopes[index];
            watch.home_feature.close_menu();
        })
        .build(theme)
    });
    let controls = (visible.len() > 1).then(|| {
        let selected = item.work.id.to_string();
        let picker = Select::options(
            "continue-picker",
            visible
                .iter()
                .map(|item| SelectOption::new(item.work.id.to_string(), item.work.title())),
        )
        .label("اختر عملًا للمتابعة")
        .current(Some(&selected))
        .width((width - 116.0).clamp(125.0, 280.0))
        .open_state(&watch.home_feature.picker, |watch: &mut Watch| {
            &mut watch.home_feature.picker
        })
        .on_choose(|watch: &mut Watch, id, _| watch.home_feature.selected = id.parse().ok())
        .build(theme, overlays);
        let arrow = |key, glyph, label, next: &Viewing| {
            let id = next.work.id;
            IconButton::new(glyph)
                .label(label)
                .control_size(ControlSize::Regular)
                .on_press(move |watch: &mut Watch| watch.home_feature.selected = Some(id))
                .build(theme)
                .key(key)
        };
        let len = visible.len();
        row().gap(6.0).center_y().flex_wrap().child(picker).child(
            row()
                .gap(4.0)
                .center_y()
                .child(arrow(
                    "continue-prev",
                    &icons::ARROW_RIGHT,
                    "العمل السابق",
                    visible[(index + len - 1) % len],
                ))
                .child(muted(format!("{} / {len}", index + 1), theme).dir(Direction::Ltr))
                .child(arrow(
                    "continue-next",
                    &icons::ARROW_LEFT,
                    "العمل التالي",
                    visible[(index + 1) % len],
                )),
        )
    });
    let toolbar = row()
        .w_full()
        .gap(10.0)
        .center_y()
        .justify_between()
        .flex_wrap()
        .child(title)
        .children(toggle);
    col()
        .key("resume")
        .w_full()
        .gap(12.0)
        .child(toolbar)
        .child(feature(watch, item, width))
        .children(controls)
}

fn feature(watch: &Watch, item: &Viewing, width: f32) -> El {
    let theme = nahhas_ui::kit(true);
    let wide = width >= 760.0;
    let media_width = if wide {
        (width * 0.58).min(width - 320.0)
    } else {
        width
    };
    let media_height = (media_width * 9.0 / 16.0).clamp(140.0, 410.0);
    let art = item.artwork.or(item.work.banner).or(item.work.poster);
    let fit = if art.is_some_and(|art| match art.width.zip(art.height) {
        Some((width, height)) => width < height,
        None => item.work.poster.is_some_and(|poster| poster.id == art.id),
    }) {
        SurfaceFit::Fit
    } else {
        SurfaceFit::Fill
    };
    let size = if media_width > 540.0 { 1280 } else { 640 };
    let image = artwork::cached(watch, art.map(|art| art.id), size);
    let ready = image.as_ref().is_some_and(rune::Image::is_ready);
    let backdrop = theme.c.layer_01;
    let layer = || el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0));
    let media = el()
        .key("continue-media")
        .size(media_width, media_height)
        .center()
        .fill(backdrop)
        .a11y_hidden()
        .children((!ready).then(|| icon(&icons::OUTLINE_VIDEO, 46.0).color(theme.c.icon_muted)))
        .children(image.zip(art).map(|(image, art)| {
            layer()
                .key(format!("continue-art-{}", art.id))
                .pixels_fit(image.pixels(), fit)
                .transition(Transition::asymmetric(
                    Transition::opacity(),
                    Transition::none(),
                ))
                .transition_motion(
                    Curve::Tween {
                        duration: 0.18,
                        easing: Easing::EASE_OUT,
                    },
                    Anim::INSTANT,
                )
        }))
        .children(wide.then(|| {
            layer().linear_gradient(
                -std::f32::consts::FRAC_PI_2,
                [
                    (0.0, Color::TRANSPARENT),
                    (0.72, Color::TRANSPARENT),
                    (1.0, backdrop),
                ],
            )
        }));

    let target = item.target();
    let has_episode = item.episode_id.is_some();
    let kind = if has_episode {
        "حلقة"
    } else if item.installment_kind.as_deref() == Some("special") {
        "حلقة خاصة"
    } else {
        "فيلم"
    };
    let number = item.episode_number.as_deref().map(episode_label);
    let context = if has_episode && !item.installment_title.trim().is_empty() {
        format!(
            "{} · {}",
            item.installment_title,
            number.as_deref().unwrap_or(kind)
        )
    } else {
        kind.into()
    };
    let unit_title = if has_episode {
        item.episode_title
            .as_deref()
            .filter(|title| !title.trim().is_empty() && Some(*title) != number.as_deref())
    } else {
        Some(item.installment_title.as_str())
            .filter(|title| !title.trim().is_empty() && *title != item.work.title())
    };
    let started = item.position_seconds > 0;
    let play_label = if started {
        "استئناف المشاهدة"
    } else {
        "تشغيل"
    };
    let detail_label = if has_episode {
        "تفاصيل الحلقة"
    } else {
        "تفاصيل الإصدار"
    };
    let actions = row()
        .gap(8.0)
        .center_y()
        .flex_wrap()
        .children(item.can_play().then(|| {
            rune_kit::Button::new(play_label)
                .variant(rune_kit::ButtonVariant::Contrast)
                .control_size(ControlSize::Large)
                .leading(icon(&PLAY, 18.0).a11y_hidden())
                .disabled(watch.busy)
                .on_press(move |watch: &mut Watch| {
                    watch.selected_catalog_card = Some("continue-play".into());
                    watch.select_playback_source(target);
                })
                .build(theme)
                .key("continue-play")
        }))
        .child(
            nahhas_ui::quiet(detail_label)
                .disabled(watch.busy)
                .on_press(move |watch: &mut Watch| {
                    watch.selected_catalog_card = Some("continue-details".into());
                    watch.follow(Destination::Work(target.work));
                    watch.open_work_unit(target);
                })
                .build(theme)
                .key("continue-details"),
        )
        .child(
            IconButton::new(&icons::CHECK)
                .label("وضع علامة تمت المشاهدة")
                .disabled(watch.busy)
                .on_press(move |watch: &mut Watch| watch.change(Change::Watched(target, true)))
                .build(theme)
                .key("continue-mark-watched"),
        );
    let text = col()
        .gap(9.0)
        .padding(if wide { 26.0 } else { 16.0 })
        .justify_center()
        .min_w(0.0)
        .child(
            muted(
                if started {
                    "قيد المشاهدة"
                } else {
                    "التالي للمشاهدة"
                },
                theme,
            )
            .font(theme.ty.small),
        )
        .child(
            label(item.work.title(), theme)
                .font(TextStyle::new(if wide { 32.0 } else { 24.0 }, 650.0))
                .max_lines(2),
        )
        .child(muted(context, theme).max_lines(2))
        .children(
            unit_title.map(|title| label(title, theme).font(theme.ty.body_medium).max_lines(2)),
        )
        .children(progress(item, theme))
        .child(actions);

    let content = if wide {
        row()
            .w_full()
            .center_y()
            .child(text.w(0.0).grow(1.0))
            .child(media)
    } else {
        col().w_full().child(media).child(text.w_full())
    };
    col()
        .key("continue-feature")
        .w_full()
        .clip_rounded(18.0)
        .fill(backdrop)
        .child(content)
}

fn progress(item: &Viewing, theme: &Kit) -> Option<El> {
    let total = item.runtime_seconds();
    if total.is_none() && item.position_seconds == 0 {
        return None;
    }
    let elapsed = total.map_or(item.position_seconds, |total| {
        item.position_seconds.min(total)
    });
    let resume = match total {
        Some(total) if elapsed > 0 => format!("{} / {}", timecode(elapsed), timecode(total)),
        Some(total) => timecode(total),
        None => timecode(elapsed),
    };
    let remaining = total.map(|total| total - elapsed).filter(|_| elapsed > 0);
    let description = if let Some(seconds) = remaining {
        format!("متبقٍ {} دقيقة", seconds.div_ceil(60))
    } else if elapsed > 0 {
        "موضع الاستئناف".into()
    } else {
        "مدة العرض".into()
    };
    Some(
        col()
            .key("continue-progress")
            .w_full()
            .gap(6.0)
            .children(total.filter(|_| elapsed > 0).map(|total| {
                let fraction = elapsed as f32 / total as f32;
                el().w_full()
                    .h(5.0)
                    .radius(3.0)
                    .fill(theme.c.layer_03)
                    .role("progressbar")
                    .label("تقدّم المشاهدة")
                    .description(&resume)
                    .child(
                        el().w_frac(fraction)
                            .h_full()
                            .radius(3.0)
                            .fill(theme.c.icon_accent),
                    )
            }))
            .child(
                row()
                    .w_full()
                    .gap(8.0)
                    .justify_between()
                    .flex_wrap()
                    .child(muted(description, theme).font(theme.ty.small))
                    .child(
                        muted(resume, theme)
                            .font(theme.ty.small)
                            .dir(Direction::Ltr),
                    ),
            ),
    )
}
