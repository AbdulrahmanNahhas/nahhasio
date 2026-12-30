use nahhas_ui::{field, heading, icons, label, muted, primary, quiet};
use rune::{Direction, El, FileDialogOptions, ScrollSpec, TextEdit, Tx, col, row};
use rune_kit::{Callout, CalloutVariant, Field, Kit, TextInput, shell::Page};

use crate::{
    Watch, connection::CheckError, navigation, settings, sources::Source, view::error_text,
};

pub fn render(watch: &Watch, theme: &Kit, dark: bool, height: f32) -> El {
    let form = if watch.enrolled {
        sign_in(watch, theme)
    } else {
        connect(watch, theme)
    };
    let content = col()
        .key("entry-viewport")
        .w_full()
        .h_full()
        .scroll(ScrollSpec::default())
        .child(
            col()
                .w_full()
                .min_h((height - 66.0).max(0.0))
                .px(18.0)
                .py(24.0)
                .center()
                .child(
                    col()
                        .w_full()
                        .max_w(420.0)
                        .gap(10.0)
                        .children(settings::appearance_feedback(watch, theme))
                        .child(form)
                        .child(row().justify_center().child(local_video(watch, theme))),
                ),
        );
    Page::new(content)
        .key("entry")
        .leading(navigation::brand(theme))
        .trailing(navigation::appearance(watch, dark, theme))
        .toolbar_in_panel()
        .window_drag(false)
        .build(theme)
}

fn form_heading(title: &str, description: &str, theme: &Kit) -> El {
    col()
        .gap(5.0)
        .child(heading(title, theme))
        .child(muted(description, theme))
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
}

fn action(title: &str, pending: &str, watch: &Watch, theme: &Kit, press: fn(&mut Watch)) -> El {
    primary(
        if watch.busy { pending } else { title },
        theme,
        watch.busy,
        press,
    )
    .w_full()
    .default_button()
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
            ))
            .child(
                col()
                    .w_full()
                    .gap(5.0)
                    .padding(12.0)
                    .radius(8.0)
                    .fill(theme.c.surface_weak)
                    .child(label(&info.name, theme).font(theme.ty.body_medium))
                    .child(muted(&watch.address.text, theme).dir(Direction::Ltr))
                    .child(
                        muted(format!("{} · {}", info.version, info.server_id), theme)
                            .font(theme.ty.small)
                            .dir(Direction::Ltr),
                    ),
            )
            .children(feedback(watch, theme))
            .child(
                action(
                    "اعتمد هذا الخادم",
                    "جارٍ حفظ المكتبة…",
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
    let ca = "ملف شهادة الجذر";
    card.key("connection-card")
        .child(form_heading(
            "أضف مكتبة المشاهدة",
            "أدخل عنوان خادم نحّاس لفتح مكتبتك.",
            theme,
        ))
        .child(form_field(
            name,
            input(&watch.address, name, "https://watch.example", watch, |w| {
                &mut w.address
            })
            .build(theme)
            .key("server-address"),
            theme,
        ))
        .child(
            row().justify_start().child(
                quiet("شهادة الخادم الخاصة")
                    .expanded(watch.connection_options)
                    .disabled(watch.busy)
                    .on_press(|watch: &mut Watch| {
                        watch.connection_options = !watch.connection_options
                    })
                    .build(theme)
                    .key("connection-options"),
            ),
        )
        .children(watch.connection_options.then(|| {
            col()
                .gap(6.0)
                .child(
                    Field::new()
                        .label(ca)
                        .suffix("أضف ملف PEM إذا كان خادمك يستخدم شهادة خاصة.")
                        .control(
                            input(&watch.ca_path, ca, "/path/to/home-ca.pem", watch, |w| {
                                &mut w.ca_path
                            })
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
        .children(feedback(watch, theme))
        .child(
            action(
                "افحص الاتصال",
                "جارٍ التحقّق من الاتصال…",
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
                "يلزم الاتصال بالخادم المحفوظ قبل تسجيل الدخول.",
                theme,
            ))
            .child(muted(&watch.address.text, theme).dir(Direction::Ltr))
            .children(feedback(watch, theme))
            .child(
                action(
                    "أعد فحص الاتصال",
                    "جارٍ فحص الاتصال…",
                    watch,
                    theme,
                    Watch::recheck,
                )
                .key("recheck"),
            )
            .child(change_server(watch, theme));
    };
    let email = "البريد الإلكتروني";
    let password = "كلمة المرور";
    card.child(form_heading(
        "تسجيل الدخول",
        "مرحبًا بك مجددًا. تابع المشاهدة من مكتبتك.",
        theme,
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
            .secure()
            .build(theme)
            .key("account-password"),
        theme,
    ))
    .children(feedback(watch, theme))
    .child(
        action(
            "سجّل الدخول",
            "جارٍ تسجيل الدخول…",
            watch,
            theme,
            Watch::sign_in,
        )
        .key("sign-in"),
    )
    .child(muted(&info.name, theme))
    .child(change_server(watch, theme))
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
        .on_press(|watch: &mut Watch, tx: &mut Tx| {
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
        })
        .build(theme)
        .key("pick-local-video")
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
