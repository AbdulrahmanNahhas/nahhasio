use nahhas_ui::{field, heading, icons, label, muted, quiet};
use rune::{
    Align, Color, Curve, Direction, Easing, El, FileDialogOptions, LiveRegion, ScrollSpec,
    TextEdit, TextStyle, Transition, Tx, col, el, icon, row, text,
};
use rune_kit::{
    Button, ButtonVariant, Callout, CalloutVariant, ControlSize, Field, Kit, TextInput,
};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    Watch,
    connection::{CheckError, ServerInfo, User},
    navigation, settings,
    sources::Source,
    view::error_text,
};

#[derive(Deserialize, Serialize)]
pub struct Account {
    id: Uuid,
    name: String,
    email: String,
}

impl Account {
    pub fn for_library(info: &Result<ServerInfo, CheckError>) -> Vec<Self> {
        info.as_ref()
            .map(|info| Self::load(info.server_id))
            .unwrap_or_default()
    }

    pub fn load(library: Uuid) -> Vec<Self> {
        rune::prefs::Prefs::open("nahhas-watch-accounts")
            .get::<String>(&library.to_string())
            .and_then(|stored| serde_json::from_str(&stored).ok())
            .unwrap_or_default()
    }

    pub fn remember(library: Uuid, user: &User, email: String) -> Vec<Self> {
        let mut accounts = Self::load(library);
        accounts.retain(|entry| entry.id != user.account_id);
        accounts.insert(
            0,
            Self {
                id: user.account_id,
                name: user.name.clone(),
                email,
            },
        );
        accounts.truncate(8);
        if let Ok(stored) = serde_json::to_string(&accounts) {
            let mut prefs = rune::prefs::Prefs::open("nahhas-watch-accounts");
            let _ = prefs.set(&library.to_string(), &stored);
        }
        accounts
    }
}

pub fn render(watch: &Watch, theme: &Kit, dark: bool, width: f32, height: f32) -> El {
    let connected = watch.enrolled && watch.server_info.is_some();
    let choosing_account = connected && !watch.enter_credentials;
    let page_key = match (
        watch.enrolled,
        watch.server_info.is_some(),
        choosing_account,
    ) {
        (false, false, _) => "entry-setup",
        (false, true, _) => "entry-confirm",
        (true, false, _) => "entry-recovery",
        (true, true, true) => "entry-profiles",
        (true, true, false) => "entry-credentials",
    };
    let form = if watch.enrolled {
        sign_in(watch, theme)
    } else {
        connect(watch, theme)
    };
    let panel = col()
        .key("entry-panel")
        .w_full()
        .max_w(if choosing_account { 540.0 } else { 410.0 })
        .min_w(0.0)
        .gap(22.0)
        .children(settings::appearance_feedback(watch, theme))
        .child(
            col()
                .key(page_key)
                .w_full()
                .transition(Transition::asymmetric(
                    Transition::offset(0.0, 8.0).combined(Transition::opacity()),
                    Transition::opacity(),
                ))
                .transition_motion(
                    Curve::tween(0.20, Easing::EASE_OUT),
                    Curve::tween(0.12, Easing::EASE_OUT),
                )
                .child(form),
        );
    let content = col()
        .key("entry-viewport")
        .w_full()
        .h_full()
        .scroll(ScrollSpec::default())
        .child(
            col()
                .w_full()
                .min_h((height - 16.0).max(0.0))
                .px(24.0)
                .pt(56.0)
                .pb(if connected { 64.0 } else { 56.0 })
                .center()
                .child(panel),
        );
    col().key("entry").w_full().h_full().padding(8.0).child(
        el().w_full()
            .h_full()
            .fill(theme.c.bg_deep)
            .radius(theme.radius.lg)
            .border(1.0, theme.c.border_muted)
            .clip_rounded(theme.radius.lg)
            .child(glow(
                theme,
                [0.18, 0.14],
                [width * 0.70, height * 0.75],
                0.28,
            ))
            .child(glow(
                theme,
                [0.90, 0.15],
                [width * 0.44, height * 0.54],
                0.12,
            ))
            .child(content)
            .child(
                row()
                    .pin(Some(14.0), Some(12.0), None, None)
                    .h(28.0)
                    .center_y()
                    .child(navigation::brand(theme).key("entry-brand")),
            )
            .child(
                row()
                    .pin(None, Some(12.0), Some(12.0), None)
                    .gap(4.0)
                    .child(
                        navigation::toolbar_icon(&icons::OUTLINE_VIDEO, "فتح فيديو من الجهاز")
                            .disabled(watch.busy)
                            .on_press(pick_local_video)
                            .build(theme)
                            .key("pick-local-video"),
                    )
                    .child(navigation::appearance(watch, dark, theme)),
            )
            .children(connected.then(|| server_footer(watch, theme))),
    )
}

