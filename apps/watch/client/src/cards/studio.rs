//! Studio marks are fitted rather than cropped.

use nahhas_ui::icons;
use rune::{Color, El, Icon, Image, SurfaceFit, el};

pub(super) const RATIO: f32 = 1.0;
pub(super) const GLYPH: &Icon = &icons::CUBE;
pub(super) const CREDIT_ART: &str = "logo";

pub(super) fn artwork(art: El, image: &Image, width: f32, height: f32, radius: f32) -> El {
    let inset = 28.0;
    art.fill(Color::WHITE).child(
        el().size((width - inset).max(1.0), (height - inset).max(1.0))
            .radius(radius)
            .pixels_fit(image.pixels(), SurfaceFit::Fit)
            .a11y_hidden(),
    )
}
