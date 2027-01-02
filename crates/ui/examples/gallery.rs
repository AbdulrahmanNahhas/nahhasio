use nahhas_ui::{
    FAMILIES, FONTS, Language, button, field, heading, kit, label, primary, surface, timeline,
};
use rune::{AppSpec, Cx, Direction, El, ScrollSpec, TextEdit, col, row, text};
use rune_kit::{Callout, CalloutVariant, shell::SidebarRow};

#[derive(Default)]
struct Gallery {
    language: Language,
    dark: Option<bool>,
    sample: TextEdit,
    seconds: f32,
    saved: bool,
    filter_selected: bool,
}

fn view(gallery: &Gallery, cx: &mut Cx<Gallery>) -> El {
    cx.press_on_return();
    cx.press_cursor(rune::Cursor::Pointer);
    let language = gallery.language;
    let dark = gallery.dark.unwrap_or_else(|| cx.system_dark());
    let theme = kit(dark);
    let controls = row()
        .gap(8.0)
        .child(
            button(
                language.text("English", "العربية"),
                theme,
                |gallery: &mut Gallery| gallery.language = gallery.language.next(),
            )
            .key("language"),
        )
        .child(
            button(
                language.text("تبديل المظهر", "Switch appearance"),
                theme,
                move |gallery: &mut Gallery| gallery.dark = Some(!dark),
            )
            .key("appearance"),
        );
    let field_label = language.text("حقل نصّي تجريبي", "Sample input");
    let samples = surface(theme)
        .key("forms")
        .child(
            text(field_label)
                .font(theme.ty.body_medium)
                .color(theme.c.text_strong),
        )
        .child(
            field(
                &gallery.sample,
                field_label,
                language.text("جرّب الكتابة هنا", "Type here to try the field"),
                Direction::Auto,
                false,
                |gallery: &mut Gallery| &mut gallery.sample,
            )
            .build(theme)
            .key("sample-input"),
        )
        .child(
            row()
                .gap(8.0)
                .child(
                    primary(
                        language.text("حفظ", "Save"),
                        theme,
                        false,
                        |g: &mut Gallery| g.saved = true,
                    )
                    .key("save"),
                )
                .child(
                    button(
                        language.text("مسح", "Clear"),
                        theme,
                        |g: &mut Gallery| {
                            g.saved = false;
                            g.sample = TextEdit::default();
                        },
                    )
                    .key("clear"),
                )
                .child(
                    primary(
                        language.text("معطّل", "Disabled"),
                        theme,
                        true,
                        |_: &mut Gallery| {},
                    )
                    .key("disabled"),
                ),
        )
        .children(gallery.saved.then(|| {
            Callout::new()
                .role("status")
                .variant(CalloutVariant::Success)
                .description(language.text("تم حفظ المثال لهذه الجلسة.", "Saved for this session."))
                .build(theme)
                .key("saved")
        }));
    let playback = surface(theme)
        .key("playback")
        .child(label(
            language.text("التشغيل · مقطع تجريبي", "Playback · Sample clip"),
            theme,
        ))
        .child(timeline(
            "preview-seek",
            language.text("موضع التشغيل", "Playback position"),
            gallery.seconds,
            120.0,
            theme,
            |g: &mut Gallery, v, _| g.seconds = v,
        ))
        .child(
            label(
                format!(
                    "{:02}:{:02} / 02:00",
                    gallery.seconds as u32 / 60,
                    gallery.seconds as u32 % 60
                ),
                theme,
            )
            .dir(Direction::Ltr),
        );
    let messages = surface(theme)
        .key("feedback")
        .child(label(language.text("التنبيهات", "Notifications"), theme))
        .child(
            Callout::new()
                .variant(CalloutVariant::Info)
                .description(language.text(
                    "تظهر هنا معلومات عن الإجراء.",
                    "Use this surface for contextual information.",
                ))
                .build(theme),
        )
        .child(
            Callout::new()
                .variant(CalloutVariant::Danger)
                .description(
                    language.text("تعذّر الاتصال بالخادم.", "Could not connect to the server."),
                )
                .build(theme),
        );
    let navigation = surface(theme)
        .key("navigation")
        .child(label(language.text("التنقّل", "Navigation"), theme))
        .child(
            SidebarRow::new(language.text("نظرة عامة", "Overview"))
                .icon(theme.glyph.check)
                .selected(!gallery.filter_selected)
                .on_select(|gallery: &mut Gallery, _| gallery.filter_selected = false)
                .build(theme)
                .key("overview"),
        )
        .child(
            SidebarRow::new(language.text("البحث", "Search"))
                .icon(theme.glyph.search)
                .selected(gallery.filter_selected)
                .on_select(|gallery: &mut Gallery, _| gallery.filter_selected = true)
                .build(theme)
                .key("search"),
        );
    let content = col()
        .w_full()
        .max_w(660.0)
        .gap(16.0)
        .child(heading(
            language.text("مكوّنات نحّاس", "Nahhas component gallery"),
            theme,
        ))
        .child(controls)
        .child(samples)
        .child(navigation)
        .child(playback)
        .child(messages);
    language.apply(
        col()
            .key("gallery")
            .w_full()
            .h_full()
            .fill(theme.c.page)
            .scroll(ScrollSpec::default())
            .child(col().w_full().items_center().padding(20.0).child(content)),
    )
}

fn main() {
    rune::run(AppSpec::<Gallery> {
        min_size: Some((330.0, 360.0)),
        fonts: FONTS,
        families: FAMILIES,
        scenes: &[
            ("arabic-light", |gallery| gallery.dark = Some(false)),
            ("english-light", |gallery| {
                gallery.language = Language::English;
                gallery.dark = Some(false);
            }),
            ("arabic-dark", |gallery| gallery.dark = Some(true)),
        ],
        ..AppSpec::new(
            "Nahhas Component Gallery",
            (760.0, 600.0),
            Gallery::default,
            view,
        )
    });
}
