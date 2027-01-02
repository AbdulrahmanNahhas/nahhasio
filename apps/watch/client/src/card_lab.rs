//! Production components shown with controlled sample metadata and optional catalog artwork.

use nahhas_ui::{heading, label, muted};
use rune::{El, col, row};
use rune_kit::Kit;
use serde_json::{Value, json};
use uuid::Uuid;

use crate::{
    Watch,
    browse::{Appearance, Art},
    cards::{
        Card, Display,
        episode::{self, EpisodeCard, Options},
    },
    catalog::{
        Artwork, Assignment, Browse, CatalogEntry, CatalogProgress, Entity, EntityKind, Episode,
        Upcoming, Viewing, WorkSummary,
    },
    connection::{CheckError, Session},
    home_data::Planet,
};

pub struct Examples {
    entry: CatalogEntry,
    viewing: Viewing,
    movie: Viewing,
    fallback: Viewing,
    no_art: Viewing,
    episode: Episode,
    poster: Option<Artwork>,
}

impl Examples {
    pub fn load(session: &Session) -> Result<Box<Self>, CheckError> {
        let mut browse = Browse {
            number: 1,
            ..Browse::default()
        };
        browse.options.installments = Some(true);
        let catalog = browse.load_with_installment_banners(session, 24)?;
        let artwork = catalog.items.iter().map(|entry| &entry.work);
        let poster = artwork.clone().find_map(|work| work.poster);
        let banner = catalog
            .items
            .iter()
            .find_map(|entry| entry.installment.as_ref()?.banner)
            .or_else(|| artwork.clone().find_map(|work| work.banner))
            .or(poster);
        let logo = artwork.clone().find_map(|work| work.logo);
        let work = || sample_work(poster, banner, logo);
        let episode = Episode {
            id: Uuid::from_u128(3),
            number: "3".into(),
            title: Some("رسالة من المحطة".into()),
            summary: "يعود الفريق إلى المحطة القديمة بعد العثور على إشارة غامضة. يحاول الجميع معرفة مصدرها قبل حلول الليل.".into(),
            runtime_minutes: Some(24),
            release_date: Some("2025-12-12".into()),
            artwork: banner.into_iter().map(|art| Assignment {
                id: art.id, role: "still".into(), is_primary: true,
            }).collect(),
        };
        let viewing = Viewing {
            work: work()?,
            installment_id: Uuid::from_u128(2),
            installment_title: "الموسم الأول".into(),
            installment_kind: Some("season".into()),
            episode_id: Some(episode.id),
            episode_number: Some(episode.number.clone()),
            episode_title: episode.title.clone(),
            artwork: banner,
            release_date: episode.release_date.clone(),
            position_seconds: 600,
            duration_seconds: None,
            runtime_minutes: episode.runtime_minutes,
            is_played: false,
            has_linked_file: Some(true),
            is_released: Some(true),
        };
        let movie = Viewing {
            work: work()?,
            installment_id: Uuid::from_u128(4),
            installment_title: "أفق بعيد".into(),
            installment_kind: Some("movie".into()),
            episode_id: None,
            episode_number: None,
            episode_title: None,
            artwork: poster,
            release_date: viewing.release_date.clone(),
            position_seconds: 0,
            duration_seconds: None,
            runtime_minutes: Some(102),
            is_played: true,
            has_linked_file: Some(true),
            is_released: Some(true),
        };
        let fallback = Viewing {
            episode_title: None,
            is_played: true,
            ..sample_episode(&viewing, sample_work(poster, banner, None)?)
        };
        let no_art = Viewing {
            artwork: None,
            release_date: None,
            duration_seconds: None,
            runtime_minutes: None,
            ..sample_episode(&viewing, sample_work(None, None, None)?)
        };
        Ok(Box::new(Self {
            entry: CatalogEntry {
                work: work()?,
                watch_state: Some("in-progress".into()),
                installment: Some(Upcoming {
                    id: viewing.installment_id,
                    title: viewing.installment_title.clone(),
                    kind: viewing.installment_kind.clone(),
                    release_date: viewing.release_date.clone(),
                    runtime_minutes: None,
                    episode_count: Some(8),
                    poster,
                    banner,
                    score: None,
                }),
                group_key: None,
                status: Some("completed".into()),
                watch_progress: Some(CatalogProgress {
                    released_units: 8,
                    watched_released_units: 3,
                }),
            },
            viewing,
            movie,
            fallback,
            no_art,
            episode,
            poster,
        }))
    }
}

