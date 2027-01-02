use nahhas_ui::{heading, icons, label, muted};
use rune::{
    Curve, Cx, Easing, El, Icon, ScrollSpec, SwipeEdge, TextStyle, Transition, col, el, icon, row,
    text,
};
use rune_kit::{
    ControlSize, Drawer, IconButton, IconButtonVariant, Kit,
    shell::{Page as ShellPage, PaneMotion, Sidebar, SidebarPeek, SidebarRow, SplitView},
};

use crate::{
    Watch,
    catalog::{Destination, EntityKind, EpisodeQuery, Page},
    connection::CheckError,
    family,
    settings::Confirmation,
};

const CONTENT_MAX_WIDTH: f32 = 1010.0;
const NAV_INSET: f32 = 12.0;
pub const COMPACT_BREAKPOINT: f32 = 740.0;
const COMPACT_FRAME: f32 = 5.0;
const DESKTOP_FRAME: f32 = 8.0;

static HOME_ICON: Icon = Icon {
    name: "watch-home",
    view: 24.0,
    body: r#"<path d="m3 10 9-7 9 7v9a2 2 0 0 1-2 2h-4v-6H9v6H5a2 2 0 0 1-2-2z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/>"#,
};

static PROFILE_ICON: Icon = Icon {
    name: "watch-profile",
    view: 24.0,
    body: r#"<circle cx="12" cy="8" r="3.5" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/>"#,
};

static BROWSE_ICON: Icon = Icon {
    name: "watch-browse",
    view: 24.0,
    body: r#"<circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="m15.8 8.2-2 5.6-5.6 2 2-5.6z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/>"#,
};

static CALENDAR_ICON: Icon = Icon {
    name: "watch-calendar",
    view: 24.0,
    body: r#"<rect x="3" y="5" width="18" height="16" rx="3" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M7 3v4m10-4v4M3 10h18m-13 5h2m4 0h2" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/>"#,
};

pub fn content_padding(compact: bool) -> f32 {
    if compact { 16.0 } else { 28.0 }
}

