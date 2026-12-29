use nahhas_ui::{Language, heading, kit, label, surface};
use rune::{Cx, Direction, El, ScrollSpec, TextEdit, col, el, row, text};
use rune_kit::{Button, Callout, CalloutVariant, Kit, TextInput};
use uuid::Uuid;

use crate::{
    Watch,
    catalog::{Browse, Change, Destination, Page, Shelf, Unit, ViewerState, WorkDetail},
    connection::{CheckError, ServerInfo},
    playback::{Phase, Playback},
    sources::Target,
};
use watch_mpv::Command;

pub fn render(watch: &Watch, cx: &mut Cx<Watch>) -> El {
    cx.press_on_return();
    let dark = watch.dark.unwrap_or_else(|| cx.system_dark());
    let theme = kit(dark);
    if let Some(player) = &watch.player {
        let unit = match (&watch.page, player.target) {
            (Some(Page::Work(_, state)), Some(target)) => state.unit(target),
            _ => None,
        };
        return player_view(player, cx.is_full_screen(), unit);
    }
    let header = row()
        .key("watch-header")
        .center_y()
        .justify_between()
        .gap(8.0)
        .child(
            text("نحّاس · مشاهدة")
                .font(theme.ty.body_medium)
                .color(theme.c.text_accent),
        )
        .child(
            button(
                if dark { "فاتح" } else { "داكن" },
                theme,
                move |watch| {
                    watch.dark = Some(!dark);
                },
            )
            .key("appearance"),
        );
    let page = if watch.session.is_some() {
        viewer(watch, theme)
    } else if watch.enrolled {
        account_entry(watch, theme)
    } else {
        connection(watch, theme)
    };
    let content = col()
        .w_full()
        .max_w(900.0)
        .gap(16.0)
        .child(header)
        .child(page)
        .children(
            (watch.session.is_none() || matches!(watch.page, Some(Page::Home(_)))).then(|| {
                row()
                    .w_full()
                    .gap(6.0)
                    .child(
                        field(
                            &watch.local_path,
                            "مسار ملف الفيديو",
                            "/path/to/video.mp4",
                            Direction::Ltr,
                            false,
                            |w| &mut w.local_path,
                        )
                        .build(theme)
                        .grow(1.0)
                        .key("local-path"),
                    )
                    .child(button("تشغيل ملف محلي", theme, Watch::play_local).key("play-local"))
            }),
        )
        .children(watch.busy.then(|| {
            Callout::new()
                .role("status")
                .description("جارٍ التحميل…")
                .build(theme)
                .key("watch-loading")
        }))
        .children(watch.error.as_ref().map(|error| {
            Callout::new()
                .variant(CalloutVariant::Danger)
                .role("alert")
                .description(error_text(error))
                .build(theme)
                .key("watch-error")
        }));
    Language::Arabic.apply(
        col()
            .key("watch")
            .w_full()
            .h_full()
            .fill(theme.c.page)
            .scroll(ScrollSpec::default())
            .child(col().w_full().items_center().padding(20.0).child(content)),
    )
}

