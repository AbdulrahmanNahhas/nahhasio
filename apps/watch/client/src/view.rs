use nahhas_ui::{Language, heading, kit, label, surface};
use rune::{Cx, Direction, El, col, el, row};
use rune_kit::Kit;

use crate::{
    Watch,
    cards::{self, Card, Kind},
    catalog::{Browse, BrowsePreset, Change, Destination, Page, Shelf, Unit},
    catalog_view,
    connection::CheckError,
    entry, navigation,
    navigation::Section,
    playback::{Phase, Playback},
    settings,
    sources::{PlaybackFailure, Target},
};
use watch_mpv::Command;

pub fn render(watch: &Watch, cx: &mut Cx<Watch>) -> El {
    cx.press_on_return();
    cx.press_cursor(rune::Cursor::Pointer);
    let dark = watch.dark.unwrap_or_else(|| cx.system_dark());
    let theme = kit(dark);
    if let Some(player) = &watch.player {
        let unit = match (&watch.page, player.target) {
            (Some(Page::Work(_, state)), Some(target)) => state.unit(target),
            _ => None,
        };
        return player_view(player, cx.is_full_screen(), unit);
    }
    cx.zoom(watch.zoom_factor());
    let (width, height) = cx.window_size();
    let compact = width < navigation::COMPACT_BREAKPOINT;
    let mut overlays = Vec::new();
    let page = if watch.session.is_some() {
        let pane_width = if compact {
            0.0
        } else {
            watch.sidebar.shown_width()
        };
        if compact {
            navigation::compact_menu(watch, theme, cx, &mut overlays);
        }
        navigation::shell(
            watch,
            theme,
            compact,
            cx.is_reduced_motion(),
            viewer(
                watch,
                theme,
                width - pane_width,
                compact,
                pane_width > 0.0,
                &mut overlays,
            ),
        )
    } else {
        entry::render(watch, theme, dark, width, height)
    };
    cards::preview(watch, theme, cx, &mut overlays);
    settings::confirmation(watch, theme, &mut overlays);
    Language::Arabic.apply(rune_kit::root(
        col()
            .key("watch")
            .w_full()
            .h_full()
            .fill(theme.c.page)
            .child(page)
            .on_magnify(|watch: &mut Watch, event, _| {
                if !event.cancelled && event.delta != 0.0 {
                    watch.set_zoom(watch.zoom_factor() * (1.0 + event.delta));
                }
                true
            })
            .on_layout_tx(move |watch: &mut Watch, rect, tx| {
                watch.compact_layout = rect[2] < navigation::COMPACT_BREAKPOINT;
                if watch.compact_layout {
                    watch.sidebar_peeking = false;
                }
                tx.live_only();
            }),
        overlays,
    ))
}