fn sample_episode(source: &Viewing, work: WorkSummary) -> Viewing {
    Viewing {
        work,
        installment_id: source.installment_id,
        installment_title: source.installment_title.clone(),
        installment_kind: source.installment_kind.clone(),
        episode_id: source.episode_id,
        episode_number: source.episode_number.clone(),
        episode_title: source.episode_title.clone(),
        artwork: source.artwork,
        release_date: source.release_date.clone(),
        position_seconds: 0,
        duration_seconds: source.duration_seconds,
        runtime_minutes: source.runtime_minutes,
        is_played: false,
        has_linked_file: Some(false),
        is_released: Some(true),
    }
}

fn sample_work(
    poster: Option<Artwork>,
    banner: Option<Artwork>,
    logo: Option<Artwork>,
) -> Result<WorkSummary, CheckError> {
    let image = |art: Option<Artwork>| {
        art.map_or(Value::Null, |art| {
            json!({
                "id": art.id, "width": art.width, "height": art.height,
            })
        })
    };
    serde_json::from_value(json!({
        "id": Uuid::from_u128(1), "canonicalTitle": "Distant Horizon", "titleAr": "أفق بعيد",
        "releaseYear": 2025, "format": "animated", "releaseStatus": "completed",
        "poster": image(poster), "banner": image(banner), "logo": image(logo), "score": {"rating": 8.9},
    })).map_err(|_| CheckError::InvalidResponse)
}

pub fn view(watch: &Watch, examples: &Examples, width: f32, theme: &Kit) -> El {
    let size = width.min(176.0);
    col()
        .key("card-lab-page")
        .w_full()
        .gap(24.0)
        .child(heading("مختبر البطاقات", theme))
        .child(episode_examples(watch, examples, width, theme))
        .child(
            sample_row().children(
                [
                    ("work", "عمل كامل", &examples.entry.work),
                    ("work-fallback", "عمل بلا صورة", &examples.no_art.work),
                ]
                .map(|(key, caption, work)| {
                    sample(caption, size, theme).child(Card::work(work, None).sample(key).tile(
                        watch,
                        size,
                        Display::default(),
                        theme,
                    ))
                }),
            ),
        )
        .child(examples_section(
            watch,
            &examples.entry,
            "الأعمال والإصدارات",
            width,
            theme,
        ))
        .child(directory_examples(watch, examples, width, theme))
}

fn episode_examples(watch: &Watch, examples: &Examples, width: f32, theme: &Kit) -> El {
    let sample_width = width.min(256.0);
    let portrait_width = width.min(154.0);
    let minimal = Options {
        title: false,
        metadata: false,
        work_logo: false,
        duration: false,
        watched: false,
        progress: false,
        menu: false,
        quick_play: false,
    };
    let target = examples.viewing.target();
    let examples = [
        (
            "feed",
            "الحلقات · الرئيسية ودليل الحلقات",
            EpisodeCard::viewing("lab", &examples.viewing),
            sample_width,
            Options::FEED,
        ),
        (
            "continue",
            "متابعة المشاهدة · تشغيل سريع وتقدّم",
            EpisodeCard::viewing("lab", &examples.viewing),
            sample_width,
            Options::WITH_QUICK_PLAY,
        ),
        (
            "work-episode",
            "داخل العمل · وصف من سطرين",
            EpisodeCard::work(&examples.episode, target, None),
            sample_width,
            Options::WORK,
        ),
        (
            "fallback-poster",
            "ملصق بدل الشعار · عنوان بديل ومشاهَدة مكتملة",
            EpisodeCard::viewing("lab", &examples.fallback),
            sample_width,
            Options::FEED,
        ),
        (
            "fallback-art",
            "بلا صور أو تاريخ أو مدة",
            EpisodeCard::viewing("lab", &examples.no_art),
            sample_width,
            Options::FEED,
        ),
        (
            "minimal",
            "الصورة فقط",
            EpisodeCard::viewing("lab", &examples.viewing),
            sample_width,
            minimal,
        ),
        (
            "movie",
            "فيلم · المدة ظاهرة",
            EpisodeCard::viewing("lab", &examples.movie),
            portrait_width,
            Options::MOVIES,
        ),
        (
            "movie-no-duration",
            "فيلم · المدة مخفية",
            EpisodeCard::viewing("lab", &examples.movie),
            portrait_width,
            Options {
                duration: false,
                ..Options::MOVIES
            },
        ),
    ];
    col()
        .key("card-lab-episodes")
        .gap(10.0)
        .child(heading("الحلقات والأفلام", theme))
        .child(
            sample_row().children(examples.into_iter().map(
                |(key, caption, card, size, options)| {
                    sample(caption, size, theme)
                        .child(card.sample(key).tile(watch, size, options, theme))
                },
            )),
        )
}