fn player_view(player: &Playback, full: bool, unit: Option<&Unit>) -> El {
    let theme = kit(true);
    let mut screen = col()
        .key("player")
        .w_full()
        .h_full()
        .fill(theme.c.page)
        .gap(8.0)
        .padding(10.0)
        .child(
            el().key("video")
                .label("الفيديو")
                .w_full()
                .grow(1.0)
                .fill(rune::Color::srgb(0))
                .native_surface(&player.surface, rune::SurfaceFit::Fit),
        );
    match player.phase {
        Phase::Preparing => {
            screen = screen.child(
                label("جارٍ تجهيز الفيديو…", theme)
                    .role("status")
                    .key("preparing"),
            )
        }
        Phase::Failed => {
            screen = screen.child(
                label("تعذّر تشغيل الفيديو. تحقّق من المصدر والاتصال.", theme)
                    .role("alert")
                    .key("player-error"),
            )
        }
        Phase::Playing(s) => {
            let control = |key: &'static str, title: &str, command: Command| {
                button(title, theme, move |w| {
                    if let Some(p) = &w.player {
                        p.send(command);
                    }
                })
                .key(key)
            };
            let clock = |t: f64| {
                format!(
                    "{:02}:{:02}:{:02}",
                    t as u64 / 3600,
                    t as u64 / 60 % 60,
                    t as u64 % 60
                )
            };
            let pause = if s.ended != 0 {
                control("replay", "إعادة", Command::Replay)
            } else if s.paused != 0 {
                control("resume", "متابعة", Command::Pause)
            } else {
                control("pause", "إيقاف مؤقت", Command::Pause)
            };
            screen = screen
                .children(
                    unit.filter(|u| u.is_released && s.duration >= 1.0)
                        .map(|u| {
                            let seconds = u.position_seconds;
                            row()
                                .key("progress-controls")
                                .center()
                                .gap(6.0)
                                .child(
                                    Button::new("حفظ التقدّم والخروج")
                                        .build(theme)
                                        .key("save-progress")
                                        .on_press(move |w: &mut Watch, tx: &mut rune::Tx| {
                                            w.save_position();
                                            if full {
                                                tx.set_full_screen(false);
                                            }
                                        }),
                                )
                                .children((seconds > 0 && !u.is_played).then(|| {
                                    control(
                                        "resume-saved",
                                        &format!("متابعة من {}", clock(seconds.into())),
                                        Command::Seek(seconds.into()),
                                    )
                                }))
                        }),
                )
                .child(nahhas_ui::timeline(
                    "seek",
                    "موضع التشغيل",
                    player.scrub.unwrap_or(s.position as f32),
                    s.duration as f32,
                    theme,
                    |w: &mut Watch, value, done| {
                        if let Some(p) = &mut w.player {
                            p.scrub = (!done).then_some(value);
                            if done {
                                p.send(Command::Seek(value.into()));
                            }
                        }
                    },
                ))
                .child(
                    label(
                        format!("{} / {}", clock(s.position), clock(s.duration)),
                        theme,
                    )
                    .dir(Direction::Ltr)
                    .key("player-time"),
                )
                .children(
                    (s.buffering != 0)
                        .then(|| label("جارٍ التخزين المؤقت…", theme).key("buffering")),
                )
                .child(
                    row()
                        .key("transport")
                        .gap(6.0)
                        .center()
                        .child(control("seek-forward", "تقديم ١٠ ث", Command::Forward))
                        .child(pause)
                        .child(control("seek-back", "رجوع ١٠ ث", Command::Back)),
                )
                .child(
                    row()
                        .key("tracks")
                        .gap(6.0)
                        .center()
                        .child(control(
                            "audio",
                            &format!("الصوت · {}", s.audio),
                            Command::Audio,
                        ))
                        .child(control(
                            "subtitles",
                            &format!("الترجمة · {}", s.subtitle),
                            Command::Subtitle,
                        ))
                        .child(control("mute", "كتم الصوت", Command::Mute)),
                );
        }
    }
    Language::Arabic.apply(
        screen.child(
            row()
                .key("player-window")
                .center()
                .gap(8.0)
                .child(
                    Button::new(if full {
                        "تصغير"
                    } else {
                        "ملء الشاشة"
                    })
                    .build(theme)
                    .on_press(move |_: &mut Watch, tx: &mut rune::Tx| tx.set_full_screen(!full))
                    .key("fullscreen"),
                )
                .child(
                    Button::new("إغلاق المشغّل")
                        .build(theme)
                        .on_press(move |w: &mut Watch, tx: &mut rune::Tx| {
                            w.close_player();
                            if full {
                                tx.set_full_screen(false);
                            }
                        })
                        .key("close-player"),
                ),
        ),
    )
}