fn server_footer(watch: &Watch, theme: &Kit) -> El {
    let address = watch.address.text.clone();
    let hint = format!("تغيير الخادم: {address}");
    row()
        .key("entry-server-footer")
        .pin(Some(18.0), None, Some(18.0), Some(14.0))
        .justify_center()
        .transition(Transition::opacity())
        .child(
            quiet(&hint)
                .variant(ButtonVariant::Outline)
                .icon(&icons::SERVER)
                .label_with(move |style, color| {
                    text(address)
                        .font(style)
                        .color(color)
                        .dir(Direction::Ltr)
                        .truncate()
                        .shrink()
                })
                .help(hint)
                .disabled(watch.busy)
                .on_press(Watch::change_server)
                .build(theme)
                .max_w(410.0)
                .key("change-server"),
        )
}

fn glow(theme: &Kit, center: [f32; 2], radius: [f32; 2], strength: f32) -> El {
    let accent = theme.c.bg_accent;
    el().pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
        .radial_gradient(
            center,
            radius,
            [
                (0.0, accent.alpha(strength)),
                (0.40, accent.alpha(strength * 0.62)),
                (1.0, Color::TRANSPARENT),
            ],
        )
        .a11y_hidden()
}

fn form_heading(title: &str, description: &str, theme: &Kit, centered: bool) -> El {
    let title = heading(title, theme).font(TextStyle::new(32.0, 600.0).lh(44.0));
    let description = muted(description, theme);
    let block = col().w_full().gap(6.0).pb(5.0);
    if centered {
        block
            .child(title.w_full().align(Align::Center))
            .child(description.w_full().align(Align::Center))
    } else {
        block.child(title).child(description)
    }
}

fn server_card(name: &str, address: &str, theme: &Kit) -> El {
    col()
        .w_full()
        .min_w(0.0)
        .gap(4.0)
        .padding(12.0)
        .radius(12.0)
        .fill(theme.c.surface_weak)
        .border(1.0, theme.c.border_muted)
        .child(label(name, theme).font(theme.ty.body_medium))
        .child(muted(address, theme).w_full().dir(Direction::Ltr))
}

pub(super) fn form_field(name: &str, control: El, theme: &Kit) -> El {
    Field::new().label(name).control(control).build(theme)
}

fn input(
    edit: &TextEdit,
    name: &str,
    hint: &str,
    watch: &Watch,
    change: fn(&mut Watch) -> &mut TextEdit,
) -> TextInput {
    field(edit, name, hint, Direction::Ltr, watch.busy, change)
        .height(42.0)
        .text_style(TextStyle::new(15.0, 400.0).lh(21.0))
}

fn action(
    title: &str,
    pending: &str,
    enabled: bool,
    watch: &Watch,
    theme: &Kit,
    press: fn(&mut Watch),
) -> El {
    Button::new(if watch.busy { pending } else { title })
        .variant(if watch.busy {
            ButtonVariant::Loading
        } else {
            ButtonVariant::Submit
        })
        .control_size(ControlSize::ExtraLarge)
        .disabled(watch.busy || !enabled)
        .on_press(press)
        .build(theme)
        .w_full()
        .h(44.0)
        .live_region(LiveRegion::Polite)
        .default_button()
}

