use nahhas_ui::{heading, icons, muted};
use rune::{El, Icon, ScrollSpec, TextStyle, col, icon, row, text};
use rune_kit::{
    ControlSize, IconButton, IconButtonVariant, Kit,
    shell::{Page as ShellPage, Sidebar, SidebarRow, SidebarSection, SplitView, Toolbar},
};

use crate::{
    Watch,
    catalog::{Browse, Destination},
};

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
            Self::Home => ("home", "الرئيسية", &MONITOR),
            Self::Browse => ("browse", "تصفّح المكتبة", &DOT_GRID),
            Self::Search => ("search-nav", "البحث", &MAGNIFYING_GLASS),
            Self::Watch => ("watch-nav", "المشاهدة", &OUTLINE_VIDEO),
            Self::Viewing => ("viewing", "متابعة المشاهدة", &OUTLINE_VIDEO),
            Self::Calendar => ("calendar", "تقويم المكتبة", &CHECKLIST),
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
            Self::DeviceDownloads => ("device-downloads", "تنزيلات هذا الجهاز", &DOWNLOAD),
            Self::ServerDownloads => ("server-downloads", "تنزيلات خادم المنزل", &DOWNLOAD),
            Self::Profile => ("account", "ملفي الشخصي", &GLASSES),
            Self::Settings => ("settings", "الإعدادات", &SETTINGS_GEAR),
            Self::Password => ("password", "تغيير كلمة المرور", &SHIELD),
            Self::Admin => ("admin", "إدارة الفهرس", &DOT_GRID),
            Self::AddWork => ("add-work", "إضافة عمل", &PLUS),
            Self::ServerHealth => ("server-health", "صحة الخادم", &SERVER),
            Self::ServerJobs => ("server-jobs", "المهام والصيانة", &TASK),
            Self::Family => ("family", "حسابات العائلة", &SHARE),
            Self::Restrictions => ("restrictions", "قيود المشاهدة", &SHIELD),
            Self::Devices => ("devices", "الأجهزة المتصلة", &MONITOR),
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
            Self::Browse => Destination::Browse(Browse {
                number: 1,
                ..Default::default()
            }),
            Self::Viewing => Destination::Viewing,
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
        Destination::Viewing => Some(Section::Viewing),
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
            icon(&icons::OUTLINE_VIDEO, 19.0)
                .color(theme.c.icon_base)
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

fn toggle(watch: &Watch, theme: &Kit, compact: bool) -> El {
    let open = if compact {
        watch.navigation_open
    } else {
        watch.sidebar.is_open()
    };
    toolbar_icon(
        if compact && open {
            &icons::CLOSE
        } else {
            &icons::LAYOUT_RIGHT
        },
        if open {
            "إخفاء القائمة"
        } else {
            "إظهار القائمة"
        },
    )
    .expanded(open)
    .on_press(move |watch: &mut Watch| {
        if compact {
            watch.navigation_open = !watch.navigation_open;
        } else {
            watch.sidebar.toggle();
        }
    })
    .build(theme)
    .key("navigation-toggle")
}

fn sidebar(watch: &Watch, theme: &Kit, compact: bool) -> El {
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
        (
            "المساحة الشخصية",
            &[
                Section::Library,
                Section::Downloads,
                Section::Profile,
                Section::Admin,
            ],
        ),
    ];
    let mut sidebar = Sidebar::new()
        .label("أقسام نحّاس")
        .inset(12.0)
        .row_gap(2.0)
        .header_padding(8.0, 15.0)
        .footer(route_row(Section::Settings, active, theme));
    if !compact {
        sidebar = sidebar.header(
            row()
                .h(34.0)
                .px(6.0)
                .center_y()
                .justify_between()
                .child(brand(theme))
                .child(toggle(watch, theme, false)),
        );
    }
    for (name, pages) in groups {
        let rows = pages
            .iter()
            .copied()
            .filter(|page| !page.admin_only() || admin)
            .map(|page| route_row(page, active, theme));
        sidebar = sidebar.section(SidebarSection::new(*name).rows(rows));
    }
    sidebar.build(theme).key("viewer-nav")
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
        .icon(glyph)
        .height(32.0)
        .selected(selected)
        .on_select(move |watch: &mut Watch, _| watch.navigate(page.destination()))
        .build(theme)
        .key(key)
}

pub fn shell(
    watch: &Watch,
    theme: &Kit,
    dark: bool,
    compact: bool,
    reduced_motion: bool,
    page: El,
) -> El {
    let route = watch.destination.as_ref().and_then(section);
    let mut toolbar = Toolbar::new().trailing(appearance(watch, dark, theme));
    if compact || !watch.sidebar.is_open() {
        toolbar = toolbar.leading(toggle(watch, theme, compact));
    }
    if !watch.history.is_empty() && !(compact && watch.navigation_open) {
        toolbar = toolbar.leading(
            toolbar_icon(&icons::ARROW_RIGHT, "رجوع")
                .on_press(Watch::back)
                .build(theme)
                .key("page-back"),
        );
    }
    toolbar = toolbar.leading(
        muted(
            if compact && watch.navigation_open {
                "نحّاس"
            } else {
                route.map_or("العمل", Section::title)
            },
            theme,
        )
        .font(theme.ty.ui_medium)
        .truncate(),
    );
    let viewport_key = match &watch.destination {
        Some(Destination::Work(id)) => format!("page-viewport-work-{id}"),
        Some(destination) => {
            let key = section(destination).map_or("none", |section| section.display().0);
            format!("page-viewport-{key}")
        }
        None => "page-viewport".into(),
    };
    let content = col()
        .key(viewport_key)
        .grow(1.0)
        .min_h(0.0)
        .w_full()
        .scroll(ScrollSpec::default())
        .child(
            col()
                .w_full()
                .items_center()
                .px(if compact { 16.0 } else { 28.0 })
                .py(22.0)
                .child(col().w_full().max_w(1010.0).child(page)),
        );
    if compact {
        ShellPage::new(if watch.navigation_open {
            sidebar(watch, theme, true)
        } else {
            content
        })
        .key("viewer")
        .toolbar(toolbar)
        .toolbar_in_panel()
        .frame_inset(5.0)
        .window_drag(false)
        .build(theme)
    } else {
        SplitView::new(content)
            .key("viewer")
            .sidebar(
                &watch.sidebar,
                |watch: &mut Watch| &mut watch.sidebar,
                sidebar(watch, theme, false),
            )
            .sidebar_padding(0.0, 0.0)
            .region_labels("أقسام نحّاس", "")
            .grip_labels("عرض القائمة", "")
            .pane_keys("sidebar", "main-pane", "inspector-pane")
            .hide_sidebar_toggle()
            .toolbar(toolbar)
            .toolbar_in_panel()
            .window_drag(false)
            .reduced_motion(reduced_motion)
            .build(theme)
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
    } else if !matches!(section, Section::Home | Section::Search) {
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