fn media(watch: &Watch, target: Target, theme: &Kit) -> El {
    let mut content = col().gap(6.0).child(
        row()
            .gap(6.0)
            .child(
                button("ملفات الخادم", theme, move |w| {
                    w.choices(target, false)
                })
                .key("linked-files"),
            )
            .child(
                button("مصادر التورنت", theme, move |w| {
                    w.choices(target, true)
                })
                .key("torrent-sources"),
            ),
    );
    if let Some(Page::Work(_, state)) = &watch.page
        && let Some(unit) = state.unit(target)
    {
        let played = unit.is_played;
        content = content.child(
            button(
                if played {
                    "إلغاء علامة المشاهدة"
                } else {
                    "وضع علامة تمت المشاهدة"
                },
                theme,
                move |w| w.change(Change::Watched(target, !played)),
            )
            .key(if played { "unwatch" } else { "mark-watched" }),
        );
        if unit.position_seconds > 0 {
            content = content.child(
                label(format!("آخر موضع: {} ث", unit.position_seconds), theme)
                    .key("saved-position"),
            );
        }
    }
    if let Some(choices) = &watch.sources
        && choices.target == target
    {
        if choices.items.is_empty() {
            content = content.child(label("لا توجد مصادر متاحة.", theme));
        }
        for (i, (title, source)) in choices.items.iter().enumerate() {
            let source = source.clone();
            content = content.child(
                button(title, theme, move |w| w.play(source.clone())).key(format!("play-{i}")),
            );
        }
    }
    content
}

fn button(label: &str, theme: &Kit, press: impl Fn(&mut Watch) + 'static) -> El {
    nahhas_ui::button(label, theme, press)
}

fn submit(label: &str, theme: &Kit, watch: &Watch, press: fn(&mut Watch)) -> El {
    nahhas_ui::primary(label, theme, watch.busy, press).default_button()
}

fn field(
    edit: &TextEdit,
    label: &str,
    help: &str,
    direction: Direction,
    busy: bool,
    lens: fn(&mut Watch) -> &mut TextEdit,
) -> TextInput {
    nahhas_ui::field(edit, label, help, direction, busy, lens)
}

fn connection(watch: &Watch, theme: &Kit) -> El {
    let confirmed = watch
        .server
        .as_ref()
        .is_some_and(|server| watch.address.text.trim() == server.address());
    let panel = surface(theme).child(heading("أضف مكتبة المشاهدة", theme));
    if let Some(info) = watch.server_info.as_ref().filter(|_| confirmed) {
        return panel
            .key("server-found")
            .child(server_label(info, theme))
            .child(label("تحقّق من معرّف الخادم قبل إضافته.", theme))
            .child(submit("اعتمد هذا الخادم", theme, watch, Watch::enroll).key("enroll"))
            .child(button("تغيير العنوان", theme, Watch::change_server));
    }
    panel
        .key("connection-card")
        .child(label("عنوان الخادم", theme))
        .child(
            field(
                &watch.address,
                "عنوان الخادم",
                "https://watch.example",
                Direction::Ltr,
                watch.busy,
                |w| &mut w.address,
            )
            .build(theme)
            .key("server-address"),
        )
        .child(label("ملف شهادة جذر الخادم المنزلي (اختياري)", theme))
        .child(
            field(
                &watch.ca_path,
                "مسار ملف الشهادة",
                "/path/to/home-ca.pem",
                Direction::Ltr,
                watch.busy,
                |w| &mut w.ca_path,
            )
            .build(theme)
            .key("server-ca"),
        )
        .child(submit("افحص الاتصال", theme, watch, Watch::check).key("check-connection"))
}

fn server_label(info: &ServerInfo, theme: &Kit) -> El {
    col()
        .gap(5.0)
        .child(label(&info.name, theme))
        .child(label(format!("{} · {}", info.version, info.server_id), theme).dir(Direction::Ltr))
}