fn entry_feedback(watch: &Watch, theme: &Kit, recovery: bool) -> Option<El> {
    let error = watch.error.as_ref()?;
    let hint = match (error, recovery) {
        (CheckError::Unavailable, true) => {
            Some("تأكّد من تشغيل الخادم واتصال هذا الجهاز بشبكته، ثم أعد المحاولة.")
        }
        (CheckError::Unavailable, false) => {
            Some("راجع العنوان وتأكّد من إمكانية الوصول إلى الخادم من هذا الجهاز.")
        }
        (CheckError::IdentityChanged, true) => {
            Some("راجع العنوان وهوية الخادم قبل اختيار خادم آخر.")
        }
        _ => None,
    };
    let mut notice = Callout::new().variant(CalloutVariant::Danger).role("alert");
    notice = if let Some(hint) = hint {
        notice.title(error_text(error)).description(hint)
    } else {
        notice.description(error_text(error))
    };
    Some(notice.build(theme).key("watch-error"))
}

fn connect(watch: &Watch, theme: &Kit) -> El {
    let card = col().w_full().gap(16.0);
    let confirmed = watch
        .server
        .as_ref()
        .is_some_and(|server| watch.address.text.trim() == server.address());
    if let Some(info) = watch.server_info.as_ref().filter(|_| confirmed) {
        return card
            .key("server-found")
            .child(form_heading(
                "تأكيد المكتبة",
                "تحقّق من هوية خادمك قبل إضافته.",
                theme,
                true,
            ))
            .child(
                server_card(&info.name, &watch.address.text, theme).child(
                    muted(format!("{} · {}", info.version, info.server_id), theme)
                        .font(theme.ty.small)
                        .w_full()
                        .dir(Direction::Ltr),
                ),
            )
            .children(entry_feedback(watch, theme, false))
            .child(
                action(
                    "اعتمد هذا الخادم",
                    "جارٍ حفظ المكتبة…",
                    true,
                    watch,
                    theme,
                    Watch::enroll,
                )
                .key("enroll"),
            )
            .child(
                quiet("تغيير العنوان")
                    .disabled(watch.busy)
                    .on_press(Watch::change_server)
                    .build(theme),
            );
    }

    let name = "عنوان الخادم";
    card.key("connection-card")
        .child(form_heading(
            "أضف مكتبة المشاهدة",
            "أدخل عنوان خادم نحّاس، ثم افحص الاتصال وأكّد المكتبة.",
            theme,
            true,
        ))
        .child(
            Field::new()
                .label(name)
                .suffix("استخدم عنوان HTTPS دون مسار. يُسمح بـ HTTP على هذا الجهاز فقط.")
                .control(
                    input(&watch.address, name, "https://watch.example", watch, |w| {
                        &mut w.address
                    })
                    .leading_icon(&icons::LINK)
                    .build(theme)
                    .key("server-address"),
                )
                .build(theme),
        )
        .child(certificate_options(watch, theme))
        .children(entry_feedback(watch, theme, false))
        .child(
            action(
                "افحص الاتصال",
                "جارٍ التحقّق من الاتصال…",
                !watch.address.text.trim().is_empty(),
                watch,
                theme,
                Watch::check,
            )
            .key("check-connection"),
        )
        .children(watch.editing_server.then(|| {
            quiet("العودة إلى المكتبة المحفوظة")
                .disabled(watch.busy)
                .on_press(Watch::restore)
                .build(theme)
                .key("cancel-server-change")
        }))
}