fn directory_examples(watch: &Watch, examples: &Examples, width: f32, theme: &Kit) -> El {
    let size = width.min(166.0);
    let cases = [
        (EntityKind::Person, "صانع · صورة", examples.poster, None),
        (EntityKind::Person, "صانع · حرف بديل", None, None),
        (EntityKind::Studio, "استوديو · مربّع", examples.poster, None),
        (
            EntityKind::Studio,
            "استوديو · لافتة",
            examples.poster,
            Some(episode::LANDSCAPE),
        ),
        (EntityKind::Studio, "استوديو · بلا شعار", None, None),
    ];
    let tiles = cases
        .into_iter()
        .enumerate()
        .map(|(index, (kind, caption, art, aspect_ratio))| {
            let entry = Entity {
                id: Uuid::from_u128(index as u128 + 10),
                label: caption.into(),
                count: 3,
                artwork_id: art.map(|art| art.id),
                search_terms: vec![],
                roles: vec![],
                languages: vec![],
            };
            sample(caption, size, theme).child(
                Card::directory_entity(kind, &entry, false)
                    .sample("lab")
                    .tile(
                        watch,
                        size,
                        Display {
                            aspect_ratio,
                            ..Display::default()
                        },
                        theme,
                    ),
            )
        });
    let planets = [("كوكب · صورة", examples.poster), ("كوكب · رمز وتدرّج", None)];
    let planets = planets
        .into_iter()
        .enumerate()
        .map(|(index, (caption, art))| {
            let planet = Planet {
                slug: format!("sample-{index}"),
                name_ar: "عالم المدار".into(),
                name_en: None,
                description: None,
                icon: "🪐".into(),
                primary_color: "#5969b8".into(),
                secondary_color: "#372667".into(),
                count: 3,
                artwork_id: art.map(|art| art.id),
            };
            sample(caption, size, theme).child(Card::planet(&planet).sample("lab").tile(
                watch,
                size,
                Display::default(),
                theme,
            ))
        });
    col()
        .gap(10.0)
        .child(heading("الصنّاع والاستوديوهات والكواكب", theme))
        .child(sample_row().children(tiles.chain(planets)))
}

fn sample_row() -> El {
    row().w_full().gap(14.0).items_start().flex_wrap()
}

fn sample(caption: &str, width: f32, theme: &Kit) -> El {
    col().w(width).gap(6.0).child(muted(caption, theme))
}

fn examples_section(
    watch: &Watch,
    entry: &CatalogEntry,
    title: &str,
    width: f32,
    theme: &Kit,
) -> El {
    col()
        .w_full()
        .gap(14.0)
        .child(heading(title, theme))
        .children(
            [
                ("poster", "الملصق", Art::Poster),
                ("banner", "اللافتة", Art::Banner),
                ("logo", "الشعار", Art::Logo),
                ("table", "الجدول", Art::Table),
            ]
            .into_iter()
            .map(|(key, title, art)| {
                let variants = [
                    (
                        "all",
                        "كل الخيارات",
                        Appearance {
                            art,
                            titles: true,
                            metadata: true,
                            release: true,
                            ..Default::default()
                        },
                    ),
                    (
                        "minimal",
                        "بلا إضافات",
                        Appearance {
                            art,
                            hide_score: true,
                            hide_watch: true,
                            ..Default::default()
                        },
                    ),
                    (
                        "compact",
                        "صغيرة · بلا تقييم",
                        Appearance {
                            art,
                            small: true,
                            titles: true,
                            metadata: true,
                            hide_score: true,
                            ..Default::default()
                        },
                    ),
                ];
                let samples = variants.into_iter().map(|(variant, caption, options)| {
                    let group = format!("lab-{key}-{variant}");
                    let card =
                        Card::browse(entry, art, options.release, Some(&group)).sample("lab");
                    let tile_width = match (art, options.small) {
                        (Art::Poster, false) => 176.0,
                        (Art::Poster, true) => 128.0,
                        (_, false) => 260.0,
                        (_, true) => 190.0,
                    };
                    let tile_width = width.min(tile_width);
                    let sample = col().w(tile_width).gap(6.0).child(muted(caption, theme));
                    if art == Art::Table {
                        sample.child(card.browse_row(watch, options.cards(), theme))
                    } else {
                        sample.child(card.tile(watch, tile_width, options.cards(), theme))
                    }
                });
                col().gap(6.0).child(label(title, theme)).child(
                    row()
                        .w_full()
                        .gap(14.0)
                        .items_start()
                        .flex_wrap()
                        .children(samples),
                )
            }),
        )
}
