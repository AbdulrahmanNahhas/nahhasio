use nahhas_ui::{icons, label};
use rune::{
    Color, Curve, Easing, El, Image, Key, SurfaceFit, TextStyle, Transition, Tx, col, el, row,
};
use rune_kit::{Button, ButtonVariant, ControlSize, IconButton, IconButtonVariant, Kit};
use uuid::Uuid;

use crate::{
    Watch, artwork,
    catalog::{Destination, Page, Viewing, WorkSummary},
};

const HERO_ART_WIDTH: u32 = 1280;
const LOGO_WIDTH: u32 = 640;
const FADE: Curve = Curve::Tween {
    duration: 0.20,
    easing: Easing::EASE_OUT,
};

#[derive(Default)]
pub struct Hero {
    current: Option<Slide>,
    pending: Option<Slide>,
    neighbors: [Option<Slide>; 2],
}

struct Slide {
    index: usize,
    work: Uuid,
    image: Option<Image>,
    fallback: Option<Uuid>,
    using_banner: bool,
    logo: Option<Image>,
    logo_ready: bool,
}

impl Slide {
    fn load(watch: &Watch, index: usize, work: &WorkSummary, prefetch: bool) -> Self {
        let banner = work.banner.map(|art| art.id);
        let image = artwork::cached(
            watch,
            banner.or_else(|| work.poster.map(|art| art.id)),
            HERO_ART_WIDTH,
        );
        if let Some(image) = &image {
            image.warm();
        }
        Self {
            index,
            work: work.id,
            image,
            fallback: work
                .poster
                .map(|art| art.id)
                .filter(|id| Some(*id) != banner),
            using_banner: banner.is_some(),
            logo: if prefetch {
                None
            } else {
                artwork::cached(watch, work.logo.map(|art| art.id), LOGO_WIDTH)
            },
            logo_ready: false,
        }
    }

    fn poll(&mut self, watch: &Watch) {
        if self.using_banner
            && let Some(image) = &self.image
            && image.error().is_some()
        {
            self.using_banner = false;
            self.image = artwork::cached(watch, self.fallback.take(), 640);
            if let Some(image) = &self.image {
                image.warm();
            }
        }
        self.logo_ready = self.logo.as_ref().is_some_and(|logo| logo.size().is_some());
    }

    fn resolved(&self) -> bool {
        self.image.as_ref().is_none_or(Image::is_ready)
    }
}

impl Watch {
    pub(super) fn refresh_hero(&mut self) {
        let Some(Page::Home(feed)) = &self.page else {
            return;
        };
        let Some(first) = feed.featured.first() else {
            self.hero = Hero::default();
            return;
        };
        let retained = self
            .hero
            .current
            .as_ref()
            .and_then(|slide| {
                feed.featured
                    .get(slide.index)
                    .map(|work| work.id == slide.work)
            })
            .unwrap_or(false);
        if !retained {
            self.hero = Hero {
                pending: Some(Slide::load(self, 0, first, false)),
                ..Hero::default()
            };
        }
    }

    fn choose_hero(&mut self, index: usize) {
        let Some(Page::Home(feed)) = &self.page else {
            return;
        };
        if self
            .hero
            .current
            .as_ref()
            .is_some_and(|slide| slide.index == index)
        {
            self.hero.pending = None;
            return;
        }
        let Some(work) = feed.featured.get(index) else {
            return;
        };
        let prefetched = self
            .hero
            .neighbors
            .iter_mut()
            .find(|slot| slot.as_ref().is_some_and(|slide| slide.work == work.id))
            .and_then(Option::take);
        let slide = if let Some(mut slide) = prefetched {
            slide.logo = artwork::cached(self, work.logo.map(|art| art.id), LOGO_WIDTH);
            slide
        } else {
            Slide::load(self, index, work, false)
        };
        self.hero.pending = Some(slide);
    }

    pub(super) fn poll_hero(&mut self, tx: &mut Tx) -> bool {
        let mut changed = false;
        if let Some(mut slide) = self.hero.pending.take() {
            let logo_ready = slide.logo_ready;
            slide.poll(self);
            changed |= slide.logo_ready != logo_ready;
            if slide.resolved() {
                self.hero.current = Some(slide);
                self.hero.neighbors = match (&self.page, self.hero.current.as_ref()) {
                    (Some(Page::Home(feed)), Some(slide)) if feed.featured.len() > 1 => {
                        let count = feed.featured.len().min(8);
                        let next = (slide.index + 1) % count;
                        let previous = (slide.index + count - 1) % count;
                        [
                            Some(Slide::load(self, next, &feed.featured[next], true)),
                            (previous != next).then(|| {
                                Slide::load(self, previous, &feed.featured[previous], true)
                            }),
                        ]
                    }
                    _ => [None, None],
                };
                changed = true;
            } else {
                self.hero.pending = Some(slide);
            }
        }
        if let Some(slide) = &mut self.hero.current {
            let ready = slide
                .logo
                .as_ref()
                .is_some_and(|logo| logo.size().is_some());
            changed |= ready != slide.logo_ready;
            slide.logo_ready = ready;
        }
        if changed {
            tx.animated();
        }
        changed
    }
}