fn certificate_options(watch: &Watch, theme: &Kit) -> El {
    let ca = "ملف شهادة الجذر";
    col()
        .w_full()
        .padding(8.0)
        .gap(8.0)
        .radius(12.0)
        .border(1.0, theme.c.border_muted)
        .child(
            quiet("شهادة خاصة (اختياري)")
                .icon(if watch.connection_options { &icons::CHEVRON_DOWN } else { &icons::CHEVRON_LEFT })
                .expanded(watch.connection_options)
                .disabled(watch.busy)
                .on_press(|watch: &mut Watch| {
                    watch.connection_options = !watch.connection_options
                })
                .build(theme)
                .key("connection-options")
                .w_full(),
        )
        .children(watch.connection_options.then(|| {
            col()
                .key("certificate-fields")
                .w_full()
                .px(5.0)
                .pb(5.0)
                .gap(8.0)
                .child(
                    Field::new()
                        .label(ca)
                        .suffix("إذا كان خادمك يستخدم شهادة خاصة، اختر شهادة الجذر العامة بصيغة PEM من مصدر موثوق.")
                        .control(
                            input(&watch.ca_path, ca, "/path/to/home-ca.pem", watch, |w| &mut w.ca_path)
                                .leading_icon(&icons::FILE_DOCUMENT)
                                .build(theme)
                                .key("server-ca"),
                        )
                        .build(theme),
                )
                .child(
                    quiet("اختر ملف الشهادة")
                        .icon(&icons::FOLDER)
                        .disabled(watch.busy)
                        .on_press(pick_certificate)
                        .build(theme)
                        .key("pick-ca"),
                )
        }))
}

fn pick_certificate(watch: &mut Watch, tx: &mut Tx) {
    if watch.busy {
        return;
    }
    tx.open_file(
        FileDialogOptions::default().filter("PEM", &["pem", "crt", "cer"]),
        |watch: &mut Watch, result, _| {
            if watch.busy || watch.enrolled {
                return;
            }
            match result {
                Ok(Some(file)) => match file.to_str() {
                    Some(path) => {
                        watch.ca_path = TextEdit::new(path);
                        watch.error = None;
                    }
                    None => watch.error = Some(CheckError::Certificate),
                },
                Ok(None) => {}
                Err(_) => watch.error = Some(CheckError::Certificate),
            }
        },
    );
}

fn sign_in(watch: &Watch, theme: &Kit) -> El {
    let card = col().w_full().gap(16.0).key("account-entry");
    let Some(info) = &watch.server_info else {
        return card
            .child(form_heading(
                if watch.busy {
                    "جارٍ التحقّق من المكتبة"
                } else {
                    "الاتصال بالمكتبة"
                },
                "سجّل الدخول بعد استعادة الاتصال بخادم مكتبتك.",
                theme,
                true,
            ))
            .child(server_card("الخادم المحفوظ", &watch.address.text, theme).key("saved-server"))
            .children(entry_feedback(watch, theme, true))
            .child(
                action(
                    "أعد فحص الاتصال",
                    "جارٍ فحص الاتصال…",
                    true,
                    watch,
                    theme,
                    Watch::recheck,
                )
                .key("recheck"),
            )
            .child(change_server(watch, theme));
    };
    if !watch.enter_credentials {
        return account_chooser(watch, info, theme);
    }
    let email = "البريد الإلكتروني";
    let password = "كلمة المرور";
    card.child(form_heading(
        "تسجيل الدخول",
        "أدخل بيانات حسابك لمتابعة المشاهدة.",
        theme,
        true,
    ))
    .child(form_field(
        email,
        input(&watch.email, email, "user@example.com", watch, |w| {
            &mut w.email
        })
        .build(theme)
        .key("account-email"),
        theme,
    ))
    .child(form_field(
        password,
        input(&watch.password, password, "", watch, |w| &mut w.password)
            .leading_icon(&icons::LOCK)
            .secure()
            .build(theme)
            .key("account-password"),
        theme,
    ))
    .children(entry_feedback(watch, theme, false))
    .child(
        action(
            "سجّل الدخول",
            "جارٍ تسجيل الدخول…",
            true,
            watch,
            theme,
            Watch::sign_in,
        )
        .key("sign-in"),
    )
    .child(
        quiet("العودة إلى الحسابات")
            .disabled(watch.busy)
            .on_press(|watch: &mut Watch, tx: &mut Tx| {
                watch.enter_credentials = false;
                watch.password = TextEdit::default();
                watch.error = None;
                tx.focus("other-account", true);
            })
            .build(theme)
            .key("back-to-accounts"),
    )
}

