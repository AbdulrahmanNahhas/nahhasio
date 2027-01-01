use nahhas_ui::{label, muted};
use rune::{Color, El, Shape, TextStyle, canvas, col, row};
use rune_kit::{Accordion, AccordionItem, Kit};
use uuid::Uuid;

use crate::{
    Watch,
    catalog::{Criteria, WorkDetail},
};

use super::{meter, panel_surface, score_badge};

const CRITERIA: [&str; 6] = [
    "القصة والحبكة",
    "الشخصيات",
    "العمق",
    "بناء العالم",
    "الأصالة",
    "الإبداع والتنفيذ",
];

pub(super) fn view(detail: &WorkDetail, open: Option<Uuid>, wide: bool, theme: &Kit) -> El {
    let parts = detail
        .installments
        .iter()
        .filter_map(|part| {
            let metrics = values(part.scores.as_ref()?);
            metrics
                .iter()
                .any(Option::is_some)
                .then_some((part, metrics))
        })
        .collect::<Vec<_>>();
    let mut totals = [0.0; 6];
    let mut counted = 0;
    for (_, metrics) in &parts {
        if metrics.iter().all(Option::is_some) {
            counted += 1;
            for (total, value) in totals.iter_mut().zip(metrics) {
                *total += value.unwrap_or_default();
            }
        }
    }
    let summary = (counted > 0).then(|| {
        let average = totals.map(|value| value / counted as f32);
        let bars = panel_surface(theme).child(criteria_rows(average.map(Some), theme));
        if wide {
            row()
                .w_full()
                .gap(18.0)
                .center_y()
                .child(bars.w(0.0).grow(1.0))
                .child(radar(average, theme))
        } else {
            bars
        }
    });
    let parts_panel = parts.iter().fold(
        Accordion::new().gap(6.0).radius(14.0),
        |panel, (part, values)| {
            let id = part.id;
            let item = AccordionItem::new(&part.title)
                .key(format!("work-score-{id}"))
                .expanded(open == Some(id))
                .chevron(true)
                .on_toggle(move |watch: &mut Watch| {
                    watch.work_ui.rating_part =
                        (watch.work_ui.rating_part != Some(id)).then_some(id);
                })
                .child(criteria_rows(*values, theme).padding(12.0));
            let weights = [0.25, 0.20, 0.20, 0.10, 0.10, 0.15];
            if values.iter().all(Option::is_some) {
                let score = values
                    .iter()
                    .zip(weights)
                    .map(|(value, weight)| f64::from(value.unwrap_or_default()) * weight)
                    .sum::<f64>();
                panel.item(item.trailing(muted(format!("\u{2066}{score:.1} / 10\u{2069}"), theme)))
            } else {
                panel.item(item)
            }
        },
    );
    col()
        .key("work-rating-content")
        .w_full()
        .gap(12.0)
        .child(
            row()
                .w_full()
                .gap(10.0)
                .center_y()
                .flex_wrap()
                .children(
                    detail
                        .work
                        .score
                        .as_ref()
                        .and_then(|score| score.points())
                        .map(|score| {
                            row()
                                .gap(5.0)
                                .center_y()
                                .child(score_badge(score).size(30.0, 30.0).radius(15.0))
                                .child(muted("من 100", theme))
                        }),
                )
                .child(muted(
                    format!("الأجزاء المحتسبة {counted} من {}", detail.installments.len()),
                    theme,
                )),
        )
        .children(summary)
        .children((parts.len() > 1 || counted == 0).then(|| parts_panel.build(theme)))
}

fn values(scores: &Criteria) -> [Option<f32>; 6] {
    [
        scores.story,
        scores.characters,
        scores.depth,
        scores.world_building,
        scores.originality,
        scores.craft,
    ]
    .map(|score| score.filter(|score| (0.0..=10.0).contains(score)))
}

fn criteria_rows(scores: [Option<f32>; 6], theme: &Kit) -> El {
    col()
        .w_full()
        .gap(5.0)
        .children(CRITERIA.into_iter().zip(scores).map(|(name, score)| {
            row()
                .w_full()
                .center_y()
                .gap(8.0)
                .py(3.0)
                .child(
                    label(name, theme)
                        .font(TextStyle::new(13.0, 500.0).lh(18.0))
                        .w(0.0)
                        .grow(1.45),
                )
                .child(row().w(0.0).grow(1.0).max_w(170.0).child(meter(
                    score.unwrap_or(0.0) / 10.0,
                    accent(theme),
                    theme,
                )))
                .child(
                    row().w(33.0).justify_end().child(
                        label(
                            score.map_or_else(
                                || "—".into(),
                                |score| {
                                    format!("{:.2}", score)
                                        .trim_end_matches('0')
                                        .trim_end_matches('.')
                                        .to_owned()
                                },
                            ),
                            theme,
                        )
                        .font(theme.ty.small),
                    ),
                )
        }))
}

fn accent(theme: &Kit) -> Color {
    Color::srgb(if theme.dark { 0x71d7a6 } else { 0x277751 })
}

fn radar(scores: [f32; 6], theme: &Kit) -> El {
    let ink = accent(theme);
    let center = [105.0, 105.0];
    let vertex = |index: usize, fraction: f32| {
        let angle = index as f32 * std::f32::consts::TAU / 6.0 - std::f32::consts::FRAC_PI_2;
        [
            center[0] + angle.cos() * 87.0 * fraction,
            center[1] + angle.sin() * 87.0 * fraction,
        ]
    };
    let shape = (1..=5).fold(Shape::new(), |shape, ring| {
        shape.stroke(
            (0..=6)
                .map(|index| vertex(index % 6, ring as f32 / 5.0))
                .collect::<Vec<_>>(),
            1.0,
            theme.c.border_muted,
        )
    });
    let shape = (0..6).fold(shape, |shape, index| {
        shape.stroke(vec![center, vertex(index, 1.0)], 1.0, theme.c.border_muted)
    });
    let mut points = scores
        .into_iter()
        .enumerate()
        .map(|(index, score)| vertex(index, score / 10.0))
        .collect::<Vec<_>>();
    let shape = shape.fill(points.clone(), ink.alpha(0.18));
    points.push(points[0]);
    canvas(shape.stroke(points, 2.0, ink))
        .key("work-rating-radar")
        .size(210.0, 210.0)
        .a11y_hidden()
}