fn account_entry(watch: &Watch, theme: &Kit) -> El {
    let panel = surface(theme)
        .key("account-entry")
        .child(heading("تسجيل الدخول", theme));
    let panel = if let Some(info) = &watch.server_info {
        panel
            .child(server_label(info, theme))
            .child(label("البريد الإلكتروني", theme))
            .child(
                field(
                    &watch.email,
                    "البريد الإلكتروني",
                    "user@example.com",
                    Direction::Ltr,
                    watch.busy,
                    |w| &mut w.email,
                )
                .build(theme)
                .key("account-email"),
            )
            .child(label("كلمة المرور", theme))
            .child(
                field(
                    &watch.password,
                    "كلمة المرور",
                    "",
                    Direction::Ltr,
                    watch.busy,
                    |w| &mut w.password,
                )
                .secure()
                .build(theme)
                .key("account-password"),
            )
            .child(submit("سجّل الدخول", theme, watch, Watch::sign_in).key("sign-in"))
    } else {
        panel.child(submit("أعد فحص الاتصال", theme, watch, Watch::recheck).key("recheck"))
    };
    panel.children(
        (!watch.busy)
            .then(|| button("تغيير الخادم", theme, Watch::change_server).key("change-server")),
    )
}

fn viewer(watch: &Watch, theme: &Kit) -> El {
    let nav = row()
        .gap(6.0)
        .child(button("الرئيسية", theme, |w| w.navigate(Destination::Home)).key("home"))
        .child(
            button("استعراض", theme, |w| {
                w.navigate(Destination::Browse(Browse {
                    number: 1,
                    ..Default::default()
                }));
            })
            .key("browse"),
        )
        .child(button("الحساب", theme, |w| w.navigate(Destination::Account)).key("account"));
    let search = row()
        .gap(6.0)
        .child(
            field(
                &watch.search,
                "عبارة البحث",
                "ابحث في الفهرس",
                Direction::Auto,
                watch.busy,
                |w| &mut w.search,
            )
            .build(theme)
            .key("catalog-search")
            .grow(1.0),
        )
        .child(submit("ابحث", theme, watch, Watch::search).key("search"));
    let page = match &watch.page {
        Some(Page::Home(home)) => {
            let mut section = surface(theme).child(heading("الرئيسية", theme));
            for (key, title, items) in [
                ("resume", "تابع المشاهدة", &home.resume),
                ("next", "التالي", &home.next_up),
                ("following", "حلقات تتابعها", &home.following_episodes),
                ("recent", "أحدث الحلقات", &home.recent_episodes),
            ] {
                if items.is_empty() {
                    continue;
                }
                let mut group = col().key(key).gap(8.0).child(label(title, theme));
                for item in items {
                    let work = item.work.id;
                    let installment = item.installment_id;
                    let episode = item.episode_id;
                    let mut title = format!("{} · {}", item.work.title(), item.installment_title);
                    if let Some(number) = &item.episode_number {
                        title.push_str(&format!(" · الحلقة {number}"));
                    }
                    if item.position_seconds > 0 {
                        title.push_str(&format!(
                            " · {}:{:02}",
                            item.position_seconds / 60,
                            item.position_seconds % 60
                        ));
                    }
                    group = group.child(
                        button(&title, theme, move |w| {
                            if !w.busy {
                                w.navigate(Destination::Work(work));
                                w.installment = Some(installment);
                                w.episode = episode;
                            }
                        })
                        .key(format!("{key}-{}", episode.unwrap_or(installment))),
                    );
                }
                section = section.child(group);
            }
            if !home.featured.is_empty() {
                section = section.child(label("أعمال مختارة", theme));
                for work in &home.featured {
                    section = section.child(work_link(work.id, work.title(), theme));
                }
            }
            if !home.upcoming.is_empty() {
                section = section.child(label("قريبًا", theme));
                for item in &home.upcoming {
                    let title = item.work_title_ar.as_deref().unwrap_or(&item.work_title);
                    let work_id = item.work_id;
                    section = section.child(
                        button(&format!("{title} · {}", item.title), theme, move |w| {
                            w.navigate(Destination::Work(work_id));
                        })
                        .key(format!("upcoming-{}", item.id)),
                    );
                }
            }
            if home.featured.is_empty()
                && home.upcoming.is_empty()
                && home.resume.is_empty()
                && home.recent_episodes.is_empty()
                && home.next_up.is_empty()
                && home.following_episodes.is_empty()
            {
                section = section.child(label("استعرض الفهرس لاختيار ما تودّ مشاهدته.", theme));
            }
            section.key("home-page")
        }
        Some(Page::Browse(page)) => {
            let Some(Destination::Browse(browse)) = &watch.destination else {
                return el();
            };
            let query = &browse.query;
            let mut section = surface(theme)
                .child(
                    heading(
                        if query.is_empty() {
                            "استعراض الفهرس"
                        } else {
                            "نتائج البحث"
                        },
                        theme,
                    )
                    .key(if query.is_empty() {
                        "browse-heading"
                    } else {
                        "search-results"
                    }),
                )
                .child(browse_filters(browse, theme))
                .child(label(format!("عدد الأعمال: {}", page.total), theme));
            for entry in &page.items {
                section = section.child(work_link(entry.work.id, entry.work.title(), theme));
            }
            let previous = browse.clone();
            let next = browse.clone();
            let number = page.page;
            section.key("browse-page").child(
                row()
                    .gap(8.0)
                    .children((number > 1).then(|| {
                        button("السابق", theme, move |w| {
                            w.navigate(Destination::Browse(Browse {
                                number: number.saturating_sub(1),
                                ..previous.clone()
                            }));
                        })
                    }))
                    .children(
                        (number.saturating_mul(page.page_size) < page.total).then(|| {
                            button("التالي", theme, move |w| {
                                w.navigate(Destination::Browse(Browse {
                                    number: number.saturating_add(1),
                                    ..next.clone()
                                }));
                            })
                        }),
                    ),
            )
        }
        Some(Page::Work(work, state)) => work_page(watch, work, state, theme),
        Some(Page::Account(user)) => surface(theme)
            .child(heading("الحساب", theme))
            .child(label(&user.name, theme))
            .child(label(&user.email, theme).dir(Direction::Ltr))
            .child(button("سجّل الخروج", theme, Watch::sign_out).key("sign-out"))
            .key("account-page"),
        None if watch.error.is_some() && !watch.busy => {
            button("أعد المحاولة", theme, |w| {
                if let Some(destination) = w.destination.clone() {
                    w.load(destination);
                }
            })
        }
        None => el(),
    };
    col()
        .key("viewer")
        .gap(14.0)
        .child(nav.key("viewer-nav"))
        .child(search.key("viewer-search"))
        .child(page)
}

