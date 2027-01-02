//! Shared Rune design system for Nahhas applications.

use rune::{Direction, El, TextEdit, TextStyle, col, text};
use rune_kit::{Button, ButtonVariant, ControlSize, Kit, Slider, State, TextInput};
pub use rune_theme_opencode::icons;

pub const FONTS: &[&[u8]] = &[
    include_bytes!("../../../assets/fonts/IBMPlexSansArabic-Regular.ttf"),
    include_bytes!("../../../assets/fonts/IBMPlexSansArabic-SemiBold.ttf"),
];
pub const FAMILIES: (&str, &str) = ("IBM Plex Sans Arabic", "ui-monospace");

#[derive(Clone, Copy, Default)]
pub enum Language {
    #[default]
    Arabic,
    English,
}

impl Language {
    pub fn text(self, arabic: &'static str, english: &'static str) -> &'static str {
        match self {
            Self::Arabic => arabic,
            Self::English => english,
        }
    }

    pub fn next(self) -> Self {
        match self {
            Self::Arabic => Self::English,
            Self::English => Self::Arabic,
        }
    }

    pub fn apply(self, content: El) -> El {
        match self {
            Self::Arabic => content.dir(Direction::Rtl).lang("ar"),
            Self::English => content.dir(Direction::Ltr).lang("en"),
        }
    }
}

pub fn kit(dark: bool) -> &'static Kit {
    rune_theme_opencode::kit(dark)
}

pub fn heading(title: &str, kit: &Kit) -> El {
    text(title)
        .font(TextStyle::new(29.0, 600.0).lh(39.0))
        .color(kit.c.text_strong)
        .wrap()
        .role("heading")
}

pub fn surface(kit: &Kit) -> El {
    col()
        .w_full()
        .padding(20.0)
        .gap(14.0)
        .radius(kit.radius.lg)
        .fill(kit.c.layer_01)
        .border(1.0, kit.c.border_muted)
}

pub fn button<S: 'static>(label: &str, theme: &Kit, press: impl Fn(&mut S) + 'static) -> El {
    Button::new(label)
        .variant(ButtonVariant::Outline)
        .control_size(ControlSize::Large)
        .on_press(press)
        .build(theme)
}

pub fn primary<S: 'static>(
    label: &str,
    theme: &Kit,
    disabled: bool,
    press: impl Fn(&mut S) + 'static,
) -> El {
    Button::new(label)
        .variant(ButtonVariant::Contrast)
        .control_size(ControlSize::ExtraLarge)
        .disabled(disabled)
        .on_press(press)
        .build(theme)
}

pub fn quiet(label: &str) -> Button {
    Button::new(label)
        .variant(ButtonVariant::GhostMuted)
        .control_size(ControlSize::Large)
}

pub fn field<S: 'static>(
    edit: &TextEdit,
    label: &str,
    help: &str,
    direction: Direction,
    disabled: bool,
    lens: fn(&mut S) -> &mut TextEdit,
) -> TextInput {
    TextInput::new(edit)
        .label(label)
        .placeholder(help)
        .width(None)
        .dir(direction)
        .state(if disabled {
            State::Disabled
        } else {
            State::Rest
        })
        .on_edit(lens)
}

pub fn muted(value: impl Into<String>, theme: &Kit) -> El {
    label(value, theme).color(theme.c.text_muted)
}

pub fn label(value: impl Into<String>, theme: &Kit) -> El {
    text(value.into())
        .font(theme.ty.body)
        .color(theme.c.text_base)
        .wrap()
        .dir(Direction::Auto)
}

pub fn timeline<S: 'static>(
    key: &str,
    label: &str,
    value: f32,
    duration: f32,
    theme: &Kit,
    change: impl Fn(&mut S, f32, bool) + 'static,
) -> El {
    Slider::new(key, value)
        .label(label)
        .hide_label()
        .range(0.0..=duration.max(1.0))
        .keyboard_step(5.0)
        .fill()
        .on_change(change)
        .build(theme)
        .dir(Direction::Ltr)
}
