//! Shared Rune design system for Nahhas applications.

use std::sync::OnceLock;

use rune::{Color, Direction, El, TextEdit, TextStyle, col, text};
use rune_kit::{Button, ButtonVariant, Kit, PaletteSeed, Slider, State, TextInput};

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
    static LIGHT: OnceLock<Kit> = OnceLock::new();
    static DARK: OnceLock<Kit> = OnceLock::new();
    let (cache, bg, fg, accent) = if dark {
        (&DARK, 0x101c1a, 0xe5eee7, 0x90d8ae)
    } else {
        (&LIGHT, 0xf4f5ee, 0x172b26, 0x237454)
    };
    cache.get_or_init(|| {
        Kit::from_palette(PaletteSeed {
            bg: Color::srgb(bg),
            fg: Color::srgb(fg),
            accent: Color::srgb(accent),
        })
    })
}

pub fn heading(title: &str, kit: &Kit) -> El {
    text(title)
        .font(TextStyle::new(31.0, 600.0).lh(40.0))
        .color(kit.c.text_strong)
        .wrap()
        .role("heading")
}

pub fn surface(kit: &Kit) -> El {
    col()
        .w_full()
        .padding(20.0)
        .gap(14.0)
        .radius(18.0)
        .fill(kit.c.surface_raised)
        .border(1.0, kit.c.border_weak)
}

pub fn button<S: 'static>(label: &str, theme: &Kit, press: impl Fn(&mut S) + 'static) -> El {
    Button::new(label)
        .variant(ButtonVariant::Outline)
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
        .variant(ButtonVariant::Submit)
        .state(if disabled {
            State::Disabled
        } else {
            State::Rest
        })
        .on_press(press)
        .build(theme)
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
        .height(42.0)
        .width(None)
        .dir(direction)
        .state(if disabled {
            State::Disabled
        } else {
            State::Rest
        })
        .on_edit(lens)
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
