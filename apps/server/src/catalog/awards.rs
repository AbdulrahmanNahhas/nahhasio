use axum::{
    extract::{Query, State, rejection::QueryRejection},
    http::{HeaderMap, StatusCode},
    response::Response,
};
use serde::Deserialize;
use serde_json::Value;
use sqlx::{PgPool, types::Json as SqlJson};

use super::{ApiError, ApiResult};

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct AwardsQuery {
    slug: Option<String>,
    year: Option<String>,
    page: Option<i64>,
}

pub(super) async fn list(
    State(pool): State<PgPool>,
    headers: HeaderMap,
    input: Result<Query<AwardsQuery>, QueryRejection>,
) -> ApiResult<Response> {
    let invalid = || ApiError(StatusCode::BAD_REQUEST, "Invalid awards query");
    let Query(input) = input.map_err(|_| invalid())?;
    let page = input.page.unwrap_or(1);
    if !(1..=100_000).contains(&page)
        || input
            .slug
            .as_ref()
            .is_some_and(|slug| slug.trim().is_empty() || slug.chars().count() > 200)
        || input.year.as_ref().is_some_and(|year| {
            input.slug.is_none()
                || (year != "undated"
                    && !(year.len() == 4
                        && year
                            .parse::<u32>()
                            .is_ok_and(|n| (1900..=2100).contains(&n))))
        })
    {
        return Err(invalid());
    }
    let query = include_str!("awards.sql")
        .replace("WORK_CARD_SUMMARY", &super::queries::summary())
        .replace("CARD_POSTER_ARTWORK", super::queries::ARTWORK);
    let value = sqlx::query_scalar::<_, SqlJson<Value>>(sqlx::AssertSqlSafe(query))
        .bind(input.slug)
        .bind(input.year)
        .bind(page)
        .bind(super::prefers(&headers, "include=award-work"))
        .fetch_one(&pool)
        .await?;
    Ok(super::negotiated_catalog(value.0))
}
