//! Planet emblems and cards.
use super::{Action, Card, Display, Kind};
use crate::{Watch, artwork, home_data::Planet};
use nahhas_ui::{label, muted};
use rune::{Color, El, SurfaceFit, TextStyle, col, el, hex, row};
use rune_kit::Kit;
use std::rc::Rc;

impl Card {
    pub fn planet(planet: &Planet) -> Self {
        Self {
            key: format!("planet-{}", planet.slug),
            title: planet.name_ar.clone(),
            caption: String::new(),
            preview_title: None,
            art: planet.artwork_id,
            episode_tag: None,
            extra_tag: None,
            duration_seconds: None,
            score: None,
            playable: false,
            markable: false,
            preview_only: false,
            kind: Kind::Planet,
            action: Action::Planet(Rc::new(planet.clone())),
            status: None,
            progress: None,
        }
    }
}

pub fn planet_emblem(watch: &Watch, planet: &Planet, size: f32, theme: &Kit) -> El {
    Card::planet(planet).face(
        watch,
        size,
        true,
        Display {
            aspect_ratio: Some(1.0),
            ..Default::default()
        },
        theme,
    )
}

pub(super) fn face(
    art: El,
    planet: &Planet,
    watch: &Watch,
    width: f32,
    radius: f32,
    lifted: bool,
    theme: &Kit,
) -> El {
    let tint = hex(&planet.primary_color).unwrap_or(theme.c.layer_03);
    let dark = hex(&planet.secondary_color)
        .unwrap_or(theme.c.layer_01)
        .mix(Color::BLACK, 0.72);
    let mut art = art.fill(tint);
    let image_width = if width <= 248.0 { 320 } else { 640 };
    if let Some(image) = artwork::cached(watch, planet.artwork_id, image_width) {
        art = art.child(
            el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                .radius(radius)
                .pixels_fit(image.pixels(), SurfaceFit::Fill),
        );
    }
    let glyph = label(&planet.icon, theme)
        .font(TextStyle::new(if lifted { 48.0 } else { 26.0 }, 500.0))
        .color(Color::WHITE)
        .a11y_hidden();
    art.child(
        el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
            .radius(radius)
            .linear_gradient(
                std::f32::consts::PI,
                [
                    (0.0, tint.alpha(0.32)),
                    (0.44, tint.mix(Color::BLACK, 0.5).alpha(0.35)),
                    (1.0, dark.alpha(0.94)),
                ],
            )
            .border(1.0, tint.alpha(0.80)),
    )
    .child(if lifted {
        glyph
    } else {
        row()
            .pin(Some(12.0), None, Some(12.0), Some(12.0))
            .gap(9.0)
            .center_y()
            .child(glyph)
            .child(
                col()
                    .child(label(&planet.name_ar, theme).color(Color::WHITE))
                    .child(
                        muted(format!("{} عمل", planet.count), theme)
                            .color(Color::WHITE.alpha(0.86)),
                    ),
            )
    })
}
