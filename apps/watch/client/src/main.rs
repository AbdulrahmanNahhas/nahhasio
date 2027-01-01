mod artwork;
mod browse;
mod calendar;
mod cards;
mod catalog;
mod catalog_view;
mod connection;
mod discovery;
mod entry;
mod family;
mod home_data;
mod home_hero;
mod navigation;
mod playback;
mod settings;
mod sources;
mod view;
mod work_page;

use catalog::{Browse, Change, Destination, Page, ViewerState};
use connection::{CheckError, Server, ServerInfo, Session, settings_path};
use nahhas_ui::{FAMILIES, FONTS};
use navigation::Section;
use playback::Playback;
use rune::{AppSpec, Key, KeyEvent, Latest, TextEdit};
use rune_kit::shell::PaneState;
use sources::{Choices, Source, Target};
use uuid::Uuid;

enum Update {
    Restored(Option<(Server, Result<ServerInfo, CheckError>, Vec<entry::Account>)>),
    Found(Server, ServerInfo),
    Enrolled(Vec<entry::Account>),
    SignedIn(Session, Vec<entry::Account>),
    Page(Page),
    Sources(Choices),
    State(ViewerState),
    SignedOut,
    ConnectionChecked(ServerInfo, u128),
    PasswordChanged,
}

#[derive(Default)]
struct Watch {
    dark: Option<bool>,
    appearance_pending: bool,
    appearance_error: bool,
    appearance_result: Latest<Result<Option<bool>, CheckError>>,
    sidebar: PaneState,
    sidebar_peeking: bool,
    compact_layout: bool,
    zoom: Option<f32>,
    navigation_sheet: rune_kit::SheetState,
    card_preview: cards::Preview,
    hovered_card_art: Option<(String, rune::Live<f32>)>,
    artwork: Option<artwork::ArtworkCache>,
    hero: home_hero::Hero,
    home_scroll_y: f32,
    all_home_episodes: bool,
    home_shelves: Option<home_data::Shelves>,
    library_covers: Option<browse::Covers>,
    covers_result: Latest<browse::Covers>,
    home_shelves_result: Latest<home_data::Shelves>,
    directories: discovery::Directories,
    episode_search: TextEdit,
    episode_feed: discovery::EpisodeFeed,
    planet_search: TextEdit,
    planet_menus: discovery::PlanetMenus,
    calendar_menus: calendar::Menus,
    connection_options: bool,
    editing_server: bool,
    address: TextEdit,
    ca_path: TextEdit,
    email: TextEdit,
    password: TextEdit,
    entry_accounts: Vec<entry::Account>,
    enter_credentials: bool,
    password_form: settings::PasswordForm,
    settings_confirmation: Option<settings::Confirmation>,
    connection_ms: Option<u128>,
    search: TextEdit,
    browse_ui: browse::State,
    local_path: TextEdit,
    wake: Option<rune::Waker>,
    player: Option<Playback>,
    sources: Option<Choices>,
    pending_sources: Option<Target>,
    server: Option<Server>,
    server_info: Option<ServerInfo>,
    enrolled: bool,
    session: Option<Session>,
    destination: Option<Destination>,
    pending_destination: Option<Destination>,
    history: Vec<Visit>,
    catalog_position: f32,
    return_position: Option<(f32, Option<String>)>,
    selected_catalog_card: Option<String>,
    page: Option<Page>,
    installment: Option<Uuid>,
    episode: Option<Uuid>,
    work_ui: work_page::State,
    busy: bool,
    error: Option<CheckError>,
    result: Latest<Result<Update, CheckError>>,
}

struct Visit {
    destination: Destination,
    offset: f32,
    card: Option<String>,
}

impl Watch {
    fn zoom_factor(&self) -> f32 {
        self.zoom.unwrap_or(1.0)
    }

    fn set_zoom(&mut self, zoom: f32) {
        if zoom.is_finite() {
            self.zoom = Some(zoom.clamp(0.65, 1.75));
        }
    }