fn player_view(player: &Playback, full: bool, unit: Option<&Unit>) -> El {
    let theme = kit(true);
    let close = |title| {
        nahhas_ui::quiet(title)
            .on_press(move |watch: &mut Watch, tx: &mut rune::Tx| {
                watch.close_player();
                if full {
                    tx.set_full_screen(false);
                }
            })
            .build(theme)
            .key("close-player")
    };
    if let Phase::Failed(failure) = player.phase {
        let message = match failure {
            PlaybackFailure::LocalFile => "تعذّرت قراءة ملف الفيديو من الجهاز.",
            PlaybackFailure::Server => "تعذّر فتح المصدر على الخادم. يمكنك العودة لاختيار مصدر آخر.",
            PlaybackFailure::PeersUnavailable => {
                "لم يجد الخادم أقرانًا يوفّرون هذا التورنت. جرّب مصدرًا آخر."
            }
            PlaybackFailure::TorrentFile => "لم يجد الخادم ملف فيديو صالحًا في هذا المصدر.",
            PlaybackFailure::TorrentStorage => "تعذّر تخصيص مساحة مؤقتة لهذا التورنت على الخادم.",
            PlaybackFailure::PreparationTimedOut => {
                "استغرق تجهيز التورنت وقتًا أطول من المتوقع. جرّب مصدرًا آخر."
            }
            PlaybackFailure::LeaseExpired => "انتهى اتصال المشغّل بالمصدر على الخادم.",
            PlaybackFailure::Video => "تعذّر عرض الفيديو من هذا المصدر.",
        };
        return Language::Arabic.apply(
            col()
                .key("player")
                .w_full()
                .h_full()
                .center()
                .padding(20.0)
                .fill(theme.c.page)
                .child(
                    surface(theme)
                        .max_w(420.0)
                        .child(heading("تعذّر تشغيل الفيديو", theme))
                        .child(
                            nahhas_ui::muted(message, theme)
                                .role("alert")
                                .key("player-error"),
                        )
                        .child(
                            row()
                                .justify_start()
                                .child(close(if player.target.is_some() {
                                    "العودة إلى المصادر"
                                } else {
                                    "إغلاق المشغّل"
                                })),
                        ),
                ),
        );
    }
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
        Phase::Failed(_) => unreachable!(),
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
                                    nahhas_ui::quiet("حفظ التقدّم والخروج")
                                        .on_press(move |w: &mut Watch, tx: &mut rune::Tx| {
                                            w.save_position();
                                            if full {
                                                tx.set_full_screen(false);
                                            }
                                        })
                                        .build(theme)
                                        .key("save-progress"),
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
                    nahhas_ui::quiet(if full {
                        "تصغير"
                    } else {
                        "ملء الشاشة"
                    })
                    .on_press(move |_: &mut Watch, tx: &mut rune::Tx| tx.set_full_screen(!full))
                    .build(theme)
                    .key("fullscreen"),
                )
                .child(close("إغلاق المشغّل")),
        ),
    )
}

