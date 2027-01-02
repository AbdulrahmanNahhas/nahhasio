//! Library release calendar, backed by the server's recorded dates.

use nahhas_ui::{heading, label, muted, surface};
use rune::{El, SurfaceFit, col, el, row};
use rune_kit::{
    Button, ButtonVariant, ControlSize, IconButton, Kit, SegmentedControl, Select, SelectOption,
    SelectState,
};
use serde::Deserialize;
use std::time::{SystemTime, UNIX_EPOCH};
use uuid::Uuid;

use crate::{
    Watch, artwork,
    cards::{self, Card},
    catalog::{Artwork, Destination, Upcoming, WorkSummary},
    connection::{CheckError, Session},
    navigation::Section,
};

const MONTHS: [&str; 12] = [
    "يناير",
    "فبراير",
    "مارس",
    "أبريل",
    "مايو",
    "يونيو",
    "يوليو",
    "أغسطس",
    "سبتمبر",
    "أكتوبر",
    "نوفمبر",
    "ديسمبر",
];
const WEEKDAYS: [&str; 7] = [
    "الأحد",
    "الاثنين",
    "الثلاثاء",
    "الأربعاء",
    "الخميس",
    "الجمعة",
    "السبت",
];
const SEASONS: [&str; 5] = ["الشتاء", "الربيع", "الصيف", "الخريف", "السنة كاملة"];
const MODES: [Mode; 4] = [Mode::Seasons, Mode::Month, Mode::Agenda, Mode::Upcoming];
const KINDS: [(&str, &str); 3] = [
    ("all", "كل المواعيد"),
    ("installments", "الأفلام والمواسم"),
    ("episodes", "الحلقات"),
];

#[derive(Clone, Copy, Default, PartialEq)]
enum Mode {
    #[default]
    Seasons,
    Month,
    Agenda,
    Upcoming,
}

#[derive(Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(try_from = "String")]
struct Date {
    year: u32,
    month: u32,
    day: u32,
}

impl TryFrom<String> for Date {
    type Error = &'static str;

    fn try_from(value: String) -> Result<Self, Self::Error> {
        Self::parse(&value)
    }
}

impl Date {
    fn parse(value: &str) -> Result<Self, &'static str> {
        let invalid = "invalid release date";
        let mut parts = value.split('-').map(str::parse::<u32>);
        let date = Self {
            year: parts.next().and_then(Result::ok).ok_or(invalid)?,
            month: parts.next().and_then(Result::ok).ok_or(invalid)?,
            day: parts.next().and_then(Result::ok).ok_or(invalid)?,
        };
        if (1..=9999).contains(&date.year)
            && (1..=12).contains(&date.month)
            && (1..=date.month_days()).contains(&date.day)
            && parts.next().is_none()
        {
            Ok(date)
        } else {
            Err(invalid)
        }
    }
    fn month_days(self) -> u32 {
        match self.month {
            2 if self.year.is_multiple_of(4)
                && (!self.year.is_multiple_of(100) || self.year.is_multiple_of(400)) =>
            {
                29
            }
            2 => 28,
            4 | 6 | 9 | 11 => 30,
            _ => 31,
        }
    }

    fn weekday(self) -> usize {
        // Gregorian weekday, with Sunday at index zero.
        let offsets = [0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4];
        let year = self.year - u32::from(self.month < 3);
        ((year + year / 4 - year / 100 + year / 400 + offsets[self.month as usize - 1] + self.day)
            % 7) as usize
    }

    fn label(self) -> String {
        format!(
            "{} {} {}",
            self.day,
            MONTHS[self.month as usize - 1],
            self.year
        )
    }

    fn ordinal(self) -> u64 {
        let year = u64::from(self.year - 1);
        let prior_months: u32 = (1..self.month)
            .map(|month| Self { month, ..self }.month_days())
            .sum();
        365 * year + year / 4 - year / 100 + year / 400 + u64::from(prior_months + self.day)
    }
}

pub fn activity_date(timestamp: &str) -> Option<String> {
    Date::parse(timestamp.get(..10)?).ok().map(Date::label)
}