    fn zoom_key(&mut self, event: &KeyEvent) -> bool {
        if !(event.mods.cmd || event.mods.ctrl) || event.mods.alt {
            return false;
        }
        let key = match &event.key {
            Key::Text(key) => key.chars().next(),
            Key::Command(key) => Some(*key),
            _ => None,
        };
        let zoom = match key {
            Some('=' | '+') => self.zoom_factor() * 1.1,
            Some('-') => self.zoom_factor() / 1.1,
            Some('0') => 1.0,
            _ => return false,
        };
        self.set_zoom(zoom);
        true
    }

    fn set_appearance(&mut self, dark: Option<bool>) {
        if self.appearance_pending || (self.dark == dark && !self.appearance_error) {
            return;
        }
        self.dark = dark;
        self.appearance_pending = true;
        self.appearance_error = false;
        self.appearance_result.request((), move |()| {
            let mut prefs = rune::prefs::Prefs::open("nahhas-watch");
            match dark {
                Some(dark) => prefs.set("dark", &dark),
                None => prefs.remove("dark"),
            }
            .map_err(|_| CheckError::AppearanceStorage)?;
            Ok(dark)
        });
    }

    fn check_connection(&mut self) {
        let Some(server) = self.server.clone().filter(|_| !self.busy) else {
            return;
        };
        self.connection_ms = None;
        self.request(move || {
            let started = std::time::Instant::now();
            Ok(Update::ConnectionChecked(
                server.verify()?,
                started.elapsed().as_millis(),
            ))
        });
    }

    fn submit_password(&mut self) {
        let Some(session) = self.session.clone().filter(|_| !self.busy) else {
            return;
        };
        if !self.password_form.valid() {
            return;
        }
        let form = std::mem::take(&mut self.password_form);
        self.request(move || {
            session.change_password(&form.current.text, &form.replacement.text)?;
            Ok(Update::PasswordChanged)
        });
    }

    fn change(&mut self, action: Change) {
        if !self.busy
            && let Some(session) = self.session.clone()
        {
            self.request(move || action.apply(&session).map(Update::State));
        }
    }

    fn save_position(&mut self) {
        if let Some(player) = &self.player
            && let playback::Phase::Playing(s) = player.phase
            && let Some(target) = player.target
            && let Some(Page::Work(_, state)) = &self.page
            && let Some(unit) = state.unit(target)
            && let Some(action) = Change::progress(target, unit, s.position, s.duration)
        {
            self.player = None;
            self.change(action);
        }
    }

    fn choices(&mut self, target: Target, torrents: bool) {
        if !self.busy
            && let Some(session) = self.session.clone()
        {
            self.sources = None;
            self.request(move || target.choices(&session, torrents).map(Update::Sources));
        }
    }

    fn select_playback_source(&mut self, target: Target) {
        self.card_preview.close();
        if self.busy {
            return;
        }
        if matches!(&self.page, Some(Page::Work(detail, _)) if detail.work.id == target.work) {
            self.open_work_unit(target);
            self.preferred_sources(target);
        } else {
            self.follow(Destination::Work(target.work));
            self.open_work_unit(target);
            self.pending_sources = Some(target);
        }
    }

    fn preferred_sources(&mut self, target: Target) {
        if let Some(session) = self.session.clone() {
            self.sources = None;
            self.request(move || {
                let linked = target.choices(&session, false)?;
                if !linked.items.is_empty()
                    || matches!(
                        session.server.verify()?.capabilities.torrent_playback,
                        Some(false)
                    )
                {
                    return Ok(Update::Sources(linked));
                }
                target.choices(&session, true).map(Update::Sources)
            });
        }
    }

    fn play(&mut self, source: Source) {
        if self.player.is_none()
            && !self.busy
            && let Some(wake) = self.wake.clone()
        {
            let target = match source {
                Source::Local(_) => None,
                _ => self.sources.as_ref().map(|c| c.target),
            };
            self.sidebar_peeking = false;
            self.player = Some(Playback::start(source, self.session.clone(), wake, target));
        }
    }