pub(super) fn media(watch: &Watch, target: Target, theme: &Kit) -> El {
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

fn viewer(
    watch: &Watch,
    theme: &Kit,
    width: f32,
    compact: bool,
    docked: bool,
    overlays: &mut Vec<El>,
) -> El {
    let card_width = navigation::content_width(
        width,
        compact,
        docked,
        matches!(watch.destination, Some(Destination::Home)),
        watch
            .destination
            .as_ref()
            .is_some_and(Destination::wide_catalog),
    );
    let page = match &watch.page {
        Some(Page::Section(Section::Settings)) => settings::render(watch, theme, width),
        Some(Page::Section(Section::Password)) => settings::password(watch, theme),
        Some(Page::Admin(section, data)) => {
            settings::admin::render(*section, data, watch.busy, theme)
        }
        Some(Page::Section(section)) => {
            let page = navigation::placeholder(*section, watch, theme);
            match section {
                Section::Search => page
                    .child(search_form(watch, theme))
                    .child(nahhas_ui::muted("ابحث بالعنوان العربي أو الأصلي.", theme)),
                Section::DeviceDownloads => page.child(
                    col()
                        .items_start()
                        .gap(12.0)
                        .child(entry::local_video(watch, theme))
                        .child(
                            row()
                                .w_full()
                                .gap(8.0)
                                .center_y()
                                .child(
                                    nahhas_ui::field(
                                        &watch.local_path,
                                        "مسار الفيديو",
                                        "/path/to/video.mp4",
                                        Direction::Ltr,
                                        watch.busy,
                                        |w: &mut Watch| &mut w.local_path,
                                    )
                                    .build(theme)
                                    .key("local-path")
                                    .grow(1.0)
                                    .shrink(),
                                )
                                .child(button("تشغيل", theme, Watch::play_local).key("play-local")),
                        ),
                ),
                _ => page,
            }
        }
        Some(Page::Home(home)) => catalog_view::home(watch, home, card_width, theme),
        Some(Page::Calendar(releases)) => {
            crate::calendar::view(watch, releases, card_width, theme, overlays)
        }
        Some(Page::Episodes(episodes)) => {
            crate::discovery::episodes(watch, episodes, card_width, theme, overlays)
        }
        Some(Page::Directory(kind, entries)) => {
            crate::discovery::directory(watch, *kind, entries, card_width, theme, overlays)
        }
        Some(Page::Planets(entries)) => {
            crate::discovery::planets(watch, entries, card_width, theme)
        }
        Some(Page::Awards(entries)) => catalog_view::winners(watch, entries, card_width, theme),
        Some(Page::Browse(page)) => {
            let Some(browse) = watch.destination.as_ref().and_then(Destination::results) else {
                return el();
            };
            let searching = matches!(&watch.destination, Some(Destination::Search(_)));
            let title = if searching {
                "نتائج البحث"
            } else if let Some(entity) = &browse.entity {
                &entity.name
            } else {
                match &browse.preset {
                    BrowsePreset::RecentReleases => "صدر حديثًا",
                    BrowsePreset::Picks => "مختارات المكتبة",
                    BrowsePreset::Planet(planet) => &planet.name_ar,
                    BrowsePreset::Works => Section::Browse.title(),
                }
            };
            let planet = match &browse.preset {
                BrowsePreset::Planet(planet) if !searching => Some(planet),
                _ => None,
            };
            let header = if let Some(planet) = planet {
                crate::discovery::planet_header(
                    watch, planet, browse, page.total, card_width, theme, overlays,
                )
            } else {
                col()
                    .gap(12.0)
                    .child(heading(title, theme).key(if searching {
                        "search-results"
                    } else {
                        "browse-heading"
                    }))
                    .child(search_form(watch, theme))
                    .child(browse_filters(browse, theme))
                    .child(label(format!("عدد الأعمال: {}", page.total), theme))
            };
            let grid = if planet.is_some() {
                cards::grid_with(
                    page.items.iter().map(Card::release),
                    (((card_width + 12.0) / 206.0) as usize)
                        .clamp(if card_width < 280.0 { 1 } else { 2 }, 5),
                    card_width,
                    cards::Display::default(),
                    watch,
                    theme,
                )
            } else {
                cards::grid(
                    page.items.iter().map(Card::release),
                    Kind::Work,
                    watch,
                    card_width,
                    theme,
                )
            };
            let section = col()
                .w_full()
                .gap(18.0)
                .child(header)
                .children(
                    page.items
                        .is_empty()
                        .then(|| nahhas_ui::muted("لا توجد أعمال مطابقة.", theme)),
                )
                .child(grid.key(format!("catalog-results-{}", browse.shelf.key())));
            let previous = browse.clone();
            let next = browse.clone();
            let number = page.page;
            section
                .key(if searching {
                    "search-page"
                } else if planet.is_some() {
                    "planet-page"
                } else {
                    "browse-page"
                })
                .child(
                    row()
                        .gap(8.0)
                        .children((number > 1).then(|| {
                            button("السابق", theme, move |w| {
                                w.show_results(Browse {
                                    number: number.saturating_sub(1),
                                    ..previous.clone()
                                });
                            })
                        }))
                        .children((number.saturating_mul(page.page_size) < page.total).then(
                            || {
                                button("التالي", theme, move |w| {
                                    w.show_results(Browse {
                                        number: number.saturating_add(1),
                                        ..next.clone()
                                    });
                                })
                            },
                        )),
                )
        }
        Some(Page::Work(work, state)) => catalog_view::work(watch, work, state, card_width, theme),
        Some(Page::Account(user)) => surface(theme)
            .child(heading("الحساب", theme))
            .child(label(&user.name, theme))
            .child(label(&user.email, theme).dir(Direction::Ltr))
            .child(settings::sign_out_button(watch, theme))
            .key("account-page"),
        None if !watch.busy
            && matches!(
                watch.destination,
                Some(
                    Destination::Home
                        | Destination::Viewing
                        | Destination::Episodes(_)
                        | Destination::Calendar(_)
                        | Destination::Planets
                        | Destination::Awards
                )
            ) =>
        {
            let (key, title) = match watch.destination {
                Some(Destination::Home) => ("home-page", "الرئيسية"),
                Some(Destination::Episodes(_)) => ("episodes-error", "الحلقات"),
                Some(Destination::Calendar(_)) => ("calendar-page", "تقويم المكتبة"),
                Some(Destination::Planets) => ("planets-page", "الكواكب"),
                Some(Destination::Awards) => ("awards-page", "الجوائز"),
                _ => ("viewing-page", "متابعة المشاهدة"),
            };
            col()
                .key(key)
                .gap(12.0)
                .child(heading(title, theme))
                .child(retry_page(theme))
        }
        None if watch.error.is_some() && !watch.busy => retry_page(theme),
        None => el(),
    };
    let retaining_catalog = watch.pending_destination.is_some()
        && matches!(
            watch.destination,
            Some(Destination::Home | Destination::Episodes(_) | Destination::Calendar(_))
        )
        && watch.page.is_some();
    col()
        .w_full()
        .gap(14.0)
        .children(
            (!retaining_catalog)
                .then(|| entry::feedback(watch, theme))
                .flatten(),
        )
        .child(page)
}

fn retry_page(theme: &Kit) -> El {
    button("أعد المحاولة", theme, |w| {
        if let Some(destination) = w.destination.clone() {
            w.load(destination);
        }
    })
}

fn search_form(watch: &Watch, theme: &Kit) -> El {
    row()
        .key("viewer-search")
        .w_full()
        .gap(8.0)
        .center_y()
        .child(
            nahhas_ui::field(
                &watch.search,
                "عبارة البحث",
                "ابحث في الفهرس",
                Direction::Auto,
                watch.busy,
                |w: &mut Watch| &mut w.search,
            )
            .build(theme)
            .key("catalog-search")
            .grow(1.0)
            .shrink(),
        )
        .child(submit("ابحث", theme, watch, Watch::search).key("search"))
}

fn browse_filters(browse: &Browse, theme: &Kit) -> El {
    let mut filters = col().key("filters").gap(6.0);
    for chunk in Shelf::ALL.chunks(3) {
        let mut line = row().gap(6.0);
        for &shelf in chunk {
            let name = shelf.label();
            let selected = shelf == browse.shelf;
            let browse = browse.clone();
            let press = move |w: &mut Watch| {
                w.show_results(Browse {
                    shelf,
                    number: 1,
                    ..browse.clone()
                })
            };
            let item = if selected {
                nahhas_ui::primary(name, theme, false, press)
            } else {
                button(name, theme, press)
            };
            line = line.child(
                item.key(format!("filter-{}", shelf.key()))
                    .a11y_selected(selected),
            );
        }
        filters = filters.child(line);
    }
    filters
}

pub fn error_text(error: &CheckError) -> &'static str {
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
        CheckError::CurrentPassword => "كلمة المرور الحالية غير صحيحة.",
        CheckError::AppearanceStorage => "تعذّر حفظ المظهر لهذا الجهاز.",
        CheckError::SessionExpired => "انتهت الجلسة. سجّل الدخول مرة أخرى.",
        CheckError::Forbidden => "هذا الحساب لا يملك صلاحية الوصول.",
        CheckError::NotFound => "العنصر المطلوب غير موجود.",
        CheckError::InvalidResponse => "أعاد الخادم بيانات غير متوافقة.",
        CheckError::Logout => "انتهت الجلسة على هذا الجهاز. تعذّر تأكيد إنهائها على الخادم.",
        CheckError::Conflict => "تغيّرت البيانات على الخادم. حدّث الصفحة قبل المحاولة مجددًا.",
        CheckError::LocalFile => {
            "تعذّر فتح منتقي الملفات. استخدم مسار الفيديو في صفحة تنزيلات هذا الجهاز."
        }
    }
}
