use nahhas_ui::{heading, icons, muted};
use rune::{
    Curve, Cx, Easing, El, Icon, ScrollSpec, TextStyle, Transition, col, el, icon, row, text,
};
use rune_kit::{
    ControlSize, IconButton, IconButtonVariant, Kit, Sheet, SheetDesktopPresentation, SheetDetent,
    shell::{Page as ShellPage, Sidebar, SidebarRow, SidebarToggle, SplitView, Toolbar},
};

use crate::{
    Watch,
    catalog::{Browse, Destination, EntityKind},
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

pub fn content_padding(compact: bool) -> f32 {
    if compact { 16.0 } else { 28.0 }
}

pub fn content_width(
    width: f32,
    compact: bool,
    docked: bool,
    home: bool,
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
    if home {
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
    Watch,
    Viewing,
    Calendar,
    Episodes,
    Trailers,
    Planets,
    Studios,
    People,
    Awards,
    Library,
    Saved,
    History,
    Collections,
    Downloads,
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
            Self::Browse => ("browse", "تصفّح المكتبة", &PHOTO),
            Self::Search => ("search-nav", "البحث", &MAGNIFYING_GLASS),
            Self::Watch => ("watch-nav", "المشاهدة", &OUTLINE_VIDEO),
            Self::Viewing => ("viewing", "متابعة المشاهدة", &OUTLINE_EYE),
            Self::Calendar => ("calendar", "تقويم المكتبة", &GRID_PLUS),
            Self::Episodes => ("episodes", "الحلقات", &OUTLINE_LIST_CHANGELOG),
            Self::Trailers => ("trailers", "الشارات والإعلانات", &OUTLINE_AUDIO),
            Self::Planets => ("planets", "الكواكب", &GLOBE),
            Self::Studios => ("studios", "الاستوديوهات", &CUBE),
            Self::People => ("people", "الصنّاع", &GLASSES),
            Self::Awards => ("awards", "الجوائز", &GRADUATION_CAP),
            Self::Library => ("library", "مكتبتي", &FOLDER),
            Self::Saved => ("saved", "الأعمال المحفوظة", &ARCHIVE),
            Self::History => ("history", "نشاط المشاهدة", &OUTLINE_ROTATE_CLOCKWISE),
            Self::Collections => ("collections", "المفضلة والمجموعات", &FILE_TREE),
            Self::Downloads => ("downloads", "التنزيلات", &DOWNLOAD),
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

    pub fn title(self) -> &'static str {
        self.display().1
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
            Self::Browse => Destination::Browse(Browse {
                number: 1,
                ..Default::default()
            }),
            Self::Viewing => Destination::Viewing,
            Self::Episodes => Destination::Episodes(Default::default()),
            Self::Calendar => Destination::Calendar(Default::default()),
            Self::Planets => Destination::Planets,
            Self::Awards => Destination::Awards,
            Self::People => Destination::Directory(EntityKind::Person, false),
            Self::Studios => Destination::Directory(EntityKind::Studio, false),
            Self::Profile => Destination::Account,
            section if section.server_setting() => Destination::Admin(section, 1),
            _ => Destination::Section(self),
        }
    }

    fn links(self) -> &'static [Self] {
        match self {
            Self::Watch => &[
                Self::Viewing,
                Self::Episodes,
                Self::Calendar,
                Self::Trailers,
            ],
            Self::Calendar => &[Self::Episodes],
            Self::Episodes => &[Self::Calendar],
            Self::Library => &[Self::Saved, Self::History, Self::Collections],
            Self::Downloads => &[Self::DeviceDownloads, Self::ServerDownloads],
            Self::Admin => &[Self::AddWork],
            _ => &[],
        }
    }
}

