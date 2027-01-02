//! Person portraits and their initial fallback.

use nahhas_ui::{icons, label};
use rune::{El, Icon, TextStyle};
use rune_kit::Kit;

use super::{Card, Kind};

pub(super) const RATIO: f32 = 4.0 / 5.0;
pub(super) const GLYPH: &Icon = &icons::GLASSES;
pub(super) const CREDIT_ART: &str = "profile";

pub(super) fn fallback(card: &Card, width: f32, theme: &Kit) -> Option<El> {
    if !matches!(card.kind, Kind::Person) {
        return None;
    }
    let initial = card.title.chars().find(|ch| ch.is_alphanumeric())?;
    Some(
        label(initial.to_uppercase().to_string(), theme)
            .font(TextStyle::new((width * 0.14).clamp(20.0, 36.0), 600.0))
            .color(theme.c.text_muted),
    )
}