pub fn relative_release_date(value: &str) -> Option<String> {
    let release = Date::parse(value).ok()?.ordinal();
    // The catalog's dates are date-only; use the UTC calendar day as the reference.
    let epoch = Date {
        year: 1970,
        month: 1,
        day: 1,
    }
    .ordinal();
    let today = epoch + SystemTime::now().duration_since(UNIX_EPOCH).ok()?.as_secs() / 86_400;
    Some(relative_days(today as i64 - release as i64))
}

fn relative_days(days: i64) -> String {
    let prefix = if days < 0 { "بعد" } else { "منذ" };
    let (count, singular, dual, plural, counted) = match days.unsigned_abs() {
        0 => return "اليوم".into(),
        1 => return if days < 0 { "غدًا" } else { "أمس" }.into(),
        n @ 2..=6 => (n, "يوم", "يومين", "أيام", "يومًا"),
        n @ 7..=29 => (n / 7, "أسبوع", "أسبوعين", "أسابيع", "أسبوعًا"),
        n @ 30..=364 => ((n / 30).min(11), "شهر", "شهرين", "أشهر", "شهرًا"),
        n => (n / 365, "سنة", "سنتين", "سنوات", "سنة"),
    };
    match count {
        1 => format!("{prefix} {singular}"),
        2 => format!("{prefix} {dual}"),
        3..=10 => format!("{prefix} \u{2066}{count}\u{2069} {plural}"),
        _ => format!("{prefix} \u{2066}{count}\u{2069} {counted}"),
    }
}

#[derive(Clone, Copy, Default)]
pub struct Query {
    mode: Mode,
    year: u32,
    month: u32,
    day: Option<u32>,
    whole_year: bool,
    agenda_month: Option<u32>,
    kind: usize,
    undated: bool,
    page: u64,
}

impl Query {
    pub fn for_screen(compact: bool) -> Self {
        if compact {
            Self {
                mode: Mode::Agenda,
                ..Default::default()
            }
        } else {
            Self::default()
        }
    }

    pub fn upcoming() -> Self {
        Self {
            mode: Mode::Upcoming,
            ..Self::default()
        }
    }
    fn change(self, watch: &mut Watch) {
        watch.load(Destination::Calendar(Self { page: 1, ..self }));
    }

    fn shift(self, months: i32) -> Self {
        let index = ((self.year as i32 - 1) * 12 + self.month as i32 - 1 + months)
            .clamp(0, 9999 * 12 - 1) as u32;
        Self {
            year: index / 12 + 1,
            month: index % 12 + 1,
            day: None,
            ..self
        }
    }

    fn request(self, session: &Session, overview: bool) -> Result<ReleasePage, CheckError> {
        let scope = match self.mode {
            Mode::Upcoming if self.undated => "undated",
            Mode::Upcoming => "upcoming",
            _ => "year",
        };
        let kind = if matches!(self.mode, Mode::Seasons | Mode::Upcoming) {
            "installments"
        } else {
            KINDS[self.kind].0
        };
        let mut params = vec![
            ("scope", scope.to_string()),
            ("kind", kind.to_string()),
            (
                "page",
                if overview { 1 } else { self.page.max(1) }.to_string(),
            ),
            ("pageSize", "24".into()),
        ];
        if self.year != 0 && self.mode != Mode::Upcoming {
            params.push(("year", self.year.to_string()));
            match self.mode {
                Mode::Seasons if !self.whole_year => {
                    params.push(("season", self.season().to_string()))
                }
                Mode::Month => {
                    params.push(("month", self.month.to_string()));
                    if let Some(day) = self.day.filter(|_| !overview) {
                        params.push(("day", day.to_string()));
                    }
                }
                Mode::Agenda => {
                    if let Some(month) = self.agenda_month {
                        params.push(("month", month.to_string()));
                    }
                }
                _ => {}
            }
        }
        let params: Vec<_> = params
            .iter()
            .map(|(key, value)| (*key, value.as_str()))
            .collect();
        session.get("/api/v1/releases", &params)
    }

    fn season(self) -> u32 {
        (self.month - 1) / 3 + 1
    }