fn account_chooser(watch: &Watch, info: &ServerInfo, theme: &Kit) -> El {
    let accounts = watch.entry_accounts.iter().map(|account| {
        let initial = account.name.chars().next().unwrap_or('?').to_string();
        let avatar = text(initial)
            .font(TextStyle::new(32.0, 600.0).lh(42.0))
            .color(theme.c.icon_accent);
        let email = account.email.clone();
        account_tile(
            &account.name,
            avatar,
            watch.busy,
            theme,
            move |watch, tx| {
                open_credentials(watch, tx, &email);
            },
        )
        .key(format!("entry-account-{}", account.id))
        .description(&account.email)
    });
    let other = account_tile(
        if watch.entry_accounts.is_empty() {
            "تسجيل الدخول"
        } else {
            "حساب آخر"
        },
        icon(&icons::PLUS, 28.0).color(theme.c.icon_muted),
        watch.busy,
        theme,
        |watch, tx| open_credentials(watch, tx, ""),
    )
    .key("other-account");
    col()
        .key("account-chooser")
        .w_full()
        .gap(18.0)
        .child(form_heading("من يشاهد؟", &info.name, theme, true))
        .child(
            row()
                .w_full()
                .justify_center()
                .gap(12.0)
                .flex_wrap()
                .children(accounts)
                .child(other),
        )
        .children(entry_feedback(watch, theme, false))
}

fn account_tile(
    name: &str,
    avatar: El,
    busy: bool,
    theme: &Kit,
    select: impl Fn(&mut Watch, &mut Tx) + 'static,
) -> El {
    theme.interactive(
        col()
            .w(104.0)
            .padding(8.0)
            .gap(8.0)
            .items_center()
            .radius(16.0)
            .label(name)
            .child(
                row()
                    .size(72.0, 72.0)
                    .center()
                    .radius(36.0)
                    .fill(theme.on(theme.c.bg_accent.alpha(0.18), theme.c.bg_deep))
                    .border(1.0, theme.c.border_base)
                    .child(avatar)
                    .a11y_hidden(),
            )
            .child(
                label(name, theme)
                    .w_full()
                    .align(Align::Center)
                    .truncate()
                    .a11y_hidden(),
            )
            .on_press(select)
            .disabled(busy),
    )
}

fn open_credentials(watch: &mut Watch, tx: &mut Tx, email: &str) {
    watch.enter_credentials = true;
    watch.email = TextEdit::new(email);
    watch.password = TextEdit::default();
    watch.error = None;
    tx.focus(
        if email.is_empty() {
            "account-email"
        } else {
            "account-password"
        },
        true,
    );
}

fn change_server(watch: &Watch, theme: &Kit) -> El {
    quiet("تغيير الخادم")
        .disabled(watch.busy)
        .on_press(Watch::change_server)
        .build(theme)
        .key("change-server")
}

pub fn local_video(watch: &Watch, theme: &Kit) -> El {
    quiet("فتح فيديو من الجهاز")
        .icon(&icons::OUTLINE_VIDEO)
        .disabled(watch.busy)
        .on_press(pick_local_video)
        .build(theme)
        .key("pick-local-video")
}

fn pick_local_video(watch: &mut Watch, tx: &mut Tx) {
    if !watch.busy {
        tx.open_file(
            FileDialogOptions::default(),
            |watch: &mut Watch, result, _| match result {
                Ok(Some(file)) => watch.play(Source::Local(file)),
                Ok(None) => {}
                Err(_) => watch.error = Some(CheckError::LocalFile),
            },
        );
    }
}

pub fn feedback(watch: &Watch, theme: &Kit) -> Option<El> {
    if let Some(error) = &watch.error {
        Some(
            Callout::new()
                .variant(CalloutVariant::Danger)
                .role("alert")
                .description(error_text(error))
                .build(theme)
                .key("watch-error"),
        )
    } else {
        watch.busy.then(|| {
            muted("جارٍ التحميل…", theme)
                .role("status")
                .key("watch-loading")
        })
    }
}
