use super::{Action, Card, person, studio};
use crate::catalog::{Contribution, Entity, EntityFilter, EntityKind, assigned_artwork};

impl Card {
    fn entity(kind: EntityKind, entity: &Entity) -> Self {
        Self {
            key: format!("entity-{}", entity.id),
            title: entity.label.clone(),
            caption: format!("الأعمال: {}", entity.count),
            preview_title: None,
            art: entity.artwork_id,
            episode_tag: None,
            extra_tag: None,
            duration_seconds: None,
            score: None,
            playable: false,
            markable: false,
            preview_only: false,
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: entity.id,
                name: entity.label.clone(),
                include_hidden: false,
            }),
            status: None,
            progress: None,
        }
    }

    pub fn directory_entity(kind: EntityKind, entity: &Entity, include_hidden: bool) -> Self {
        let mut card = Self::entity(kind, entity);
        let roles = entity
            .roles
            .iter()
            .map(|role| role.label.as_str())
            .collect::<Vec<_>>()
            .join(" · ");
        card.caption = if roles.is_empty() {
            format!("{} عمل", entity.count)
        } else {
            format!("{roles}\n{} عمل", entity.count)
        };
        if let Action::Entity(filter) = &mut card.action {
            filter.include_hidden = include_hidden;
        }
        card
    }

    pub fn credit(kind: EntityKind, credit: &Contribution, caption: String) -> Self {
        let role = match kind {
            EntityKind::Person => person::CREDIT_ART,
            EntityKind::Studio => studio::CREDIT_ART,
        };
        Self {
            key: format!("credit-{}", credit.id),
            title: credit.name.clone(),
            caption,
            preview_title: None,
            art: assigned_artwork(&credit.artwork, role),
            episode_tag: None,
            extra_tag: None,
            duration_seconds: None,
            score: None,
            playable: false,
            markable: false,
            preview_only: false,
            kind: kind.into(),
            action: Action::Entity(EntityFilter {
                kind,
                id: credit.id,
                name: credit.name.clone(),
                include_hidden: false,
            }),
            status: None,
            progress: None,
        }
    }
}