fn section(destination: &Destination) -> Option<Section> {
    match destination {
        Destination::Section(section) | Destination::Admin(section, _) => Some(*section),
        Destination::Home => Some(Section::Home),
        Destination::Viewing => Some(Section::Viewing),
        Destination::Episodes(_) => Some(Section::Episodes),
        Destination::Calendar(_) => Some(Section::Calendar),
        Destination::Planets => Some(Section::Planets),
        Destination::Awards => Some(Section::Awards),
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

fn compact_toggle(watch: &Watch, theme: &Kit) -> El {
    let open = watch.navigation_sheet.is_open();
    toolbar_icon(
        &icons::MENU,
        if open {
            "طيّ القائمة"
        } else {
            "إظهار القائمة"
        },
    )
    .expanded(open)
    .on_press(|watch: &mut Watch| toggle_navigation(watch, true))
    .build(theme)
    .key("navigation-toggle")
}

pub fn toggle_navigation(watch: &mut Watch, compact: bool) {
    if compact && !watch.navigation_sheet.is_open() {
        drop(watch.navigation_sheet.open_at(SheetDetent::Large));
    } else {
        drop(watch.navigation_sheet.close());
        if !compact {
            watch.sidebar_peeking = false;
            watch.sidebar.toggle();
        }
    }
}

fn nav_sections(watch: &Watch, theme: &Kit) -> (Vec<El>, El) {
    let route = watch.destination.as_ref().and_then(section);
    let active = route.or_else(|| watch.history.last().and_then(section));
    let admin = is_admin(watch);
    let groups: &[(&str, &[Section])] = &[
        (
            "المكتبة",
            &[
                Section::Home,
                Section::Browse,
                Section::Search,
                Section::Watch,
            ],
        ),
        (
            "المساحة الشخصية",
            &[
                Section::Library,
                Section::Downloads,
                Section::Profile,
                Section::Admin,
            ],
        ),
        (
            "اكتشف",
            &[
                Section::Calendar,
                Section::Episodes,
                Section::Trailers,
                Section::Planets,
                Section::Studios,
                Section::People,
                Section::Awards,
            ],
        ),
    ];
    let sections = groups
        .iter()
        .map(|(name, pages)| {
            let rows = pages
                .iter()
                .copied()
                .filter(|page| !page.admin_only() || admin)
                .map(|page| route_row(page, active, theme));
            col()
                .key(*name)
                .role("group")
                .label(*name)
                .gap(3.0)
                .children(rows)
        })
        .collect();
    (sections, route_row(Section::Settings, active, theme))
}

fn sidebar(watch: &Watch, theme: &Kit, floating: bool) -> El {
    let (sections, settings) = nav_sections(watch, theme);
    let header = row()
        .h(42.0)
        .center_y()
        .pl(if floating { 10.0 } else { 38.0 })
        .child(brand(theme).key("sidebar-brand"));
    let mut sidebar = Sidebar::new()
        .label("أقسام نحّاس")
        .inset(NAV_INSET)
        .row_gap(12.0)
        .header_padding(0.0, 10.0)
        .footer(
            col()
                .radius(12.0)
                .fill(theme.c.surface_raised)
                .border(1.0, theme.c.border_weak)
                .child(settings),
        )
        .header(header);
    for section in sections {
        sidebar = sidebar.child(section);
    }
    sidebar.build(theme).key("viewer-nav")
}

fn sidebar_peek(watch: &Watch, theme: &Kit, reduced_motion: bool) -> El {
    let width = if watch.sidebar_peeking {
        watch.sidebar.width() + DESKTOP_FRAME
    } else {
        14.0
    };
    // Keep the edge and panel under one hover target so moving into the panel never closes it.
    col()
        .key("sidebar-peek-edge")
        .pin(Some(0.0), Some(52.0), None, Some(DESKTOP_FRAME))
        .w(width)
        .pl(DESKTOP_FRAME)
        .paint_order(1)
        .on_hover_change(|watch: &mut Watch, hovered, tx| {
            if watch.sidebar_peeking == hovered {
                tx.live_only();
            } else {
                watch.sidebar_peeking = hovered;
            }
        })
        .on_window_focus(|watch: &mut Watch, focused, tx| {
            if !focused && watch.sidebar_peeking {
                watch.sidebar_peeking = false;
            } else {
                tx.live_only();
            }
        })
        .children(watch.sidebar_peeking.then(|| {
            let transition = if reduced_motion {
                Transition::opacity()
            } else {
                Transition::offset(24.0, 0.0).combined(Transition::opacity())
            };
            let panel = col()
                .key("sidebar-peek-panel")
                .w(watch.sidebar.width())
                .grow(1.0)
                .min_h(0.0)
                .hit()
                .on_press(rune::TxHandler::any(|tx| tx.live_only()))
                .preserve_focus_on_press(true)
                .focusable(false)
                .role("navigation")
                .label("أقسام نحّاس")
                .radius(theme.radius.lg)
                .fill(theme.c.bg_deep)
                .border(1.0, theme.c.border_muted)
                .transition(transition)
                .child(sidebar(watch, theme, true));
            theme.elevate(panel, &theme.elevation.floating)
        }))
}

pub fn compact_menu(watch: &Watch, theme: &Kit, cx: &Cx<Watch>, overlays: &mut Vec<El>) {
    if !watch.navigation_sheet.is_open() {
        return;
    }
    let (sections, settings) = nav_sections(watch, theme);
    let list = col()
        .key("viewer-nav")
        .w_full()
        .gap(6.0)
        .role("navigation")
        .label("أقسام نحّاس")
        .children(sections);
    Sheet::new("compact-navigation", &watch.navigation_sheet)
        .bind(|watch: &mut Watch| &mut watch.navigation_sheet)
        .title("نحّاس")
        .close_button(true)
        .close_label("إغلاق القائمة")
        .grabber_label("حجم القائمة")
        .desktop_presentation(SheetDesktopPresentation::Sheet)
        .focus_return("navigation-toggle")
        .child(list)
        .footer(settings)
        .build(theme, cx, overlays);
}

fn route_row(page: Section, active: Option<Section>, theme: &Kit) -> El {
    let (key, title, glyph) = page.display();
    let selected = active.is_some_and(|active| {
        active == page
            || matches!(
                (page, active),
                (Section::Watch, Section::Viewing)
                    | (
                        Section::Library,
                        Section::Saved | Section::History | Section::Collections
                    )
                    | (
                        Section::Downloads,
                        Section::DeviceDownloads | Section::ServerDownloads
                    )
                    | (
                        Section::Settings,
                        Section::Password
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
    });
    SidebarRow::new(title)
        .avatar(icon(glyph, 22.0).color(if selected {
            theme.c.icon_base
        } else {
            theme.c.icon_muted
        }))
        .height(40.0)
        .title_style(theme.ty.body)
        .selected(selected)
        .on_select(move |watch: &mut Watch, _| watch.navigate(page.destination()))
        .build(theme)
        .key(key)
        .radius(10.0)
        .px(14.0)
        .gap(13.0)
}

pub fn shell(watch: &Watch, theme: &Kit, compact: bool, reduced_motion: bool, page: El) -> El {
    let home = matches!(watch.page, Some(crate::catalog::Page::Home(_)))
        && matches!(watch.destination, Some(Destination::Home));
    let has_back = !watch.history.is_empty() && !(home && watch.pending_destination.is_some());
    let mut toolbar = Toolbar::new();
    if compact {
        toolbar = toolbar.leading(compact_toggle(watch, theme));
    }
    if has_back {
        toolbar = toolbar.leading(
            toolbar_icon(&icons::ARROW_RIGHT, "رجوع")
                .on_press(Watch::back)
                .build(theme)
                .key("page-back"),
        );
    }
    let viewport_key = match &watch.destination {
        Some(Destination::Work(id)) => format!("page-viewport-work-{id}"),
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
    let mut page = col().w_full().child(page);
    if !home
        && !watch
            .destination
            .as_ref()
            .is_some_and(Destination::wide_catalog)
    {
        page = page.max_w(CONTENT_MAX_WIDTH);
    }
    let mut content = col()
        .key(viewport_key)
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
                .px(if home { 0.0 } else { content_padding(compact) })
                .py(if home { 0.0 } else { 22.0 })
                .child(page),
        );
    if !matches!(
        watch.destination,
        Some(Destination::Home | Destination::Episodes(_))
    ) {
        content = content.transition(Transition::asymmetric(
            Transition::opacity(),
            Transition::none(),
        ));
    }
    if home {
        content = content
            .on_mount(|watch: &mut Watch, tx| {
                tx.scroll_to_y("page-viewport-home", watch.home_scroll_y)
            })
            .on_scroll_offset_state(|watch: &mut Watch, pos, tx| {
                watch.home_scroll_y = pos.offset[1];
                tx.live_only();
            });
    }
    if compact {
        ShellPage::new(content)
            .key("viewer")
            .toolbar(toolbar)
            .toolbar_in_panel()
            .frame_inset(COMPACT_FRAME)
            .window_drag(false)
            .build(theme)
    } else {
        let mut split = SplitView::new(content)
            .key("viewer")
            .sidebar(
                &watch.sidebar,
                |watch: &mut Watch| &mut watch.sidebar,
                if watch.sidebar.is_open() {
                    sidebar(watch, theme, false)
                } else {
                    el()
                },
            )
            .sidebar_padding(0.0, 0.0)
            .region_labels("أقسام نحّاس", "")
            .grip_labels("عرض القائمة", "")
            .pane_keys("sidebar", "main-pane", "inspector-pane")
            .sidebar_toggle_key("navigation-toggle")
            .sidebar_toggle(
                SidebarToggle::new()
                    .size(ControlSize::Large)
                    .labels("إظهار القائمة", "إخفاء القائمة")
                    .shortcut(if cfg!(target_os = "macos") {
                        "⌘B"
                    } else {
                        "Ctrl+B"
                    }),
            )
            .frame_inset(DESKTOP_FRAME)
            .titlebar(false)
            .toolbar_in_panel()
            .window_drag(false)
            .reduced_motion(reduced_motion);
        if has_back {
            split = split.toolbar(toolbar);
        }
        el().w_full()
            .h_full()
            .child(
                split
                    .build(theme)
                    .pt(if has_back { 0.0 } else { DESKTOP_FRAME }),
            )
            .children(
                (!watch.sidebar.is_open()).then(|| sidebar_peek(watch, theme, reduced_motion)),
            )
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
