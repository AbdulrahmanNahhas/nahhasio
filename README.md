<div align="center">

<img src="assets/brand/nahhasio-512.png" alt="Nahhasio app icon" width="144" />

# Nahhasio

**An Arabic-first media library for Linux, built for my family.**

Catalog Arabic dubs, keep a watch history for each account, and play videos from your own collection.

[![Linux Flatpak](https://img.shields.io/badge/Linux-Flatpak-3158A6?style=for-the-badge&logo=linux&logoColor=white)](#installation)
![Alpha](https://img.shields.io/badge/Status-Alpha-C17A37?style=for-the-badge)
[![MIT License](https://img.shields.io/badge/License-MIT-287B62?style=for-the-badge)](LICENSE)

[![Rust](https://img.shields.io/badge/Core-Rust-A94E39?style=for-the-badge&logo=rust&logoColor=white)](#built-with)
[![Compose](https://img.shields.io/badge/Desktop-Compose-5267A5?style=for-the-badge)](#built-with)
[![libmpv](https://img.shields.io/badge/Playback-libmpv-78468B?style=for-the-badge)](#built-with)
[![PostgreSQL](https://img.shields.io/badge/Catalog-PostgreSQL-336791?style=for-the-badge&logo=postgresql&logoColor=white)](#built-with)

[About](#about-the-project) · [Highlights](#highlights) · [Installation](#installation) · [Development](#build-from-source) · [Docs](docs/README.md)

</div>

---

## About the project

I started Nahhasio to organize the films and series my family watches and to keep track of the
Arabic dubs we grew up with. It’s a personal project shaped by how we use it at home. I relied
heavily on LLMs while building it, including **Claude Opus 5** and **GPT 6 Sol**, to write and revise code.

> [!IMPORTANT]
> **The Nahhasio project hosts no films, series, or streams.**
> The project shares the software. Each household supplies its own catalog and videos. A
> self-hosted Nahhasio server can serve video files from that household’s collection.

## Built with

Compose and libmpv on Linux, Rust/Axum on the server, and PostgreSQL for catalog data.

## Highlights

- **Arabic-first catalog.** Search Arabic and English titles and aliases in a right-to-left interface. Keep dubbing credits, seasons, episode details, artwork, and editorial notes together.
- **Four ways to browse.** Switch between posters, banners, logos, and a table. Each view remembers its own display settings.
- **Watch tracking for each account.** Resume where you left off, mark episodes or whole works as watched, and discuss titles with spoiler tags.
- **Native playback.** Play server or device files in mpv and switch between available audio and subtitle tracks.
- **Offline access.** Save catalog entries and artwork to browse offline, or download the actual video files for offline playback.
- **Administration.** Use Compose Artwork Studio for contextual artwork and the authorized Rust API/CLI for catalog and operational work. A separate UI SDK dashboard is future work.

---

## Installation

See the [development guide](docs/development/getting-started.md#runbuild) to run Compose now.
The latest published Linux build is [0.5.0 on the alpha channel](https://github.com/AbdulrahmanNahhas/nahhasio/releases/tag/nahhasio-v0.5.0).
See [Flatpak installation](packaging/flatpak/README.md) and [server deployment and recovery](docs/operations/deployment.md).
For work in development, see the [roadmap](docs/project/roadmap.md).

## Build from source

From the project development shell, in separate terminals:

```sh
nahhas-watch server
nahhas-watch
```

The guarded local stack starts an empty catalog on first run. Demo accounts `admin@demo.local`
and `friend@demo.local` initially use `demo12345`. See the [Compose client guide](apps/watch/compose/README.md).

## Feedback

If you try Nahhasio and hit a bug, share the version, your Linux distribution, and the steps to reproduce it. Arabic wording and right-to-left layout feedback are especially welcome. [Open an issue](https://github.com/AbdulrahmanNahhas/nahhasio/issues)

## License

The source code is released under the MIT License. Each installation supplies its own catalog and videos. [Read the license](LICENSE)