pub fn view(
    watch: &Watch,
    featured: &[WorkSummary],
    continuing: &[&Viewing],
    width: f32,
    theme: &Kit,
) -> El {
    let slide = watch.hero.pending.as_ref().or(watch.hero.current.as_ref());
    let index = slide.map_or(0, |slide| slide.index);
    let work = featured.get(index).unwrap_or(&featured[0]);
    let compact = width < 610.0;
    let overlay = nahhas_ui::kit(true);
    let gutter = if compact { 18.0 } else { 38.0 };
    let bg = theme.c.bg_base;
    let shade = if theme.dark { bg } else { Color::BLACK };
    let corners = [0.0, 0.0, 18.0, 18.0];
    let mut hero = col()
        .key("home-hero")
        .w_full()
        .h((width * 0.55).clamp(370.0, 730.0))
        .justify_end()
        .fill(shade)
        .px(gutter)
        .pb(if compact { 24.0 } else { 44.0 });
    hero = if theme.dark {
        hero.clip_rounded(0.0)
    } else {
        hero.corners(corners).clip_corners(corners)
    };
    if let Some(slide) = watch.hero.current.as_ref()
        && let Some(image) = slide.image.as_ref().filter(|image| image.size().is_some())
    {
        let kind = if slide.using_banner {
            "banner"
        } else {
            "poster"
        };
        hero = hero.child(
            el().key(format!("hero-{kind}-{}", slide.work))
                .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                .pixels_fit(image.pixels(), SurfaceFit::Fill)
                .transition(Transition::opacity())
                .transition_motion(FADE, FADE)
                .a11y_hidden(),
        );
    }
    if !compact {
        hero = hero.child(
            el().key("hero-side-shade")
                .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
                .linear_gradient(
                    std::f32::consts::FRAC_PI_2,
                    [
                        (0.0, shade.alpha(0.0)),
                        (0.48, shade.alpha(0.12)),
                        (1.0, shade.alpha(0.78)),
                    ],
                )
                .a11y_hidden(),
        );
    }
    hero = hero.child(
        el().key("hero-bottom-shade")
            .pin(Some(0.0), Some(0.0), Some(0.0), Some(0.0))
            .linear_gradient(
                std::f32::consts::PI,
                [
                    (0.0, shade.alpha(0.0)),
                    (0.39, shade.alpha(0.05)),
                    (0.72, shade.alpha(0.68)),
                    (1.0, shade),
                ],
            )
            .a11y_hidden(),
    );
    let mut copy = col()
        .key(format!("hero-copy-{}", work.id))
        .w_full()
        .max_w(640.0)
        .gap(if compact { 8.0 } else { 13.0 })
        .transition(Transition::asymmetric(
            Transition::opacity(),
            Transition::none(),
        ))
        .transition_motion(FADE, FADE);
    let logo = slide
        .filter(|slide| slide.work == work.id && slide.logo_ready)
        .and_then(|slide| slide.logo.as_ref())
        .and_then(|image| image.size().map(|size| (image, size)));
    let title_height = if compact { 66.0 } else { 120.0 };
    let title = if let Some((image, [w, h])) = logo {
        el().w((title_height * w as f32 / h as f32).min(if compact { 230.0 } else { 355.0 }))
            .h(title_height)
            .pixels_fit(image.pixels(), SurfaceFit::Fit)
            .role("img")
            .label(work.title())
    } else {
        let size = if compact { 30.0 } else { 46.0 };
        label(work.title(), theme)
            .font(TextStyle::new(size, 600.0).lh(size * 1.22))
            .color(Color::WHITE)
            .role("heading")
            .max_lines(2)
    };
    copy = copy.child(
        col()
            .key("hero-title")
            .min_h(title_height)
            .justify_end()
            .child(title.transition(Transition::none())),
    );
    copy = copy.child(facts(work, overlay));
    if !work.summary.trim().is_empty() {
        let size = if compact { 14.0 } else { 17.0 };
        copy = copy.child(
            label(&work.summary, overlay)
                .font(TextStyle::new(size, 450.0).lh(size * 1.52))
                .color(Color::WHITE.alpha(0.95))
                .max_lines(if compact { 2 } else { 3 }),
        );
    }
    let id = work.id;
    let mut buttons = row().key("hero-actions").gap(10.0).center_y();
    if let Some(item) = continuing
        .iter()
        .find(|item| item.work.id == id && item.can_play())
    {
        let target = item.target();
        buttons = buttons.child(
            Button::new(if item.position_seconds > 0 {
                "تابع المشاهدة"
            } else {
                "الحلقة التالية"
            })
            .icon(&icons::OUTLINE_VIDEO)
            .variant(ButtonVariant::Contrast)
            .control_size(ControlSize::ExtraLarge)
            .disabled(watch.busy)
            .on_press(move |watch: &mut Watch| watch.select_playback_source(target))
            .build(nahhas_ui::kit(false))
            .radius(24.0)
            .key("hero-play"),
        );
    }
    buttons = buttons.child(
        Button::new("التفاصيل")
            .icon(&icons::INFO)
            .variant(ButtonVariant::Outline)
            .control_size(ControlSize::ExtraLarge)
            .disabled(watch.busy)
            .on_press(move |watch: &mut Watch| watch.navigate(Destination::Work(id)))
            .build(overlay)
            .fill(Color::BLACK.alpha(0.34))
            .radius(24.0)
            .key("hero-details"),
    );
    let controls = if compact {
        col().gap(10.0)
    } else {
        row().justify_between().center_y().gap(10.0)
    };
    let count = featured.len().min(8);
    hero.gap(16.0).child(copy).child(
        controls
            .key("hero-controls")
            .w_full()
            .child(buttons)
            .children((count > 1).then(|| carousel(index, count, overlay))),
    )
}

