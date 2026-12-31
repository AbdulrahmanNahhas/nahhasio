mod artwork;
mod cards;
mod catalog;
mod catalog_view;
mod connection;
mod entry;
mod navigation;
mod playback;
mod settings;
mod sources;
mod view;

use catalog::{Browse, Change, Destination, Page, ViewerState};
use connection::{CheckError, Server, ServerInfo, Session, settings_path};
use nahhas_ui::{FAMILIES, FONTS};
use navigation::Section;
use playback::Playback;
use rune::{AppSpec, Latest, TextEdit};
use rune_kit::shell::PaneState;
use sources::{Choices, Source, Target};
use uuid::Uuid;

enum Update {
    Restored(Option<(Server, Result<ServerInfo, CheckError>)>),
    Found(Server, ServerInfo),
    Enrolled,
    SignedIn(Session),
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
    navigation_sheet: rune_kit::SheetState,
    card_preview: cards::Preview,
    artwork: Option<artwork::ArtworkCache>,
    directory_page: usize,
    connection_options: bool,
    editing_server: bool,
    address: TextEdit,
    ca_path: TextEdit,
    email: TextEdit,
    password: TextEdit,
    password_form: settings::PasswordForm,
    settings_confirmation: Option<settings::Confirmation>,
    connection_ms: Option<u128>,
    search: TextEdit,
    local_path: TextEdit,
    wake: Option<rune::Waker>,
    player: Option<Playback>,
    sources: Option<Choices>,
    server: Option<Server>,
    server_info: Option<ServerInfo>,
    enrolled: bool,
    session: Option<Session>,
    destination: Option<Destination>,
    history: Vec<Destination>,
    page: Option<Page>,
    installment: Option<Uuid>,
    episode: Option<Uuid>,
    busy: bool,
    error: Option<CheckError>,
    result: Latest<Result<Update, CheckError>>,
}

impl Watch {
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
                (server, info)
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
            server.verify()?;
            server.save(&settings_path().ok_or(CheckError::Storage)?)?;
            Ok(Update::Enrolled)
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
            Ok(Update::Restored(Some((server, info))))
        });
    }

    fn sign_in(&mut self) {
        let Some(server) = self
            .server
            .clone()
            .filter(|_| self.enrolled && self.server_info.is_some() && !self.busy)
        else {
            return;
        };
        let email = self.email.text.trim().to_owned();
        let password = std::mem::take(&mut self.password.text);
        self.password = TextEdit::default();
        self.request(move || server.login(&email, &password).map(Update::SignedIn));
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
        self.artwork = None;
        self.card_preview.close();
        self.player = None;
        self.sources = None;
        self.page = None;
        self.destination = None;
        self.history.clear();
        self.sidebar_peeking = false;
        drop(self.navigation_sheet.close());
        self.search = TextEdit::default();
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
        let filters = self.destination.as_ref().and_then(Destination::results);
        let results = Destination::Search(Browse {
            query,
            shelf: filters.map_or_default(|browse| browse.shelf),
            entity: filters.and_then(|browse| browse.entity.clone()),
            number: 1,
        });
        if matches!(self.destination, Some(Destination::Browse(_))) {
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
            self.history.push(previous.clone());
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
        if !self.busy
            && let Some(destination) = self.history.pop()
        {
            self.load(destination);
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
        self.destination = Some(destination.clone());
        self.card_preview.close();
        self.directory_page = 0;
        if let Some(browse) = destination.results() {
            self.search = TextEdit::new(&browse.query);
        } else if matches!(destination, Destination::Section(Section::Search)) {
            self.search = TextEdit::default();
        }
        self.sources = None;
        self.password_form = settings::PasswordForm::default();
        self.settings_confirmation = None;
        self.connection_ms = None;
        self.page = None;
        self.installment = None;
        self.episode = None;
        if let Destination::Section(section) = destination {
            self.error = None;
            self.page = Some(Page::Section(section));
            return;
        }
        self.request(move || destination.load(&session).map(Update::Page));
    }

    fn poll(&mut self) -> bool {
        let mut updated = self.player.as_mut().is_some_and(Playback::poll);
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
        self.busy = false;
        match result {
            Ok(Update::Restored(Some((server, info)))) => {
                self.address = TextEdit::new(server.address());
                self.server = Some(server);
                self.enrolled = true;
                self.editing_server = false;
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
            Ok(Update::Enrolled) => {
                self.enrolled = true;
                self.editing_server = false;
            }
            Ok(Update::SignedIn(session)) => {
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
            Ok(Update::Page(page)) => self.page = Some(page),
            Ok(Update::ConnectionChecked(info, elapsed)) => {
                self.server_info = Some(info);
                self.connection_ms = Some(elapsed);
            }
            Ok(Update::PasswordChanged) => {
                self.password_form.changed = true;
            }
            Ok(Update::Sources(choices)) => self.sources = Some(choices),
            Ok(Update::State(updated)) => {
                if let Some(Page::Work(work, state)) = &mut self.page
                    && work.work.id == updated.work_id
                {
                    *state = updated;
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
        poll: Some(|watch, _, _| watch.poll()),
        on_key: Some(|watch, event, tx| {
            use rune::{Key, MediaKey};
            use watch_mpv::Command;
            let Some(player) = &watch.player else {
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
                return false;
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
