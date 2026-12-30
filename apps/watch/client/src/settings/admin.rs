use nahhas_ui::{heading, label, muted, quiet, surface};
use rune::{Direction, El, col, row};
use rune_kit::Kit;
use serde::{Deserialize, de::DeserializeOwned};

use crate::{
    Watch,
    catalog::Destination,
    connection::{CheckError, Session},
    navigation::Section,
};

pub enum Data {
    Health(Overview),
    Jobs(Operations),
    Access(List<Account>),
    Devices(List<Device>),
    Providers(Providers),
    Addons(Addons),
}

#[derive(Deserialize)]
pub struct Overview {
    schema: Schema,
    counts: Counts,
    checks: Vec<Check>,
}

#[derive(Deserialize)]
struct Schema {
    compatible: bool,
}

#[derive(Deserialize)]
struct Counts {
    works: u64,
    episodes: u64,
    accounts: u64,
}

#[derive(Deserialize)]
struct Check {
    label: String,
    ok: bool,
    detail: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Operations {
    available: bool,
    active_job: Option<Job>,
    last_job: Option<Job>,
    backups: Vec<Backup>,
}

#[derive(Deserialize)]
struct Job {
    message: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Backup {
    created_at: String,
    version: String,
}

#[derive(Deserialize)]
pub struct List<T> {
    rows: Vec<T>,
    total: u64,
    #[serde(skip)]
    number: u32,
}

#[derive(Deserialize)]
pub struct Account {
    name: String,
    access: String,
}

#[derive(Deserialize)]
pub struct Device {
    name: String,
    platform: String,
    revoked: bool,
    current: Option<bool>,
}

#[derive(Deserialize)]
struct ServerSettings {
    providers: Providers,
}

#[derive(Deserialize)]
pub struct Providers {
    tmdb: Provider,
    fanart: Provider,
}

#[derive(Deserialize)]
struct Provider {
    configured: bool,
    source: String,
}

#[derive(Deserialize)]
pub struct Addons {
    invalid: bool,
    source: String,
    addons: Vec<Addon>,
}

#[derive(Deserialize)]
struct Addon {
    name: String,
}

pub fn load(section: Section, number: u32, session: &Session) -> Result<Data, CheckError> {
    match section {
        Section::ServerHealth => session
            .get("/api/v1/admin/server/overview", &[])
            .map(Data::Health),
        Section::ServerJobs => session
            .get("/api/v1/admin/server/operations", &[])
            .map(Data::Jobs),
        Section::Family | Section::Restrictions => {
            list(session, "/api/v1/admin/settings/accounts", number).map(Data::Access)
        }
        Section::Devices => {
            list(session, "/api/v1/admin/settings/devices", number).map(Data::Devices)
        }
        Section::Providers => session
            .get::<ServerSettings>("/api/v1/admin/server/settings", &[])
            .map(|settings| Data::Providers(settings.providers)),
        Section::TorrentAddons => session
            .get("/api/v1/admin/server/torrent-addons", &[])
            .map(Data::Addons),
        _ => Err(CheckError::NotFound),
    }
}

fn list<T: DeserializeOwned>(
    session: &Session,
    path: &str,
    number: u32,
) -> Result<List<T>, CheckError> {
    let mut response: List<T> = session.get(path, &[("page", &number.to_string())])?;
    response.number = number;
    Ok(response)
}

pub fn render(section: Section, data: &Data, busy: bool, theme: &Kit) -> El {
    let (key, title, _) = section.display();
    let number = match data {
        Data::Access(accounts) => accounts.number,
        Data::Devices(devices) => devices.number,
        _ => 1,
    };
    let content = match data {
        Data::Health(overview) => health(overview, theme),
        Data::Jobs(jobs) => operations(jobs, theme),
        Data::Access(accounts) => list_view(section, accounts, busy, theme, |account| {
            let access = match account.access.as_str() {
                "allowed" => "وصول كامل",
                "blocked" => "محظور",
                "custom" => "وصول مقيّد",
                _ => "غير معروف",
            };
            line(&account.name, access, theme)
        }),
        Data::Devices(devices) => list_view(section, devices, busy, theme, |device| {
            let status = match (device.revoked, device.current) {
                (true, _) => "أُلغي وصوله",
                (false, Some(true)) => "الجهاز الحالي",
                (false, _) => "مصرّح له",
            };
            line(
                &device.name,
                &format!("{status} · {}", device.platform),
                theme,
            )
        }),
        Data::Providers(providers) => {
            let mut panel = surface(theme);
            for (name, provider) in [("TMDB", &providers.tmdb), ("Fanart.tv", &providers.fanart)] {
                let status = if provider.configured {
                    source(&provider.source)
                } else {
                    "غير مهيّأ"
                };
                panel = panel.child(line(name, status, theme));
            }
            panel
        }
        Data::Addons(settings) => {
            let mut panel = surface(theme).child(muted(
                if settings.invalid {
                    "إعداد الإضافات غير صالح."
                } else {
                    source(&settings.source)
                },
                theme,
            ));
            for addon in &settings.addons {
                panel = panel.child(label(&addon.name, theme));
            }
            panel
        }
    };
    col()
        .key(format!("{key}-page"))
        .w_full()
        .max_w(660.0)
        .gap(16.0)
        .child(heading(title, theme))
        .child(muted("عرض الحالة والإعدادات الحالية.", theme))
        .child(content)
        .child(
            page_button("حدّث البيانات", section, number, busy, theme).key("refresh-admin-settings"),
        )
}

fn health(overview: &Overview, theme: &Kit) -> El {
    let counts = &overview.counts;
    let mut panel = surface(theme)
        .child(line("قاعدة البيانات", "متصلة", theme))
        .child(line(
            "مخطط قاعدة البيانات",
            if overview.schema.compatible {
                "متوافق"
            } else {
                "يحتاج إلى مراجعة"
            },
            theme,
        ));
    for (name, value) in [
        ("الأعمال", counts.works),
        ("الحلقات", counts.episodes),
        ("الحسابات", counts.accounts),
    ] {
        panel = panel.child(line(name, &value.to_string(), theme));
    }
    for check in &overview.checks {
        panel = panel
            .child(line(
                &check.label,
                if check.ok {
                    "سليم"
                } else {
                    "يحتاج إلى مراجعة"
                },
                theme,
            ))
            .child(muted(&check.detail, theme));
    }
    panel
}

fn operations(ops: &Operations, theme: &Kit) -> El {
    let mut panel = surface(theme).child(line(
        "عامل الصيانة",
        if ops.available {
            "متصل"
        } else {
            "غير متاح في هذا التثبيت"
        },
        theme,
    ));
    if let Some(job) = &ops.active_job {
        panel = panel.child(line("المهمة الجارية", &job.message, theme));
    } else if let Some(job) = &ops.last_job {
        panel = panel.child(line("المهمة الأخيرة", &job.message, theme));
    }
    panel = panel.child(line(
        "النسخ الاحتياطية",
        &ops.backups.len().to_string(),
        theme,
    ));
    for backup in &ops.backups {
        panel = panel.child(
            muted(format!("{} · {}", backup.created_at, backup.version), theme).dir(Direction::Ltr),
        );
    }
    panel
}

fn list_view<T>(
    section: Section,
    list: &List<T>,
    busy: bool,
    theme: &Kit,
    render: impl Fn(&T) -> El,
) -> El {
    // The access endpoints return fixed pages of 20 rows.
    let earlier = list.number > 1;
    let later = u64::from(list.number) * 20 < list.total;
    surface(theme)
        .children(list.rows.is_empty().then(|| muted("لا توجد نتائج.", theme)))
        .children(list.rows.iter().map(render))
        .children((earlier || later).then(|| {
            row()
                .gap(8.0)
                .children(
                    earlier.then(|| page_button("السابق", section, list.number - 1, busy, theme)),
                )
                .children(
                    later.then(|| page_button("التالي", section, list.number + 1, busy, theme)),
                )
        }))
}

fn page_button(title: &str, section: Section, number: u32, busy: bool, theme: &Kit) -> El {
    quiet(title)
        .disabled(busy)
        .on_press(move |watch: &mut Watch| watch.load(Destination::Admin(section, number)))
        .build(theme)
}

fn line(name: &str, value: &str, theme: &Kit) -> El {
    col()
        .gap(2.0)
        .child(label(name, theme).font(theme.ty.body_medium))
        .child(muted(value, theme))
}

fn source(value: &str) -> &'static str {
    match value {
        "server" => "مهيّأ في الخادم",
        "environment" => "مهيّأ من بيئة الخادم",
        "disabled" => "معطّل",
        "unconfigured" => "غير مهيّأ",
        _ => "غير معروف",
    }
}
