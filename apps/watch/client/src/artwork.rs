use std::sync::{
    Arc,
    atomic::{AtomicU64, Ordering},
};

use rune::{Image, ImageCache, ImageError, ImageLimits, Waker};
use uuid::Uuid;

use crate::{Watch, connection::Session};

pub fn cached(watch: &Watch, id: Option<Uuid>, width: u32) -> Option<Image> {
    Some(
        watch
            .artwork
            .as_ref()?
            .get(watch.session.as_ref()?, id?, width),
    )
}

pub struct ArtworkCache {
    images: ImageCache,
    scope: u64,
    variants: bool,
}

impl ArtworkCache {
    pub fn avatar(&self, session: &Session, name: &str) -> Image {
        use std::hash::{DefaultHasher, Hash, Hasher};
        let mut hash = DefaultHasher::new();
        name.hash(&mut hash);
        let mut key = [0; 32];
        key[..8].copy_from_slice(&hash.finish().to_le_bytes());
        key[16..24].copy_from_slice(&self.scope.to_le_bytes());
        key[31] = 1;
        let session = session.clone();
        let name = name.to_owned();
        self.images
            .fetch_keyed_scaled(key, 96.0, 1.0, move |limit| {
                session
                    .avatar(&name, limit)
                    .map(Arc::from)
                    .map_err(|_| ImageError("Avatar unavailable".into()))
            })
    }
    pub fn new(wake: Waker, variants: bool) -> Self {
        static NEXT_SCOPE: AtomicU64 = AtomicU64::new(1);
        let limits = ImageLimits::new()
            .with_max_encoded_bytes(2 * 1024 * 1024)
            .with_max_side(1920)
            .with_max_source_side(8192)
            .with_max_source_pixels(16 * 1024 * 1024)
            .with_first_frame_only(true);
        Self {
            images: ImageCache::new(wake).with_default_limits(limits),
            scope: NEXT_SCOPE.fetch_add(1, Ordering::Relaxed),
            variants,
        }
    }

    pub fn get(&self, session: &Session, id: Uuid, width: u32) -> Image {
        let mut key = [0; 32];
        key[..16].copy_from_slice(id.as_bytes());
        key[16..24].copy_from_slice(&self.scope.to_le_bytes());
        key[24..28].copy_from_slice(&width.to_le_bytes());
        let session = session.clone();
        let variant = self.variants.then_some(match width {
            0..=320 => 320,
            321..=640 => 640,
            641..=1280 => 1280,
            _ => 1920,
        });
        // Rune owns the bounded fetch/decode queues. Pixel handles retain their entries only
        // while drawn, so leaving a page or signing out releases its private artwork.
        let decoded_side = (width as f32 * 1.5).min(1920.0);
        self.images
            .fetch_keyed_scaled(key, decoded_side, 1.0, move |limit| {
                session
                    .artwork(id, variant, limit as u64)
                    .map(Arc::from)
                    .map_err(|_| ImageError("Artwork unavailable".into()))
            })
    }
}