    pub fn load(mut self, session: &Session) -> Result<Releases, CheckError> {
        if self.year == 0 {
            let initial = if self.mode == Mode::Upcoming {
                self.request(session, false)?
            } else {
                session.get::<ReleasePage>("/api/v1/releases", &[("pageSize", "1")])?
            };
            self.year = initial.as_of.year;
            self.month = initial.as_of.month;
            if self.mode == Mode::Upcoming {
                return Ok(Releases {
                    query: self,
                    feed: initial,
                    month: None,
                });
            }
        }
        let month = if self.mode == Mode::Month {
            let overview = self.request(session, true)?;
            self.day = self
                .day
                .or_else(|| overview.days.first().map(|entry| entry.date.day))
                .or_else(|| {
                    (self.year == overview.as_of.year && self.month == overview.as_of.month)
                        .then_some(overview.as_of.day)
                })
                .or(Some(1));
            Some(overview)
        } else {
            None
        };
        let feed = self.request(session, false)?;
        Ok(Releases {
            query: self,
            feed,
            month,
        })
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Release {
    pub id: Uuid,
    work_id: Uuid,
    work_title: String,
    work_title_ar: Option<String>,
    pub installment_id: Uuid,
    #[serde(default)]
    pub status: String,
    installment_title: Option<String>,
    installment_kind: Option<String>,
    kind: String,
    episode_number: Option<String>,
    title: Option<String>,
    release_date: Option<Date>,
    pub poster: Option<Artwork>,
    work: Option<WorkSummary>,
    pub installment: Option<Upcoming>,
}

impl Release {
    fn name(&self) -> &str {
        self.work_title_ar
            .as_deref()
            .filter(|title| !title.trim().is_empty())
            .unwrap_or(&self.work_title)
    }

    pub fn caption(&self) -> String {
        let date = self
            .release_date
            .map_or_else(|| "دون تاريخ محدّد".into(), Date::label);
        match self
            .installment_title
            .as_deref()
            .filter(|title| *title != self.name())
        {
            Some(title) => format!("{title} · {date}"),
            None => date,
        }
    }
}

#[derive(Deserialize)]
struct Day {
    date: Date,
    count: u64,
    #[serde(default)]
    previews: Vec<Release>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ReleasePage {
    items: Vec<Release>,
    total: u64,
    page: u64,
    page_size: u64,
    as_of: Date,
    years: Vec<u32>,
    days: Vec<Day>,
}

pub struct Releases {
    query: Query,
    feed: ReleasePage,
    month: Option<ReleasePage>,
}

pub fn upcoming_preview(session: &Session) -> Result<Vec<Release>, CheckError> {
    let feed: ReleasePage = session.get(
        "/api/v1/releases",
        &[("scope", "upcoming"), ("pageSize", "3")],
    )?;
    Ok(feed.items)
}

pub fn upcoming_row(watch: &Watch, entry: &Release, theme: &Kit) -> El {
    let target = crate::sources::Target {
        work: entry.work_id,
        installment_id: entry.installment_id,
        episode_id: (entry.kind == "episode").then_some(entry.id),
    };
    let unit = match entry.episode_number.as_deref() {
        Some(number) => {
            let number = crate::catalog::episode_label(number);
            match entry
                .title
                .as_deref()
                .filter(|title| !title.trim().is_empty() && *title != number)
            {
                Some(title) => Some(format!("{number} · {title}")),
                None => Some(number),
            }
        }
        None => entry
            .installment_title
            .as_deref()
            .filter(|title| !title.trim().is_empty() && *title != entry.name())
            .map(str::to_owned)
            .or_else(|| match entry.installment_kind.as_deref() {
                Some("movie") => Some("فيلم".into()),
                Some("special") => Some("حلقة خاصة".into()),
                Some("season") => Some("موسم".into()),
                _ => None,
            }),
    };
    let date = col()
        .w(61.0)
        .h(62.0)
        .center()
        .gap(1.0)
        .radius(10.0)
        .fill(theme.c.layer_02);
    let date = if let Some(day) = entry.release_date {
        date.label(day.label())
            .child(label(day.day.to_string(), theme).font(theme.ty.body_medium))
            .child(muted(MONTHS[day.month as usize - 1], theme).font(theme.ty.small))
    } else {
        date.child(muted("دون موعد", theme))
    };
    let key = format!("home-upcoming-{}", entry.id);
    let button_key = key.clone();
    theme.interactive(
        row()
            .key(key)
            .w_full()
            .min_w(0.0)
            .min_h(72.0)
            .center_y()
            .padding(5.0)
            .gap(10.0)
            .radius(10.0)
            .role("button")
            .label(entry.name())
            .description(format!(
                "{} · {}",
                unit.as_deref().unwrap_or("موعد إصدار"),
                entry
                    .release_date
                    .map_or_else(|| "دون موعد".into(), Date::label)
            ))
            .focusable(true)
            .disabled(watch.busy)
            .on_press(move |watch: &mut Watch| {
                watch.selected_catalog_card = Some(button_key.clone());
                watch.follow(Destination::Work(target.work));
                watch.open_work_unit(target);
            })
            .child(date.a11y_hidden())
            .child(
                col()
                    .w(0.0)
                    .grow(1.0)
                    .min_w(0.0)
                    .gap(3.0)
                    .a11y_hidden()
                    .child(
                        label(entry.name(), theme)
                            .font(theme.ty.body_medium)
                            .max_lines(2),
                    )
                    .children(unit.map(|unit| muted(unit, theme).max_lines(1))),
            )
            .child(cover(watch, entry, 38.0, theme)),
    )
}

#[derive(Default)]
pub struct Menus {
    year: SelectState,
    month: SelectState,
    kind: SelectState,
}

fn compact_button(
    text: &str,
    key: &str,
    watch: &Watch,
    theme: &Kit,
    press: impl Fn(&mut Watch) + 'static,
) -> El {
    Button::new(text)
        .variant(ButtonVariant::Outline)
        .control_size(ControlSize::Regular)
        .disabled(watch.busy)
        .on_press(press)
        .build(theme)
        .key(key)
}

fn period_arrows(
    current: El,
    watch: &Watch,
    theme: &Kit,
    query: Query,
    step: i32,
    prefix: &str,
) -> El {
    let arrow = |delta, name, icon, help| {
        let next = query.shift(delta);
        let unchanged = if step == 12 {
            next.year == query.year
        } else {
            (next.year, next.month) == (query.year, query.month)
        };
        IconButton::new(icon)
            .label(help)
            .control_size(ControlSize::Regular)
            .disabled(watch.busy || unchanged)
            .on_press(move |w: &mut Watch| next.change(w))
            .build(theme)
            .key(format!("{prefix}-{name}"))
    };
    row()
        .gap(5.0)
        .center_y()
        .child(arrow(
            -step,
            "previous",
            &nahhas_ui::icons::ARROW_RIGHT,
            "الفترة السابقة",
        ))
        .child(current)
        .child(arrow(
            step,
            "next",
            &nahhas_ui::icons::ARROW_LEFT,
            "الفترة التالية",
        ))
}

pub fn view(
    watch: &Watch,
    releases: &Releases,
    width: f32,
    theme: &Kit,
    overlays: &mut Vec<El>,
) -> El {
    let Releases { query, feed, month } = releases;
    let query = *query;
    let tabs = SegmentedControl::new(
        &["المواسم", "التقويم", "القائمة", "القادم"],
        MODES.iter().position(|mode| *mode == query.mode),
    )
    .key("calendar-mode")
    .width(Some(width.min(360.0)))
    .segment_key(0, "calendar-seasons")
    .segment_key(1, "calendar-month")
    .segment_key(2, "calendar-agenda")
    .segment_key(3, "calendar-upcoming")
    .on_pick(move |w, index, _| {
        Query {
            mode: MODES[index],
            day: None,
            ..query
        }
        .change(w)
    })
    .build(theme);
    let header = row()
        .w_full()
        .gap(8.0)
        .center_y()
        .justify_between()
        .flex_wrap()
        .child(heading(
            crate::navigation::Section::Calendar.display().1,
            theme,
        ))
        .child(compact_button(
            "تصفّح الحلقات",
            "calendar-episodes",
            watch,
            theme,
            |w| w.follow(Section::Episodes.destination()),
        ));
    let mut tools = row()
        .w_full()
        .gap(8.0)
        .center_y()
        .justify_between()
        .flex_wrap()
        .child(tabs);
    if query.mode != Mode::Upcoming {
        let mut years = feed.years.clone();
        years.extend([query.year, feed.as_of.year]);
        years.sort_unstable_by(|a, b| b.cmp(a));
        years.dedup();
        let year = Select::options(
            "calendar-year",
            years.iter().map(|year| {
                let text = year.to_string();
                SelectOption::new(text.clone(), text)
            }),
        )
        .label("السنة")
        .current(Some(&query.year.to_string()))
        .control_size(ControlSize::Regular)
        .open_state(&watch.calendar_menus.year, |w: &mut Watch| {
            &mut w.calendar_menus.year
        })
        .on_choose(move |w, id, _| {
            if let Ok(year) = id.parse() {
                Query {
                    year,
                    day: None,
                    ..query
                }
                .change(w);
            }
        })
        .build(theme, overlays);
        tools = tools.child(period_arrows(
            year,
            watch,
            theme,
            query,
            12,
            "calendar-year",
        ));
    }

    let controls = match query.mode {
        Mode::Seasons => {
            let selected = if query.whole_year {
                4
            } else {
                query.season() as usize - 1
            };
            let title = format!("{} {}", SEASONS[selected], query.year);
            let period = if selected == 4 {
                label(title, theme).font(theme.ty.body_medium)
            } else {
                period_arrows(
                    label(title, theme).font(theme.ty.body_medium),
                    watch,
                    theme,
                    query,
                    3,
                    "calendar-season",
                )
            };
            let mut labels = SEASONS;
            if width < 480.0 {
                labels[4] = "الكل";
            }
            let seasons = SegmentedControl::new(&labels, Some(selected))
                .key("calendar-season-filter")
                .width(None)
                .on_pick(move |w, index, _| {
                    let month = if index < 4 {
                        index as u32 * 3 + 1
                    } else {
                        query.month
                    };
                    Query {
                        month,
                        whole_year: index == 4,
                        ..query
                    }
                    .change(w);
                })
                .build(theme);
            surface(theme).child(period).child(seasons)
        }
        Mode::Month | Mode::Agenda => {
            let agenda = query.mode == Mode::Agenda;
            let kind = Select::options(
                "calendar-kind",
                KINDS.map(|(id, text)| SelectOption::new(id, text)),
            )
            .label("نوع الموعد")
            .current(Some(KINDS[query.kind].0))
            .control_size(ControlSize::Regular)
            .open_state(&watch.calendar_menus.kind, |w: &mut Watch| {
                &mut w.calendar_menus.kind
            })
            .on_choose(move |w, id, _| {
                if let Some(kind) = KINDS.iter().position(|(value, _)| *value == id) {
                    Query {
                        kind,
                        day: None,
                        ..query
                    }
                    .change(w);
                }
            })
            .build(theme, overlays);
            let selected = if agenda {
                query.agenda_month.unwrap_or(0)
            } else {
                query.month
            };
            let choices = agenda
                .then(|| SelectOption::new("0", "السنة كاملة"))
                .into_iter()
                .chain(
                    MONTHS
                        .iter()
                        .enumerate()
                        .map(|(i, month)| SelectOption::new((i + 1).to_string(), *month)),
                );
            let month = Select::options("calendar-month-picker", choices)
                .label("الشهر")
                .current(Some(&selected.to_string()))
                .control_size(ControlSize::Regular)
                .open_state(&watch.calendar_menus.month, |w: &mut Watch| {
                    &mut w.calendar_menus.month
                })
                .on_choose(move |w, id, _| {
                    if let Ok(month) = id.parse::<u32>() {
                        let next = if agenda {
                            Query {
                                agenda_month: (month != 0).then_some(month),
                                ..query
                            }
                        } else {
                            Query {
                                month,
                                day: None,
                                ..query
                            }
                        };
                        next.change(w);
                    }
                })
                .build(theme, overlays);
            let period = if agenda {
                row()
                    .gap(9.0)
                    .center_y()
                    .flex_wrap()
                    .child(label(format!("مواعيد {}", query.year), theme))
                    .child(month)
            } else {
                row()
                    .gap(6.0)
                    .center_y()
                    .flex_wrap()
                    .child(period_arrows(
                        month,
                        watch,
                        theme,
                        query,
                        1,
                        "calendar-month",
                    ))
                    .child(compact_button(
                        "اليوم",
                        "calendar-today",
                        watch,
                        theme,
                        {
                            let today = feed.as_of;
                            move |w| {
                                Query {
                                    year: today.year,
                                    month: today.month,
                                    day: Some(today.day),
                                    ..query
                                }
                                .change(w)
                            }
                        },
                    ))
            };
            surface(theme).child(
                row()
                    .w_full()
                    .gap(8.0)
                    .center_y()
                    .flex_wrap()
                    .justify_between()
                    .child(period)
                    .child(kind),
            )
        }
        Mode::Upcoming => {
            let scope = SegmentedControl::new(
                &["بموعد محدّد", "دون موعد"],
                Some(usize::from(query.undated)),
            )
            .key("calendar-upcoming-scope")
            .fit()
            .on_pick(move |w, index, _| {
                Query {
                    undated: index == 1,
                    ..query
                }
                .change(w)
            })
            .build(theme);
            surface(theme).child(scope)
        }
    };
    let body = match query.mode {
        Mode::Month => month.as_ref().map_or_else(el, |month| {
            month_view(watch, query, month, feed, width, theme)
        }),
        Mode::Agenda => agenda_view(watch, feed, width, theme),
        _ => poster_grid(watch, feed, width, theme),
    };
    col()
        .key("calendar-page")
        .w_full()
        .gap(16.0)
        .child(header)
        .child(tools)
        .child(controls)
        .child(body)
        .children((query.mode != Mode::Month).then(|| status(watch, query, feed, theme)))
}

fn poster_grid(watch: &Watch, feed: &ReleasePage, width: f32, theme: &Kit) -> El {
    let columns = ((width / 190.0) as usize).clamp(2, 5);
    let mut body = col().w_full().gap(8.0);
    if feed.items.iter().all(|entry| entry.work.is_some()) {
        body = body.child(cards::grid_with(
            feed.items
                .iter()
                .filter_map(|entry| entry.work.as_ref().map(|work| Card::calendar(work, entry))),
            columns,
            width,
            Default::default(),
            watch,
            theme,
        ));
    } else {
        body = body.child(event_rows(watch, &feed.items, width, theme));
    }
    body
}

fn status(watch: &Watch, query: Query, feed: &ReleasePage, theme: &Kit) -> El {
    if feed.total == 0 {
        return muted("لا توجد مواعيد مسجّلة في هذه الفترة.", theme).key("calendar-empty");
    }
    let first = (feed.page - 1) * feed.page_size + 1;
    let last = first + feed.items.len() as u64 - 1;
    row()
        .w_full()
        .gap(8.0)
        .center_y()
        .justify_center()
        .flex_wrap()
        .children((feed.page > 1).then(|| {
            compact_button("السابق", "calendar-page-previous", watch, theme, {
                let page = feed.page - 1;
                move |w| w.load(Destination::Calendar(Query { page, ..query }))
            })
        }))
        .child(muted(
            format!("{first}–{last} من {} موعد", feed.total),
            theme,
        ))
        .children((last < feed.total && feed.page < 100_000).then(|| {
            compact_button("التالي", "calendar-page-next", watch, theme, {
                let page = feed.page + 1;
                move |w| w.load(Destination::Calendar(Query { page, ..query }))
            })
        }))
}

fn cover(watch: &Watch, entry: &Release, width: f32, theme: &Kit) -> El {
    let poster = entry
        .poster
        .or_else(|| entry.work.as_ref().and_then(|work| work.poster));
    let mut cover = el()
        .size(width, (width * 1.5).round())
        .radius(6.0)
        .fill(theme.c.layer_03)
        .a11y_hidden();
    if let Some(image) = artwork::cached(watch, poster.map(|poster| poster.id), 320) {
        cover = cover.pixels_fit(image.pixels(), SurfaceFit::Fill);
    }
    cover
}

fn event(watch: &Watch, entry: &Release, with_date: bool, theme: &Kit) -> El {
    let id = entry.id;
    let work = entry.work_id;
    let installment = entry.installment_id;
    let episode = (entry.kind == "episode").then_some(id);
    let episode_label = entry.episode_number.as_ref().map(|number| {
        entry.title.as_ref().map_or_else(
            || format!("الحلقة {number}"),
            |title| format!("الحلقة {number}: {title}"),
        )
    });
    row()
        .w_full()
        .min_w(0.0)
        .center_y()
        .gap(9.0)
        .padding(9.0)
        .key(format!("calendar-event-{id}"))
        .radius(theme.radius.lg)
        .fill(theme.c.layer_01)
        .border(1.0, theme.c.border_muted)
        .hover_fill(theme.c.layer_02)
        .role("button")
        .focusable(true)
        .label(entry.name())
        .disabled(watch.busy)
        .on_press(move |w: &mut Watch| {
            w.follow(Destination::Work(work));
            w.installment = Some(installment);
            w.episode = episode;
        })
        .child(cover(watch, entry, 47.0, theme))
        .child(
            col()
                .grow(1.0)
                .min_w(0.0)
                .gap(2.0)
                .child(
                    label(entry.name(), theme)
                        .font(theme.ty.body_medium)
                        .max_lines(2),
                )
                .children(
                    entry
                        .installment_title
                        .as_deref()
                        .filter(|title| *title != entry.name())
                        .map(|title| muted(title, theme).max_lines(1)),
                )
                .children(episode_label.map(|title| muted(title, theme).max_lines(2))),
        )
        .children(entry.release_date.filter(|_| with_date).map(|date| {
            col()
                .w(53.0)
                .items_center()
                .gap(2.0)
                .py(8.0)
                .radius(6.0)
                .fill(theme.c.layer_02)
                .child(label(date.day.to_string(), theme).font(theme.ty.body_medium))
                .child(muted(WEEKDAYS[date.weekday()], theme))
        }))
}

fn event_rows(watch: &Watch, entries: &[Release], width: f32, theme: &Kit) -> El {
    let columns = ((width / 330.0) as usize).clamp(1, 3);
    let item_width = cards::column_width(width, columns);
    col()
        .w_full()
        .gap(10.0)
        .children(entries.chunks(columns).map(|chunk| {
            row().gap(12.0).items_start().children(
                chunk
                    .iter()
                    .map(|entry| col().w(item_width).child(event(watch, entry, true, theme))),
            )
        }))
}

fn agenda_view(watch: &Watch, feed: &ReleasePage, width: f32, theme: &Kit) -> El {
    col()
        .key("calendar-agenda-body")
        .w_full()
        .gap(18.0)
        .children(
            feed.items
                .chunk_by(|a, b| {
                    a.release_date.map(|date| date.month) == b.release_date.map(|date| date.month)
                })
                .map(|entries| {
                    let title = entries[0].release_date.map_or_else(
                        || "دون موعد".to_string(),
                        |date| format!("{} {}", MONTHS[date.month as usize - 1], date.year),
                    );
                    col()
                        .w_full()
                        .gap(9.0)
                        .child(
                            label(title, theme)
                                .font(theme.ty.body_medium)
                                .role("heading"),
                        )
                        .child(el().w_full().h(1.0).fill(theme.c.border_muted))
                        .child(event_rows(watch, entries, width, theme))
                }),
        )
}

fn month_view(
    watch: &Watch,
    query: Query,
    month: &ReleasePage,
    feed: &ReleasePage,
    width: f32,
    theme: &Kit,
) -> El {
    let first = Date {
        year: query.year,
        month: query.month,
        day: 1,
    };
    let wide = width >= 850.0;
    let grid_width = if wide { width * 0.66 } else { width };
    let cell_width = ((grid_width - 6.0 * 4.0) / 7.0).max(1.0);
    let cell_height = if cell_width < 60.0 { 49.0 } else { 82.0 };
    let count = first.month_days() as usize;
    let start = first.weekday();
    let mut grid = col()
        .key("calendar-month-grid")
        .w(grid_width)
        .gap(4.0)
        .child(row().gap(4.0).children(WEEKDAYS.iter().map(|name| {
            col()
                .w(cell_width)
                .items_center()
                .child(muted(*name, theme).max_lines(1))
        })));
    for week in 0..(start + count).div_ceil(7) {
        grid = grid.child(row().gap(4.0).children((0..7).map(|weekday| {
            let slot = week * 7 + weekday;
            if !(start..start + count).contains(&slot) {
                return el().size(cell_width, cell_height);
            }
            let day = (slot - start + 1) as u32;
            let date = Date { day, ..first };
            let release = month.days.iter().find(|release| release.date == date);
            let selected = query.day == Some(day);
            let fill = if selected {
                theme.c.layer_03
            } else {
                theme.c.layer_01
            };
            col()
                .key(format!("calendar-day-{day}"))
                .size(cell_width, cell_height)
                .padding(4.0)
                .gap(2.0)
                .radius(theme.radius.md)
                .fill(fill)
                .hover_fill(theme.c.layer_02)
                .border(
                    1.0,
                    if date == month.as_of {
                        theme.c.border_base
                    } else {
                        theme.c.border_muted
                    },
                )
                .role("button")
                .focusable(true)
                .a11y_selected(selected)
                .disabled(watch.busy)
                .label(release.map_or_else(
                    || date.label(),
                    |release| format!("{}، {} موعد", date.label(), release.count),
                ))
                .on_press(move |w: &mut Watch| {
                    Query {
                        day: Some(day),
                        ..query
                    }
                    .change(w)
                })
                .child(
                    row()
                        .w_full()
                        .justify_between()
                        .gap(1.0)
                        .child(label(day.to_string(), theme))
                        .children(release.map(|release| muted(release.count.to_string(), theme))),
                )
                .children(
                    release
                        .and_then(|release| release.previews.first())
                        .or_else(|| {
                            month
                                .items
                                .iter()
                                .find(|entry| entry.release_date == Some(date))
                        })
                        .filter(|_| cell_width >= 60.0)
                        .map(|entry| {
                            row()
                                .center_y()
                                .gap(4.0)
                                .child(cover(watch, entry, 21.0, theme))
                                .child(muted(entry.name(), theme).max_lines(2).min_w(0.0).shrink())
                        }),
                )
        })));
    }
    let selected = Date {
        day: query.day.unwrap_or(1),
        ..first
    };
    let detail = surface(theme)
        .key("calendar-day-detail")
        .min_w(0.0)
        .padding(10.0)
        .child(
            label(selected.label(), theme)
                .font(theme.ty.body_medium)
                .role("heading"),
        )
        .children(
            feed.items
                .iter()
                .map(|entry| event(watch, entry, false, theme)),
        )
        .child(status(watch, query, feed, theme));
    let content = if wide {
        row()
            .w_full()
            .items_start()
            .gap(12.0)
            .child(grid)
            .child(detail.w(width - grid_width - 12.0))
    } else {
        col().w_full().gap(12.0).child(grid).child(detail)
    };
    col()
        .w_full()
        .gap(10.0)
        .child(
            row()
                .w_full()
                .justify_between()
                .center_y()
                .gap(5.0)
                .child(
                    label(
                        format!("{} {}", MONTHS[query.month as usize - 1], query.year),
                        theme,
                    )
                    .font(theme.ty.body_medium),
                )
                .child(muted(
                    format!("{} موعد · {} يوم إصدار", month.total, month.days.len()),
                    theme,
                )),
        )
        .child(content)
}

#[cfg(test)]
mod relative_date_tests {
    use super::{Date, relative_days};

    #[test]
    fn relative_release_dates_respect_leap_days_and_arabic_duals() {
        let leap_day = Date::parse("2024-02-29").unwrap().ordinal();
        let march = Date::parse("2024-03-01").unwrap().ordinal();
        assert_eq!(march - leap_day, 1);
        assert_eq!(relative_days(0), "اليوم");
        assert_eq!(relative_days(2), "منذ يومين");
        assert_eq!(relative_days(31), "منذ شهر");
        assert_eq!(relative_days(-14), "بعد أسبوعين");
        assert_eq!(relative_days(365), "منذ سنة");
    }
}