    fn play_local(&mut self) {
        self.play(Source::Local(self.local_path.text.trim().into()));
    }

    fn close_player(&mut self) {
        self.player = None;
        if !self.enrolled && self.server.is_none() && self.address.text.is_empty() {
            self.restore();
        }
    }

    fn request(&mut self, work: impl FnOnce() -> Result<Update, CheckError> + Send + 'static) {
        self.busy = true;
        self.error = None;
        self.result.request((), move |()| work());
    }

    fn restore(&mut self) {
        if self.busy {
            return;
        }
        self.request(|| {
            let server = Server::load(&settings_path().ok_or(CheckError::Storage)?)?;
            Ok(Update::Restored(server.map(|server| {
                let info = server.verify();
                let accounts = entry::Account::for_library(&info);
                (server, info, accounts)
            })))
        });
    }

    fn check(&mut self) {
        if self.busy {
            return;
        }
        let address = self.address.text.trim().to_owned();
        let ca_path = if self.connection_options {
            self.ca_path.text.trim().to_owned()
        } else {
            String::new()
        };
        self.server = None;
        self.server_info = None;
        self.request(move || {
            let (server, info) = Server::discover(&address, &ca_path)?;
            Ok(Update::Found(server, info))
        });
    }

    fn enroll(&mut self) {
        let Some(server) = self.server.clone().filter(|_| !self.busy) else {
            return;
        };
        self.request(move || {
            let info = server.verify()?;
            server.save(&settings_path().ok_or(CheckError::Storage)?)?;
            Ok(Update::Enrolled(entry::Account::load(info.server_id)))
        });
    }

    fn change_server(&mut self) {
        if self.busy {
            return;
        }
        self.clear_server_for_edit();
    }

    fn clear_server_for_edit(&mut self) {
        self.editing_server |= self.enrolled;
        if self.enrolled {
            self.ca_path = TextEdit::default();
        }
        self.enrolled = false;
        self.server = None;
        self.server_info = None;
        self.password = TextEdit::default();
        self.email = TextEdit::default();
        self.enter_credentials = false;
        self.entry_accounts.clear();
        self.connection_options = !self.ca_path.text.is_empty();
        if !self.busy {
            self.error = None;
        }
    }

    fn recheck(&mut self) {
        let Some(server) = self.server.clone().filter(|_| !self.busy) else {
            return;
        };
        self.request(move || {
            let info = server.verify();
            let accounts = entry::Account::for_library(&info);
            Ok(Update::Restored(Some((server, info, accounts))))
        });
    }

    fn sign_in(&mut self) {
        let (Some(server), Some(info)) = (
            self.server.clone().filter(|_| self.enrolled && !self.busy),
            self.server_info.as_ref(),
        ) else {
            return;
        };
        let library = info.server_id;
        let email = self.email.text.trim().to_owned();
        let password = std::mem::take(&mut self.password.text);
        self.password = TextEdit::default();
        self.request(move || {
            let session = server.login(&email, &password)?;
            let accounts = entry::Account::remember(library, &session.user, email);
            Ok(Update::SignedIn(session, accounts))
        });
    }

    fn sign_out(&mut self) {
        if self.busy {
            return;
        }
        if let Some(session) = self.session.take() {
            self.clear_viewer();
            self.request(move || session.logout().map(|()| Update::SignedOut));
        }
    }

    fn switch_server(&mut self) {
        if self.busy {
            return;
        }
        self.sign_out();
        self.clear_server_for_edit();
    }

