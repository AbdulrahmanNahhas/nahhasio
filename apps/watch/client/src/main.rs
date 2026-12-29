mod catalog;
mod connection;
mod playback;
mod sources;
mod view;

use catalog::{Browse, Change, Destination, Page, ViewerState};
use connection::{CheckError, Server, ServerInfo, Session, settings_path};
use nahhas_ui::{FAMILIES, FONTS};
use playback::Playback;
use rune::{AppSpec, Latest, TextEdit};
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
}

#[derive(Default)]
struct Watch {
    dark: Option<bool>,
    address: TextEdit,
    ca_path: TextEdit,
    email: TextEdit,
    password: TextEdit,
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
        let ca_path = self.ca_path.text.trim().to_owned();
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
        self.enrolled = false;
        self.server = None;
        self.server_info = None;
        self.password = TextEdit::default();
        self.email = TextEdit::default();
        self.error = None;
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
        let Some(server) = self.server.clone().filter(|_| self.enrolled && !self.busy) else {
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

    fn clear_viewer(&mut self) {
        self.player = None;
        self.sources = None;
        self.page = None;
        self.destination = None;
        self.history.clear();
        self.search = TextEdit::default();
        self.installment = None;
        self.episode = None;
    }

    fn search(&mut self) {
        let query = self.search.text.trim().chars().take(200).collect();
        let shelf = match &self.destination {
            Some(Destination::Browse(current)) => current.shelf,
            _ => Default::default(),
        };
        self.navigate(Destination::Browse(Browse {
            query,
            shelf,
            number: 1,
        }));
    }

    fn navigate(&mut self, destination: Destination) {
        if self.busy {
            return;
        }
        if matches!(destination, Destination::Work(_)) {
            if let Some(previous) = &self.destination {
                self.history.push(previous.clone());
            }
        } else {
            self.history.clear();
        }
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
        self.destination = Some(destination.clone());
        if let Destination::Browse(browse) = &destination {
            self.search = TextEdit::new(&browse.query);
        }
        self.sources = None;
        self.page = None;
        self.installment = None;
        self.episode = None;
        self.request(move || destination.load(&session).map(Update::Page));
    }

    fn poll(&mut self) -> bool {
        let updated = self.player.as_mut().is_some_and(Playback::poll);
        let Some(result) = self.result.take() else {
            return updated;
        };
        self.busy = false;
        match result {
            Ok(Update::Restored(Some((server, info)))) => {
                self.address = TextEdit::new(server.address());
                self.server = Some(server);
                self.enrolled = true;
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
            Ok(Update::Enrolled) => self.enrolled = true,
            Ok(Update::SignedIn(session)) => {
                self.session = Some(session);
                self.load(Destination::Home);
            }
            Ok(Update::Page(page)) => self.page = Some(page),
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
                if error == CheckError::SessionExpired {
                    self.session = None;
                    self.clear_viewer();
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
        scenes: &[("arabic-dark", |watch| watch.dark = Some(true))],
        setup: Some(|watch, waker| {
            watch.wake = Some(waker.clone());
            watch.result.set_waker(waker);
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
