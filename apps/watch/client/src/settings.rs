pub mod admin;

use nahhas_ui::{field, heading, icons, label, muted, primary, quiet, surface};
use rune::{Direction, El, TextEdit, col, row};
use rune_kit::{
    Callout, CalloutVariant, Dialog, Kit, RadioGroup, RadioItem,
    shell::{SidebarRow, SidebarSection},
};

use crate::{
    Watch, connection::CheckError, entry::form_field, navigation::Section, view::error_text,
};

const ADMIN_GROUPS: &[(&str, &[Section])] = &[
    ("الخادم", &[Section::ServerHealth, Section::ServerJobs]),
    (
        "الوصول",
        &[Section::Family, Section::Restrictions, Section::Devices],
    ),
    ("المصادر", &[Section::Providers, Section::TorrentAddons]),
];

#[derive(Clone, Copy, PartialEq, Eq)]
pub(super) enum Confirmation {
    SignOut,
    SwitchAccount,
    SwitchServer,
}

#[derive(Default)]
pub(super) struct PasswordForm {
    pub current: TextEdit,
    pub replacement: TextEdit,
    confirmation: TextEdit,
    pub changed: bool,
}

impl PasswordForm {
    pub fn valid(&self) -> bool {
        (1..=128).contains(&self.current.text.chars().count())
            && (6..=128).contains(&self.replacement.text.chars().count())
            && self.replacement.text == self.confirmation.text
    }
}

pub fn render(watch: &Watch, theme: &Kit, width: f32) -> El {
    let Some(session) = &watch.session else {
        return col();
    };
    let account = surface(theme)
        .gap(8.0)
        .key("settings-account")
        .child(section_title("حسابي", theme))
        .child(
            col()
                .items_start()
                .gap(2.0)
                .child(label(&session.user.name, theme))
                .child(muted(&session.user.email, theme).dir(Direction::Ltr)),
        )
        .child(route(Section::Profile, theme))
        .child(route(Section::Password, theme))
        .child(row().justify_start().child(sign_out_button(watch, theme)));
    let general = col()
        .w_full()
        .gap(16.0)
        .child(account)
        .child(appearance(watch, theme))
        .child(connection(watch, theme))
        .child(
            surface(theme)
                .key("development-tools")
                .gap(8.0)
                .child(section_title("أدوات التطوير", theme))
                .child(route(Section::CardLab, theme)),
        );
    let page = col()
        .w_full()
        .gap(16.0)
        .key("settings-page")
        .child(heading("الإعدادات", theme));
    if session.user.is_admin {
        let mut admin = surface(theme)
            .key("server-settings")
            .child(section_title("إدارة الخادم", theme));
        for &(name, pages) in ADMIN_GROUPS {
            admin = admin.child(
                SidebarSection::new(name)
                    .rows(pages.iter().copied().map(|page| route(page, theme)))
                    .build(theme),
            );
        }
        if width >= 620.0 {
            return page.child(
                row()
                    .w_full()
                    .gap(16.0)
                    .items_start()
                    .child(general.grow(1.0).w(0.0))
                    .child(admin.w(225.0).min_w(225.0)),
            );
        }
        return page.max_w(660.0).child(general).child(admin);
    }
    page.max_w(660.0).child(general)
}

fn section_title(title: &str, theme: &Kit) -> El {
    label(title, theme)
        .font(theme.ty.body_medium)
        .role("heading")
}

fn route(section: Section, theme: &Kit) -> El {
    let (key, title, glyph) = section.display();
    SidebarRow::new(title)
        .icon(glyph)
        .on_select(move |watch: &mut Watch, _| watch.follow(section.destination()))
        .build(theme)
        .key(format!("open-{key}"))
}

fn appearance(watch: &Watch, theme: &Kit) -> El {
    let mut choices = RadioGroup::new()
        .label("مظهر التطبيق")
        .hide_label()
        .disabled(watch.appearance_pending);
    for (key, title, preference) in [
        ("system", "حسب النظام", None),
        ("light", "فاتح", Some(false)),
        ("dark", "داكن", Some(true)),
    ] {
        choices = choices.item(
            RadioItem::new(title, watch.dark == preference)
                .key(key)
                .on_select(move |watch: &mut Watch| watch.set_appearance(preference)),
        );
    }
    surface(theme)
        .key("settings-appearance")
        .child(section_title("المظهر", theme))
        .child(choices.build(theme))
        .children(appearance_feedback(watch, theme))
}

pub(super) fn appearance_feedback(watch: &Watch, theme: &Kit) -> Option<El> {
    watch.appearance_error.then(|| {
        Callout::new()
            .role("alert")
            .variant(CalloutVariant::Danger)
            .description(error_text(&CheckError::AppearanceStorage))
            .build(theme)
    })
}