fn browse_filters(browse: &Browse, theme: &Kit) -> El {
    let mut filters = col().key("filters").gap(6.0);
    for chunk in Shelf::ALL.chunks(3) {
        let mut line = row().gap(6.0);
        for &shelf in chunk {
            let (key, name) = match shelf {
                Shelf::All => ("all", "الكل"),
                Shelf::Favorites => ("favorites", "المفضلة"),
                Shelf::InProgress => ("in-progress", "قيد المشاهدة"),
                Shelf::Watched => ("watched", "شاهدتها"),
                Shelf::Unwatched => ("unwatched", "لم أشاهدها"),
            };
            let query = browse.query.clone();
            let press = move |w: &mut Watch| {
                w.navigate(Destination::Browse(Browse {
                    query: query.clone(),
                    shelf,
                    number: 1,
                }))
            };
            let selected = shelf == browse.shelf;
            let item = if selected {
                nahhas_ui::primary(name, theme, false, press)
            } else {
                button(name, theme, press)
            };
            line = line.child(item.key(format!("filter-{key}")).a11y_selected(selected));
        }
        filters = filters.child(line);
    }
    filters
}

fn work_link(id: Uuid, title: &str, theme: &Kit) -> El {
    button(title, theme, move |watch| {
        watch.navigate(Destination::Work(id))
    })
    .key(format!("work-{id}"))
}