    fn clear_viewer(&mut self) {
        self.browse_ui.clear();
        self.enter_credentials = false;
        self.artwork = None;
        self.hero = home_hero::Hero::default();
        self.home_scroll_y = 0.0;
        self.all_home_episodes = false;
        self.home_shelves = None;
        self.library_covers = None;
        self.covers_result.cancel();
        self.home_shelves_result.cancel();
        self.work_ui.reset();
        self.card_preview.close();
        self.hovered_card_art = None;
        self.player = None;
        self.sources = None;
        self.pending_sources = None;
        self.page = None;
        self.destination = None;
        self.pending_destination = None;
        self.history.clear();
        self.catalog_position = 0.0;
        self.return_position = None;
        self.selected_catalog_card = None;
        self.sidebar_peeking = false;
        drop(self.navigation_sheet.close());
        self.search = TextEdit::default();
        self.episode_search = TextEdit::default();
        self.episode_feed.clear();
        self.planet_search = TextEdit::default();
        self.directories = discovery::Directories::default();
        self.installment = None;
        self.episode = None;
        self.password_form = settings::PasswordForm::default();
        self.settings_confirmation = None;
        self.connection_ms = None;
    }

    fn search(&mut self) {
        let query: String = self.search.text.trim().chars().take(200).collect();
        if query.is_empty() {
            self.load(Destination::Section(Section::Search));
            return;
        }
        let results = Destination::Search(Browse {
            query,
            number: 1,
            ..self
                .destination
                .as_ref()
                .and_then(Destination::results)
                .cloned()
                .unwrap_or_default()
        });
        if matches!(
            self.destination,
            Some(Destination::Browse(_) | Destination::Discover)
        ) {
            self.follow(results);
        } else {
            self.load(results);
        }
    }

    fn navigate(&mut self, destination: Destination) {
        if self.busy {
            return;
        }
        drop(self.navigation_sheet.close());
        self.sidebar_peeking = false;
        if matches!(destination, Destination::Work(_)) {
            self.follow(destination);
        } else {
            self.history.clear();
            self.load(destination);
        }
    }

    fn follow(&mut self, destination: Destination) {
        if self.busy {
            return;
        }
        if let Some(previous) = &self.destination {
            self.history.push(Visit {
                destination: previous.clone(),
                offset: self.catalog_position,
                card: self.selected_catalog_card.take(),
            });
        }
        if matches!(self.destination, Some(Destination::Home))
            && let Destination::Directory(kind, false) = &destination
        {
            self.directories.reset(*kind);
        }
        self.load(destination);
    }

    fn show_results(&mut self, results: Browse) {
        let destination = if matches!(self.destination, Some(Destination::Search(_))) {
            Destination::Search(results)
        } else {
            Destination::Browse(results)
        };
        self.load(destination);
    }

    fn back(&mut self) {
        if !self.busy && self.episode.is_some() {
            self.episode = None;
            self.sources = None;
            return;
        }
        if !self.busy
            && let Some(visit) = self.history.pop()
        {
            self.load(visit.destination);
            self.return_position = Some((visit.offset, visit.card));
        }
    }

    fn load(&mut self, destination: Destination) {
        let Some(session) = self.session.clone().filter(|_| !self.busy) else {
            return;
        };
        if matches!(&destination, Destination::Section(section) | Destination::Admin(section, _) if section.admin_only() && !session.user.is_admin)
        {
            return;
        }
        self.card_preview.close();
        self.return_position = None;
        self.selected_catalog_card = None;
        self.work_ui.reset();
        self.directories.close_menus();
        self.browse_ui.close();
        self.planet_menus = discovery::PlanetMenus::default();
        self.calendar_menus = calendar::Menus::default();
        self.episode_feed.clear();
        if let Destination::Episodes(query) = &destination
            && self.episode_search.text != query.text
        {
            self.episode_search = TextEdit::new(&query.text);
        }
        if let Some(browse) = destination.results() {
            if self.search.text.trim() != browse.query {
                self.search = TextEdit::new(&browse.query);
            }
        } else if matches!(
            destination,
            Destination::Section(Section::Search) | Destination::Discover
        ) {
            self.search = TextEdit::default();
        }
        self.sources = None;
        self.pending_sources = None;
        self.password_form = settings::PasswordForm::default();
        self.settings_confirmation = None;
        self.connection_ms = None;
        self.installment = None;
        self.episode = None;
        if let Destination::Section(section) = destination {
            self.error = None;
            self.destination = Some(Destination::Section(section));
            self.page = Some(Page::Section(section));
            return;
        }
        self.pending_destination = Some(destination.clone());
        self.request(move || destination.load(&session).map(Update::Page));
    }