fn facts(work: &WorkSummary, theme: &Kit) -> El {
    let fact = |value: String| {
        label(value, theme)
            .font(theme.ty.small)
            .color(Color::WHITE.alpha(0.87))
    };
    row()
        .key("hero-facts")
        .center_y()
        .gap(12.0)
        .children(
            work.score
                .as_ref()
                .and_then(|score| score.rating)
                .map(|rating| {
                    fact(format!("★ \u{2066}{rating:.1}\u{2069}"))
                        .px(9.0)
                        .py(4.0)
                        .radius(14.0)
                        .fill(Color::BLACK.alpha(0.46))
                }),
        )
        .children(work.release_year.map(|year| fact(year.to_string())))
        .children(
            work.format
                .as_deref()
                .and_then(|format| match format {
                    "animated" => Some("رسوم متحركة"),
                    "live-action" => Some("تمثيل حي"),
                    _ => None,
                })
                .map(|format| fact(format.into())),
        )
        .children(work.age.as_deref().map(|age| {
            fact(if age == "all" {
                "للجميع".into()
            } else {
                format!("\u{2066}{age}\u{2069}")
            })
        }))
}

fn carousel(index: usize, count: usize, theme: &Kit) -> El {
    let previous = (index + count - 1) % count;
    let next = (index + 1) % count;
    let arrow = |glyph, title, key, index| {
        IconButton::new(glyph)
            .variant(IconButtonVariant::Ghost)
            .control_size(ControlSize::Regular)
            .label(title)
            .on_press(move |watch: &mut Watch| watch.choose_hero(index))
            .build(theme)
            .key(key)
    };
    row()
        .key("hero-carousel")
        .center_y()
        .gap(2.0)
        .px(4.0)
        .py(2.0)
        .radius(20.0)
        .fill(Color::BLACK.alpha(0.54))
        .on_key(move |watch: &mut Watch, event, _| {
            let index = match event.key {
                Key::Left => next,
                Key::Right => previous,
                _ => return false,
            };
            watch.choose_hero(index);
            true
        })
        .child(arrow(
            &icons::ARROW_RIGHT,
            "العمل السابق",
            "hero-previous",
            previous,
        ))
        .children((0..count).map(|step| {
            el().key(format!("hero-slide-{step}"))
                .size(18.0, 28.0)
                .center()
                .role("button")
                .label(format!("العمل {}", step + 1))
                .focusable(true)
                .focus_selected(step == index)
                .focus_ring(1.0, 0.0, Color::WHITE)
                .on_press(move |watch: &mut Watch| watch.choose_hero(step))
                .child(
                    el().size(if step == index { 16.0 } else { 5.0 }, 5.0)
                        .radius(3.0)
                        .fill(Color::WHITE.alpha(if step == index { 1.0 } else { 0.45 })),
                )
        }))
        .child(arrow(&icons::ARROW_LEFT, "العمل التالي", "hero-next", next))
}