fn work_page(watch: &Watch, detail: &WorkDetail, state: &ViewerState, theme: &Kit) -> El {
    let favorite = state.is_favorite;
    let work_id = state.work_id;
    let mut section = surface(theme)
        .key("work-page")
        .child(button("رجوع", theme, Watch::back).key("work-back"))
        .child(heading(detail.work.title(), theme))
        .child(
            button(
                if favorite {
                    "إزالة من المفضلة"
                } else {
                    "إضافة إلى المفضلة"
                },
                theme,
                move |w| w.change(Change::Favorite(work_id, !favorite)),
            )
            .key(if favorite { "unfavorite" } else { "favorite" }),
        )
        .children(
            detail
                .work
                .release_year
                .map(|year| label(year.to_string(), theme)),
        )
        .child(label(&detail.summary, theme));
    if !detail.installments.is_empty() {
        section = section.child(label("المواسم والإصدارات", theme));
    }
    for installment in &detail.installments {
        let id = installment.id;
        let selected = watch.installment == Some(id);
        section = section.child(
            button(&installment.title, theme, move |w| {
                w.installment = (!selected).then_some(id);
                w.episode = None;
            })
            .expanded(selected)
            .key(format!("installment-{id}")),
        );
        if selected {
            section = section.child(label(&installment.summary, theme));
            let target = Target {
                work: detail.work.id,
                installment_id: id,
                episode_id: None,
            };
            if installment.episodes.is_empty() {
                section = section.child(media(watch, target, theme));
            }
            for episode in &installment.episodes {
                let id = episode.id;
                let expanded = watch.episode == Some(id);
                section = section
                    .child(
                        button(
                            &format!("{} · {}", episode.number, episode.title),
                            theme,
                            move |w| {
                                w.episode = (!expanded).then_some(id);
                            },
                        )
                        .expanded(expanded)
                        .key(format!("episode-{id}")),
                    )
                    .children(
                        expanded.then(|| label(&episode.summary, theme).key("episode-details")),
                    )
                    .children(expanded.then(|| {
                        media(
                            watch,
                            Target {
                                episode_id: Some(id),
                                ..target
                            },
                            theme,
                        )
                    }));
            }
        }
    }
    section
}

fn error_text(error: &CheckError) -> &'static str {
    match error {
        CheckError::Address => "أدخل عنوان HTTPS للخادم. يُسمح بـ HTTP على هذا الجهاز فقط.",
        CheckError::Unavailable => "تعذّر الاتصال بالخادم.",
        CheckError::UnexpectedServer => "لم نتعرّف على خادم نحاسيو.",
        CheckError::UnsupportedApi => "إصدار واجهة الخادم غير مدعوم.",
        CheckError::Certificate => {
            "تعذّر تحميل شهادة جذر الخادم. اختر ملف PEM صالحًا مع عنوان HTTPS."
        }
        CheckError::IdentityChanged => "تغيّرت هوية الخادم. لم تُرسل بيانات الدخول.",
        CheckError::Storage => "تعذّر قراءة إعدادات الخادم أو حفظها على هذا الجهاز.",
        CheckError::Credentials => "تحقّق من البريد الإلكتروني وكلمة المرور.",
        CheckError::SessionExpired => "انتهت الجلسة. سجّل الدخول مرة أخرى.",
        CheckError::Forbidden => "هذا الحساب لا يملك صلاحية الوصول.",
        CheckError::NotFound => "العنصر المطلوب غير موجود.",
        CheckError::InvalidResponse => "أعاد الخادم بيانات غير متوافقة.",
        CheckError::Logout => "انتهت الجلسة على هذا الجهاز. تعذّر تأكيد إنهائها على الخادم.",
        CheckError::Conflict => "تغيّرت البيانات على الخادم. أعِد فتح العمل قبل المحاولة مجددًا.",
    }
}