    fn poll(&mut self, tx: &mut rune::Tx) -> bool {
        let mut updated = self.player.as_mut().is_some_and(Playback::poll);
        updated |= self.poll_work();
        updated |= self.poll_episodes(tx);
        updated |= self.poll_browse(tx);
        if matches!(self.destination, Some(Destination::Home)) {
            updated |= self.poll_hero(tx);
        }
        if let Some(shelves) = self.home_shelves_result.take() {
            self.home_shelves = Some(shelves);
            updated = true;
        }
        if let Some(covers) = self.covers_result.take() {
            self.library_covers = Some(covers);
            updated = true;
        }
        if let Some(result) = self.appearance_result.take() {
            self.appearance_pending = false;
            match result {
                Ok(dark) => self.dark = dark,
                Err(_) => self.appearance_error = true,
            }
            updated = true;
        }
        let Some(result) = self.result.take() else {
            return updated;
        };
        if let Some(destination) = self.pending_destination.take() {
            if result.is_ok()
                && let (Some(Destination::Episodes(previous)), Destination::Episodes(next)) =
                    (&self.destination, &destination)
                && previous != next
            {
                tx.scroll_to_y("page-viewport-episodes", 0.0);
            }
            if result.is_ok()
                && matches!(
                    (&self.destination, &destination),
                    (Some(Destination::Home), Destination::Episodes(_))
                        | (Some(Destination::Episodes(_)), Destination::Home)
                )
            {
                tx.unclipped_flights();
            }
            self.destination = Some(destination);
            if result.is_err() {
                self.page = None;
            } else {
                tx.animated();
            }
        }
        self.busy = false;
        match result {
            Ok(Update::Restored(Some((server, info, accounts)))) => {
                self.address = TextEdit::new(server.address());
                self.server = Some(server);
                self.enrolled = true;
                self.editing_server = false;
                self.entry_accounts = accounts;
                self.enter_credentials = false;
                self.server_info = None;
                match info {
                    Ok(info) => self.server_info = Some(info),
                    Err(error) => self.error = Some(error),
                }
            }
            Ok(Update::Found(server, info)) => {
                self.address = TextEdit::new(server.address());
                self.server = Some(server);
                self.server_info = Some(info);
            }
            Ok(Update::Enrolled(accounts)) => {
                self.enrolled = true;
                self.editing_server = false;
                self.entry_accounts = accounts;
            }
            Ok(Update::SignedIn(session, accounts)) => {
                self.entry_accounts = accounts;
                if let Some(wake) = &self.wake {
                    let variants = self
                        .server_info
                        .as_ref()
                        .is_some_and(|info| info.capabilities.artwork_variants == Some(true));
                    self.artwork = Some(artwork::ArtworkCache::new(wake.clone(), variants));
                }
                self.session = Some(session);
                self.load(Destination::Home);
            }
            Ok(Update::Page(page)) => {
                if let Page::Work(detail, _) = &page {
                    self.load_work_recommendations(detail.work.id);
                }
                if matches!(self.destination, Some(Destination::Home))
                    && self.home_shelves.is_none()
                    && let Some(session) = self.session.clone()
                {
                    self.home_shelves_result
                        .request(session, home_data::Shelves::load);
                }
                if matches!(page, Page::Discover(_))
                    && self.library_covers.is_none()
                    && !self.covers_result.is_busy()
                    && let Some(session) = self.session.clone()
                {
                    self.covers_result.request(session, browse::load_covers);
                }
                self.page = Some(page);
                if matches!(self.destination, Some(Destination::Home)) {
                    self.refresh_hero();
                }
                if let Some(target) = self.pending_sources.take() {
                    self.preferred_sources(target);
                }
            }
            Ok(Update::ConnectionChecked(info, elapsed)) => {
                self.server_info = Some(info);
                self.connection_ms = Some(elapsed);
            }
            Ok(Update::PasswordChanged) => {
                self.password_form.changed = true;
            }
            Ok(Update::Sources(choices)) => {
                self.sources = Some(choices);
                tx.scroll_into_view("watch-source-results");
            }
            Ok(Update::State(updated)) => {
                if let Some(Page::Work(work, state)) = &mut self.page
                    && work.work.id == updated.work_id
                {
                    *state = updated;
                } else if matches!(self.page, Some(Page::Home(_) | Page::Episodes(_)))
                    && let Some(destination) = self.destination.clone()
                {
                    self.load(destination);
                }
            }
            Ok(Update::Restored(None) | Update::SignedOut) => {}
            Err(error) => {
                if matches!(
                    error,
                    CheckError::SessionExpired | CheckError::IdentityChanged
                ) && self.session.is_some()
                {
                    self.session = None;
                    self.clear_viewer();
                }
                if error == CheckError::IdentityChanged {
                    self.server_info = None;
                }
                self.error = Some(error);
            }
        }
        true
    }
}