pub fn content_width(
    width: f32,
    compact: bool,
    docked: bool,
    full_bleed: bool,
    wide_catalog: bool,
) -> f32 {
    let frame = if compact {
        2.0 * COMPACT_FRAME
    } else if docked {
        DESKTOP_FRAME
    } else {
        2.0 * DESKTOP_FRAME
    };
    let width = width - frame - 2.0;
    if full_bleed {
        return width.max(1.0);
    }
    let width = (width - 2.0 * content_padding(compact)).max(1.0);
    if wide_catalog {
        width
    } else {
        width.min(CONTENT_MAX_WIDTH)
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Section {
    Home,
    Browse,
    Search,
    Viewing,
    Calendar,
    Episodes,
    Movies,
    Trailers,
    Planets,
    Studios,
    People,
    Awards,
    Downloads,
    CardLab,
    DeviceDownloads,
    ServerDownloads,
    Profile,
    Settings,
    Password,
    Admin,
    AddWork,
    ServerHealth,
    ServerJobs,
    Family,
    Restrictions,
    Devices,
    Providers,
    TorrentAddons,
}

impl Section {
    pub(super) fn display(self) -> (&'static str, &'static str, &'static Icon) {
        use icons::*;
        match self {
            Self::Home => ("home", "الرئيسية", &HOME_ICON),
            Self::Browse => ("browse", "تصفّح المكتبة", &BROWSE_ICON),
            Self::Search => ("search-nav", "البحث", &MAGNIFYING_GLASS),
            Self::Viewing => ("viewing", "متابعة المشاهدة", &OUTLINE_EYE),
            Self::Calendar => ("calendar", "التقويم", &CALENDAR_ICON),
            Self::Episodes => ("episodes", "الحلقات", &MONITOR),
            Self::Movies => ("movies", "الأفلام", &OUTLINE_VIDEO),
            Self::Trailers => ("trailers", "الشارات والإعلانات", &OUTLINE_AUDIO),
            Self::Planets => ("planets", "الكواكب", &GLOBE),
            Self::Studios => ("studios", "الاستوديوهات", &CUBE),
            Self::People => ("people", "الصنّاع", &GLASSES),
            Self::Awards => ("awards", "الجوائز", &GRADUATION_CAP),
            Self::Downloads => ("downloads", "التنزيلات", &DOWNLOAD),
            Self::CardLab => ("card-lab", "مختبر البطاقات", &FLASK),
            Self::DeviceDownloads => ("device-downloads", "تنزيلات هذا الجهاز", &ARROW_DOWN_TO_LINE),
            Self::ServerDownloads => ("server-downloads", "تنزيلات خادم المنزل", &SERVER),
            Self::Profile => ("account", "ملفي الشخصي", &PROFILE_ICON),
            Self::Settings => ("settings", "الإعدادات", &SETTINGS_GEAR),
            Self::Password => ("password", "تغيير كلمة المرور", &LOCK),
            Self::Admin => ("admin", "إدارة الفهرس", &SLIDERS),
            Self::AddWork => ("add-work", "إضافة عمل", &PLUS),
            Self::ServerHealth => ("server-health", "صحة الخادم", &STATUS),
            Self::ServerJobs => ("server-jobs", "المهام والصيانة", &TASK),
            Self::Family => ("family", "حسابات العائلة", &SHARE),
            Self::Restrictions => ("restrictions", "قيود المشاهدة", &SHIELD),
            Self::Devices => ("devices", "الأجهزة المتصلة", &OUTLINE_PAIR),
            Self::Providers => ("providers", "المزوّدون والمفاتيح", &PROVIDERS),
            Self::TorrentAddons => ("torrent-addons", "إضافات التورنت", &EXTENSIONS),
        }
    }

    pub fn admin_only(self) -> bool {
        matches!(self, Self::Admin | Self::AddWork | Self::ServerDownloads) || self.server_setting()
    }

    pub fn server_setting(self) -> bool {
        matches!(
            self,
            Self::ServerHealth
                | Self::ServerJobs
                | Self::Family
                | Self::Restrictions
                | Self::Devices
                | Self::Providers
                | Self::TorrentAddons
        )
    }

    pub(super) fn destination(self) -> Destination {
        match self {
            Self::Home => Destination::Home,
            Self::Browse => Destination::Discover,
            Self::Viewing => Destination::Viewing,
            Self::Episodes => Destination::Episodes(EpisodeQuery::default()),
            Self::Movies => Destination::Episodes(EpisodeQuery::movies()),
            Self::Calendar => Destination::Calendar(Default::default()),
            Self::CardLab => Destination::CardLab,
            Self::Planets => Destination::Planets,
            Self::Awards => Destination::Awards,
            Self::Trailers => Destination::Trailers(Default::default()),
            Self::People => Destination::Directory(EntityKind::Person, false),
            Self::Studios => Destination::Directory(EntityKind::Studio, false),
            Self::Profile => Destination::Account,
            section if section.server_setting() => Destination::Admin(section, 1),
            _ => Destination::Section(self),
        }
    }

    fn links(self) -> &'static [Self] {
        match self {
            Self::Calendar => &[Self::Episodes],
            Self::Episodes | Self::Movies => &[Self::Calendar],
            Self::Downloads => &[Self::DeviceDownloads, Self::ServerDownloads],
            Self::Admin => &[
                Self::AddWork,
                Self::ServerHealth,
                Self::ServerJobs,
                Self::Family,
                Self::Restrictions,
                Self::Devices,
                Self::Providers,
                Self::TorrentAddons,
            ],
            _ => &[],
        }
    }
}

fn section(destination: &Destination) -> Option<Section> {
    match destination {
        Destination::Discover => Some(Section::Browse),
        Destination::Member(_) | Destination::Activity(..) => Some(Section::Profile),
        Destination::Section(section) | Destination::Admin(section, _) => Some(*section),
        Destination::Home => Some(Section::Home),
        Destination::Viewing => Some(Section::Viewing),
        Destination::Episodes(query) => Some(if query.is_movies() {
            Section::Movies
        } else {
            Section::Episodes
        }),
        Destination::Calendar(_) => Some(Section::Calendar),
        Destination::CardLab => Some(Section::CardLab),
        Destination::Planets => Some(Section::Planets),
        Destination::Awards => Some(Section::Awards),
        Destination::Trailers(_) => Some(Section::Trailers),
        Destination::Directory(EntityKind::Person, _) => Some(Section::People),
        Destination::Directory(EntityKind::Studio, _) => Some(Section::Studios),
        Destination::Browse(browse)
            if matches!(browse.preset, crate::catalog::BrowsePreset::Planet(_)) =>
        {
            Some(Section::Planets)
        }
        Destination::Browse(_) => Some(Section::Browse),
        Destination::Search(_) => Some(Section::Search),
        Destination::Account => Some(Section::Profile),
        Destination::Work(_) => None,
    }
}

fn is_admin(watch: &Watch) -> bool {
    watch
        .session
        .as_ref()
        .is_some_and(|session| session.user.is_admin)
}

pub fn brand(theme: &Kit) -> El {
    row()
        .gap(8.0)
        .center_y()
        .child(
            icon(&icons::WORKSPACE, 22.0)
                .color(theme.c.bg_accent)
                .a11y_hidden(),
        )
        .child(
            text("نحّاس")
                .font(TextStyle::new(20.0, 600.0).lh(27.0))
                .color(theme.c.text_strong),
        )
}

pub fn appearance(watch: &Watch, dark: bool, theme: &Kit) -> El {
    let title = if dark {
        "المظهر الفاتح"
    } else {
        "المظهر الداكن"
    };
    toolbar_icon(&icons::APPEARANCE, title)
        .disabled(watch.appearance_pending)
        .on_press(move |watch: &mut Watch| watch.set_appearance(Some(!dark)))
        .build(theme)
        .key("appearance")
}

pub(super) fn toolbar_icon(glyph: &'static Icon, title: &'static str) -> IconButton {
    IconButton::new(glyph)
        .variant(IconButtonVariant::GhostMuted)
        .control_size(ControlSize::Large)
        .label(title)
        .help(title)
}

fn navigation_toggle(open: bool, compact: bool, theme: &Kit) -> El {
    let (glyph, title) = if open {
        (&icons::LAYOUT_RIGHT_FULL, "طيّ القائمة")
    } else {
        (&icons::LAYOUT_RIGHT, "إظهار القائمة")
    };
    toolbar_icon(glyph, title)
        .shortcut("Ctrl+B")
        .expanded(open)
        .on_press(move |watch: &mut Watch| toggle_navigation(watch, compact))
        .build(theme)
        .key(if compact && open {
            "navigation-close"
        } else {
            "navigation-toggle"
        })
}

pub fn toggle_navigation(watch: &mut Watch, compact: bool) {
    if compact {
        if watch.navigation_drawer.is_open() {
            drop(watch.navigation_drawer.close());
        } else {
            drop(watch.navigation_drawer.open());
        }
    } else {
        watch.sidebar_peeking = false;
        watch.sidebar.toggle();
    }
}

const PRIMARY: &[Section] = &[
    Section::Home,
    Section::Episodes,
    Section::Movies,
    Section::Browse,
    Section::Profile,
];

fn active_section(watch: &Watch) -> Option<Section> {
    watch.destination.as_ref().and_then(section).or_else(|| {
        watch
            .history
            .iter()
            .rev()
            .find_map(|visit| section(&visit.destination))
    })
}

fn nav_group(title: &'static str, pages: &[Section], active: Option<Section>, theme: &Kit) -> El {
    col()
        .role("group")
        .label(title)
        .gap(4.0)
        .children(pages.iter().map(|&page| route_row(page, active, theme)))
}

fn nav_sections(active: Option<Section>, theme: &Kit) -> El {
    col()
        .key("sidebar-sections")
        .gap(12.0)
        .child(nav_group("التنقل الرئيسي", PRIMARY, active, theme).key("primary-navigation"))
        .child(el().h(1.0).mx(10.0).fill(theme.c.border_muted))
        .child(
            nav_group(
                "أدوات المكتبة",
                &[Section::Calendar, Section::Downloads],
                active,
                theme,
            )
            .key("library-navigation"),
        )
}

fn nav_header(active: Option<Section>, toggle: El, theme: &Kit) -> El {
    col()
        .gap(8.0)
        .child(
            row()
                .h(36.0)
                .center_y()
                .justify_between()
                .pl(10.0)
                .child(brand(theme).key("sidebar-brand"))
                .child(toggle),
        )
        .child(crate::search::trigger(
            theme,
            active == Some(Section::Search),
        ))
}

fn nav_footer(watch: &Watch, active: Option<Section>, theme: &Kit) -> El {
    col()
        .key("sidebar-account-section")
        .w_full()
        .gap(4.0)
        .children(is_admin(watch).then(|| route_row(Section::Admin, active, theme).h(34.0)))
        .child(route_row(Section::Settings, active, theme).h(34.0))
        .children(watch.session.as_ref().map(|session| {
            let user = &session.user;
            let (status, color) = match watch.error {
                Some(CheckError::Unavailable) => ("الاتصال غير متاح", theme.c.warning.icon),
                _ => ("متصل بالمكتبة", theme.c.success.icon),
            };
            theme.interactive(
                row()
                    .key("sidebar-switch-account")
                    .w_full()
                    .h(54.0)
                    .center_y()
                    .gap(9.0)
                    .px(10.0)
                    .radius(theme.radius.lg)
                    .fill(theme.c.surface_raised)
                    .border(1.0, theme.c.border_weak)
                    .label(format!("تبديل الحساب: {}، {status}", user.name))
                    .child(
                        family::avatar_for(watch, &user.name, Some(&user.avatar_key), 32.0, theme)
                            .a11y_hidden(),
                    )
                    .child(
                        col()
                            .w(0.0)
                            .grow(1.0)
                            .child(
                                label(&user.name, theme)
                                    .font(theme.ty.body_medium)
                                    .truncate(),
                            )
                            .child(
                                row()
                                    .key("sidebar-connection")
                                    .gap(5.0)
                                    .center_y()
                                    .child(el().size(6.0, 6.0).radius(3.0).fill(color))
                                    .child(muted(status, theme).font(theme.caption()).truncate()),
                            )
                            .a11y_hidden(),
                    )
                    .child(
                        icon(&icons::CHEVRON_GRABBER_VERTICAL, 16.0)
                            .color(theme.c.icon_muted)
                            .a11y_hidden(),
                    )
                    .disabled(watch.busy)
                    .on_press(|watch: &mut Watch| {
                        watch.settings_confirmation = Some(Confirmation::SwitchAccount);
                    }),
            )
        }))
}

fn sidebar(watch: &Watch, theme: &Kit) -> El {
    let active = active_section(watch);
    Sidebar::new()
        .label("أقسام نحّاس")
        .inset(NAV_INSET)
        .header_padding(12.0, 16.0)
        .header(nav_header(
            active,
            navigation_toggle(watch.sidebar.is_open(), false, theme),
            theme,
        ))
        .child(nav_sections(active, theme))
        .footer(nav_footer(watch, active, theme))
        .build(theme)
        .key("viewer-nav")
}

fn sidebar_peek(watch: &Watch, theme: &Kit) -> El {
    let width = watch.sidebar.width();
    let shown = watch.sidebar_peeking;
    col()
        .key("watch-sidebar-hover-edge")
        .pin(Some(0.0), Some(0.0), None, Some(0.0))
        .w(if shown { width } else { 10.0 })
        .paint_order(1)
        .transition(Transition::none())
        .on_hover_change(|watch: &mut Watch, hovered, tx| {
            if watch.sidebar_peeking == hovered {
                tx.live_only();
            } else {
                watch.sidebar_peeking = hovered;
                tx.instant();
            }
        })
        .on_window_focus(|watch: &mut Watch, focused, tx| {
            if !focused && watch.sidebar_peeking {
                watch.sidebar_peeking = false;
            } else {
                tx.live_only();
            }
        })
        .children(shown.then(|| {
            theme.elevate(
                col()
                    .key("sidebar-peek-panel")
                    .w(width)
                    .h_full()
                    .hit()
                    .fill(theme.c.bg_deep)
                    .border_sides([0.0, 0.0, 0.0, 1.0], theme.c.border_muted)
                    .transition(Transition::none())
                    .child(sidebar(watch, theme)),
                &theme.elevation.floating,
            )
        }))
}

pub fn compact_menu(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    let active = active_section(watch);
    Drawer::new("compact-navigation", &watch.navigation_drawer)
        .edge(SwipeEdge::Right)
        .width(288.0)
        .padding(NAV_INSET)
        .bind(|watch: &mut Watch| &mut watch.navigation_drawer)
        .label("أقسام نحّاس")
        .focus_return("navigation-toggle")
        .child(
            col()
                .key("viewer-nav")
                .role("navigation")
                .label("أقسام نحّاس")
                .gap(16.0)
                .child(nav_header(
                    active,
                    navigation_toggle(true, true, theme),
                    theme,
                ))
                .child(nav_sections(active, theme)),
        )
        .footer(nav_footer(watch, active, theme))
        .build(theme, cx, overlays);
}

fn back_button(theme: &Kit) -> El {
    nahhas_ui::quiet("رجوع")
        .icon(&icons::ARROW_RIGHT)
        .help("رجوع · Esc")
        .on_press(Watch::back)
        .build(theme)
        .key("page-back")
}

fn compact_controls(watch: &Watch, theme: &Kit) -> El {
    row()
        .w_full()
        .px(content_padding(true))
        .center_y()
        .child(navigation_toggle(false, true, theme).expanded(watch.navigation_drawer.is_open()))
}

fn route_row(page: Section, active: Option<Section>, theme: &Kit) -> El {
    let (key, title, glyph) = page.display();
    let selected = active.is_some_and(|active| {
        active == page
            || matches!(
                (page, active),
                (Section::Home, Section::Viewing)
                    | (
                        Section::Browse,
                        Section::People
                            | Section::Studios
                            | Section::Awards
                            | Section::Trailers
                            | Section::Planets
                    )
                    | (
                        Section::Downloads,
                        Section::DeviceDownloads | Section::ServerDownloads
                    )
                    | (
                        Section::Settings,
                        Section::Password
                            | Section::CardLab
                            | Section::ServerHealth
                            | Section::ServerJobs
                            | Section::Family
                            | Section::Restrictions
                            | Section::Devices
                            | Section::Providers
                            | Section::TorrentAddons
                    )
                    | (Section::Admin, Section::AddWork)
            )
            || (page == Section::Admin && active.server_setting())
    });
    SidebarRow::new(title)
        .avatar(
            icon(glyph, 20.0)
                .color(if selected {
                    theme.c.icon_base
                } else {
                    theme.c.icon_muted
                })
                .a11y_hidden(),
        )
        .height(42.0)
        .title_style(if selected {
            theme.ty.body_medium
        } else {
            theme.ty.body
        })
        .selected(selected)
        .on_select(move |watch: &mut Watch, _| watch.navigate(page.destination()))
        .build(theme)
        .key(key)
        .fill(if selected {
            theme.c.layer_02
        } else {
            rune::Color::TRANSPARENT
        })
        .radius(12.0)
        .px(12.0)
        .gap(12.0)
}

pub fn shell(watch: &Watch, theme: &Kit, compact: bool, cx: &Cx<Watch>, page: El) -> El {
    let home = matches!(watch.page, Some(Page::Home(_)))
        && matches!(watch.destination, Some(Destination::Home));
    let work = matches!(watch.destination, Some(Destination::Work(_)))
        && matches!(watch.page, Some(Page::Work(..)))
        && watch.episode.is_none();
    let full_bleed = home || work;
    let wide_catalog = watch
        .destination
        .as_ref()
        .is_some_and(Destination::wide_catalog);
    let viewport_key = match &watch.destination {
        Some(Destination::Work(id)) if watch.episode.is_some() => {
            format!("page-viewport-episode-{id}")
        }
        Some(Destination::Work(id)) => format!("page-viewport-work-{id}"),
        Some(Destination::Discover) => "page-viewport-discover".into(),
        Some(Destination::Browse(browse))
            if let crate::catalog::BrowsePreset::Planet(planet) = &browse.preset =>
        {
            format!("page-viewport-planet-{}", planet.slug)
        }
        Some(destination) => {
            let key = section(destination).map_or("none", |section| section.display().0);
            format!("page-viewport-{key}")
        }
        None => "page-viewport".into(),
    };
    let mut page = col().key("page-content").w_full().child(page);
    if !full_bleed && !wide_catalog {
        page = page.max_w(CONTENT_MAX_WIDTH);
    }
    let mut content = col()
        .key(&viewport_key)
        .grow(1.0)
        .min_h(0.0)
        .w_full()
        .scroll(ScrollSpec::default())
        .transition_motion(
            Curve::Tween {
                duration: 0.18,
                easing: Easing::EASE_OUT,
            },
            rune::Anim::INSTANT,
        )
        .child(
            col()
                .w_full()
                .items_center()
                .px(if full_bleed {
                    0.0
                } else {
                    content_padding(compact)
                })
                .py(if full_bleed { 0.0 } else { 20.0 })
                .children((!work && watch.can_go_back()).then(|| {
                    let back = row()
                        .key("back-action")
                        .w_full()
                        .pb(8.0)
                        .child(back_button(theme));
                    if wide_catalog {
                        back
                    } else {
                        back.max_w(CONTENT_MAX_WIDTH)
                    }
                }))
                .child(page),
        );
    if let Some(Destination::Work(id)) = watch.destination
        && watch.episode.is_none()
    {
        let key = format!("page-viewport-work-{id}");
        content = content
            .on_mount(move |watch: &mut Watch, tx| {
                tx.scroll_to_y(&key, watch.work_ui.scroll_y);
                if let Some(episode) = watch.work_ui.return_episode.take() {
                    tx.focus(format!("episode-{episode}"), false);
                }
            })
            .on_scroll_offset_state(|watch: &mut Watch, pos, tx| {
                watch.work_ui.scroll_y = pos.offset[1];
                tx.live_only();
            });
    }
    if !matches!(
        watch.destination,
        Some(Destination::Home | Destination::Episodes(_))
    ) {
        content = content.transition(Transition::asymmetric(
            Transition::opacity(),
            Transition::none(),
        ));
    }
    if matches!(
        watch.page,
        Some(
            crate::catalog::Page::Discover(_)
                | crate::catalog::Page::Episodes(_)
                | crate::catalog::Page::Browse(_)
                | crate::catalog::Page::Directory(..)
                | crate::catalog::Page::Search(_)
                | crate::catalog::Page::Trailers(_)
        )
    ) {
        content = content
            .on_mount(move |w: &mut Watch, tx| {
                let (offset, focus) = w.return_position.take().unwrap_or_default();
                w.catalog_position = offset;
                tx.scroll_to_y(&viewport_key, offset);
                if let Some(key) = focus {
                    tx.focus(key, false);
                }
            })
            .on_scroll_offset_state(|w: &mut Watch, pos, tx| {
                w.catalog_position = pos.offset[1];
                tx.live_only();
            });
    }
    if home {
        content = content
            .on_mount(|watch: &mut Watch, tx| {
                tx.scroll_to_y("page-viewport-home", watch.home_scroll_y);
                if let Some((_, Some(key))) = watch.return_position.take() {
                    tx.focus(key, false);
                }
            })
            .on_scroll_offset_state(|watch: &mut Watch, pos, tx| {
                watch.home_scroll_y = pos.offset[1];
                tx.live_only();
            });
    }
    if compact {
        let page = col()
            .w_full()
            .h_full()
            .child(compact_controls(watch, theme))
            .child(content);
        ShellPage::new(page)
            .key("viewer")
            .titlebar(false)
            .frame_inset(COMPACT_FRAME)
            .window_drag(false)
            .build(theme)
            .pt(COMPACT_FRAME)
    } else {
        let docked = watch.sidebar.is_open();
        let nav = if docked || !watch.sidebar_peeking {
            let nav = sidebar(watch, theme);
            if docked { nav } else { nav.a11y_hidden() }
        } else {
            el()
        };
        let split = SplitView::new(content)
            .key("viewer")
            .sidebar(&watch.sidebar, |watch: &mut Watch| &mut watch.sidebar, nav)
            // Enable Rune's docked slide; the RTL edge above owns the instant hover reveal.
            .sidebar_peek(
                SidebarPeek::new()
                    .below(cx.window_size().1)
                    .reduced_motion_fade(0.0),
            )
            // Rune slides the pane at full opacity until the last sub-pixel of its travel.
            .pane_motion(PaneMotion::new().fade_tail(0.001))
            .sidebar_padding(0.0, 0.0)
            .region_labels("أقسام نحّاس", "")
            .grip_labels("عرض القائمة", "")
            .pane_keys("sidebar", "main-pane", "inspector-pane")
            .sidebar_toggle_key("navigation-toggle")
            .hide_sidebar_toggle()
            .frame_inset(DESKTOP_FRAME)
            .titlebar(false)
            .toolbar_in_panel()
            .window_drag(false)
            .reduced_motion(cx.is_reduced_motion())
            .build(theme)
            .pt(DESKTOP_FRAME);
        el().w_full()
            .h_full()
            .child(split)
            .children((!docked).then(|| sidebar_peek(watch, theme)))
    }
}

pub fn placeholder(section: Section, watch: &Watch, theme: &Kit) -> El {
    let (key, title, glyph) = section.display();
    let key = if section == Section::Search {
        "search-page".into()
    } else {
        format!("{key}-page")
    };
    let mut page = col()
        .key(key)
        .w_full()
        .gap(16.0)
        .child(heading(title, theme));
    let links = section
        .links()
        .iter()
        .copied()
        .filter(|section| !section.admin_only() || is_admin(watch));
    let mut panel = col()
        .gap(3.0)
        .w_full()
        .max_w(380.0)
        .px(6.0)
        .py(6.0)
        .fill(theme.c.surface_raised)
        .radius(10.0)
        .border(1.0, theme.c.border_weak);
    let mut has_links = false;
    for link in links {
        let (key, title, icon) = link.display();
        has_links = true;
        panel = panel.child(
            SidebarRow::new(title)
                .icon(icon)
                .height(34.0)
                .on_select(move |watch: &mut Watch, _| watch.follow(link.destination()))
                .build(theme)
                .key(format!("open-{key}")),
        );
    }
    if has_links {
        page = page.child(panel);
    } else if section != Section::Search {
        page = page.child(
            col()
                .w_full()
                .items_center()
                .py(48.0)
                .gap(12.0)
                .child(icon(glyph, 27.0).color(theme.c.icon_muted).a11y_hidden())
                .child(muted("سيظهر محتوى هذه الصفحة في تحديث لاحق.", theme)),
        );
    }
    page
}