fn connection(watch: &Watch, theme: &Kit) -> El {
    let mut panel = surface(theme)
        .gap(9.0)
        .items_start()
        .key("settings-connection")
        .child(section_title("اتصال المكتبة", theme));
    if let Some(info) = &watch.server_info {
        panel = panel
            .child(label(&info.name, theme))
            .child(muted(
                format!("إصدار الخادم: \u{2066}{}\u{2069}", info.version),
                theme,
            ))
            .child(muted(
                format!("واجهة الخادم: \u{2066}{}\u{2069}", info.api_version),
                theme,
            ))
            .child(capability(
                "ملفات الوسائط",
                info.capabilities.stored_media,
                theme,
            ))
            .child(capability(
                "تشغيل التورنت",
                info.capabilities.torrent_playback,
                theme,
            ));
    }
    if let Some(server) = &watch.server {
        panel = panel
            .child(muted(server.address(), theme).dir(Direction::Ltr))
            .child(muted(
                if server.address().starts_with("https:") {
                    "اتصال عبر HTTPS"
                } else {
                    "اتصال محلي على هذا الجهاز"
                },
                theme,
            ));
    }
    panel
        .child(muted(
            format!(
                "إصدار التطبيق: \u{2066}{}\u{2069}",
                env!("CARGO_PKG_VERSION")
            ),
            theme,
        ))
        .child(
            quiet("افحص الاتصال")
                .icon(&icons::CHECK)
                .disabled(watch.busy)
                .on_press(Watch::check_connection)
                .build(theme)
                .key("settings-check-connection"),
        )
        .children(watch.connection_ms.map(|elapsed| {
            success(
                "connection-verified",
                format!("تمّ التحقّق من هوية الخادم في \u{2066}{elapsed}\u{2069} ملّي ثانية."),
                theme,
            )
        }))
        .child(
            quiet("تغيير المكتبة")
                .icon(&icons::SERVER)
                .disabled(watch.busy)
                .on_press(|watch: &mut Watch| {
                    watch.settings_confirmation = Some(Confirmation::SwitchServer)
                })
                .build(theme)
                .key("switch-server"),
        )
}

fn capability(name: &str, enabled: Option<bool>, theme: &Kit) -> El {
    let status = match enabled {
        Some(true) => "متاح",
        Some(false) => "غير متاح",
        None => "غير معروف",
    };
    muted(format!("{name}: {status}"), theme)
}

pub fn sign_out_button(watch: &Watch, theme: &Kit) -> El {
    quiet("تسجيل الخروج")
        .disabled(watch.busy)
        .on_press(|watch: &mut Watch| watch.settings_confirmation = Some(Confirmation::SignOut))
        .build(theme)
        .key("sign-out")
}

pub fn confirmation(watch: &Watch, theme: &Kit, overlays: &mut Vec<El>) {
    let Some(kind) = watch.settings_confirmation else {
        return;
    };
    let (title, trigger, message, action): (_, _, _, fn(&mut Watch)) = match kind {
        Confirmation::SignOut => (
            "تسجيل الخروج",
            "sign-out",
            "هل تريد إنهاء هذه الجلسة؟",
            Watch::sign_out,
        ),
        Confirmation::SwitchAccount => (
            "تبديل الحساب",
            "sidebar-switch-account",
            "ستنتهي الجلسة الحالية لتتمكّن من اختيار حساب آخر.",
            Watch::sign_out,
        ),
        Confirmation::SwitchServer => (
            "تغيير المكتبة",
            "switch-server",
            "سينتهي تسجيل الدخول قبل اختيار مكتبة أخرى.",
            Watch::switch_server,
        ),
    };
    let dismiss = |watch: &mut Watch| watch.settings_confirmation = None;
    Dialog::new("settings-confirmation", title)
        .open(true)
        .width(380.0)
        .fit()
        .description(message)
        .close_label("إغلاق")
        .focus_return(trigger)
        .on_close(dismiss)
        .footer(
            row()
                .gap(8.0)
                .center_y()
                .child(
                    quiet("إلغاء")
                        .on_press(dismiss)
                        .build(theme)
                        .key("cancel-settings-action"),
                )
                .child(primary(title, theme, watch.busy, action).key("confirm-settings-action")),
        )
        .build(theme, overlays);
}

pub fn password(watch: &Watch, theme: &Kit) -> El {
    let form = &watch.password_form;
    let mut page = col()
        .w_full()
        .max_w(455.0)
        .gap(16.0)
        .key("password-page")
        .child(heading("تغيير كلمة المرور", theme));
    if form.changed {
        return page.child(success("password-changed", "تمّ تحديث كلمة المرور.", theme));
    }
    for (name, key, edit, lens) in [
        (
            "كلمة المرور الحالية",
            "current-password",
            &form.current,
            (|w: &mut Watch| &mut w.password_form.current) as fn(&mut Watch) -> &mut TextEdit,
        ),
        (
            "كلمة المرور الجديدة",
            "new-password",
            &form.replacement,
            |w| &mut w.password_form.replacement,
        ),
        (
            "أكّد كلمة المرور الجديدة",
            "confirm-password",
            &form.confirmation,
            |w| &mut w.password_form.confirmation,
        ),
    ] {
        page = page.child(form_field(
            name,
            field(edit, name, "", Direction::Ltr, watch.busy, lens)
                .secure()
                .build(theme)
                .key(key),
            theme,
        ));
    }
    page.child(muted(
        "استخدم ٦ إلى ١٢٨ حرفًا. سيؤدي الحفظ إلى إنهاء الجلسات الأخرى.",
        theme,
    ))
    .children(
        (!form.confirmation.text.is_empty() && form.replacement.text != form.confirmation.text)
            .then(|| muted("كلمتا المرور غير متطابقتين.", theme)),
    )
    .child(
        primary(
            "احفظ كلمة المرور",
            theme,
            watch.busy || !form.valid(),
            Watch::submit_password,
        )
        .default_button()
        .key("save-password"),
    )
}

fn success(key: &str, message: impl Into<String>, theme: &Kit) -> El {
    Callout::new()
        .role("status")
        .variant(CalloutVariant::Success)
        .description(message)
        .build(theme)
        .key(key)
}