fn main() {
    rune::run(AppSpec::<Watch> {
        min_size: Some((330.0, 360.0)),
        fonts: FONTS,
        families: FAMILIES,
        scenes: &[
            ("arabic-dark", |watch| watch.dark = Some(true)),
            ("arabic-light", |watch| watch.dark = Some(false)),
        ],
        setup: Some(|watch, waker| {
            watch.sidebar = PaneState::new(248.0)
                .range(216.0, 320.0)
                .auto_collapse(false);
            watch.sidebar.set_open(false);
            watch.wake = Some(waker.clone());
            watch.appearance_result.set_waker(waker.clone());
            watch.home_shelves_result.set_waker(waker.clone());
            watch.covers_result.set_waker(waker.clone());
            watch.episode_feed.set_waker(waker.clone());
            watch.browse_ui.set_waker(waker.clone());
            watch.work_ui.set_waker(waker.clone());
            watch.result.set_waker(waker);
            if watch.dark.is_none() {
                watch.appearance_pending = true;
                watch.appearance_result.request((), |()| {
                    Ok(rune::prefs::Prefs::open("nahhas-watch").get("dark"))
                });
            }
            if let Some(path) = std::env::var_os("NAHHAS_WATCH_FILE") {
                watch.play(Source::Local(path.into()));
            } else {
                watch.restore();
            }
        }),
        poll: Some(|watch, _, tx| watch.poll(tx)),
        on_key: Some(|watch, event, tx| {
            use rune::{Key, MediaKey};
            use watch_mpv::Command;
            let Some(player) = &watch.player else {
                if watch.session.is_some()
                    && (event.mods.cmd || event.mods.ctrl)
                    && !event.mods.alt
                    && !event.mods.shift
                    && (event.is_command('k')
                        || matches!(&event.key, Key::Text(key) if key.eq_ignore_ascii_case("k")))
                {
                    watch.follow(Destination::Section(Section::Search));
                    tx.focus("catalog-search", true);
                    return true;
                }
                if event.key == Key::Escape && watch.sidebar_peeking {
                    watch.sidebar_peeking = false;
                    return true;
                }
                if watch.session.is_some()
                    && (event.mods.cmd || event.mods.ctrl)
                    && !event.mods.alt
                    && !event.mods.shift
                    && (event.is_command('b')
                        || matches!(&event.key, Key::Text(key) if key.eq_ignore_ascii_case("b")))
                {
                    navigation::toggle_navigation(watch, watch.compact_layout);
                    return true;
                }
                return watch.zoom_key(event);
            };
            match &event.key {
                Key::Text(t) if t == " " => player.send(Command::Pause),
                Key::Media(MediaKey::PlayPause) => player.send(Command::Pause),
                Key::Right => player.send(Command::Forward),
                Key::Left => player.send(Command::Back),
                Key::Text(t) if t == "m" => player.send(Command::Mute),
                Key::Escape => tx.set_full_screen(false),
                _ => return false,
            }
            true
        }),
        ..AppSpec::new("Nahhas Watch", (900.0, 620.0), Watch::default, view::render)
    });
}
