use axum::{
    Extension, Json, Router,
    extract::{Query, State},
    http::{StatusCode, header},
    middleware,
    response::IntoResponse,
    routing::get,
};
use serde::Deserialize;
use serde_json::Value;
use sqlx::{AssertSqlSafe, PgPool, types::Json as SqlJson};

use super::{ApiError, ApiResult, browse::search_key};
use crate::auth::{self, User};

pub(crate) fn routes(pool: PgPool) -> Router {
    // Profiles remain searchable for accounts that can sign in but cannot browse the catalog.
    Router::new()
        .route("/api/v1/catalog/search", get(search))
        .route_layer(middleware::from_fn_with_state(
            pool.clone(),
            auth::require_session,
        ))
        .with_state(pool)
}

const KINDS: [&str; 9] = [
    "work", "season", "episode", "release", "profile", "person", "studio", "planet", "media",
];

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Input {
    q: String,
    kind: Option<String>,
    page: Option<i64>,
    page_size: Option<i64>,
}

async fn search(
    State(pool): State<PgPool>,
    Extension(user): Extension<User>,
    Query(input): Query<Input>,
) -> ApiResult<impl IntoResponse> {
    let page = input.page.unwrap_or(1);
    let size = input.page_size.unwrap_or(5);
    let text = input.q.trim();
    if text.is_empty()
        || text.chars().count() > 200
        || !(1..=100_000).contains(&page)
        || !(1..=40).contains(&size)
        || input
            .kind
            .as_deref()
            .is_some_and(|kind| !KINDS.contains(&kind))
        || (page > 1 && input.kind.is_none())
    {
        return Err(ApiError(
            StatusCode::BAD_REQUEST,
            "Invalid search parameters",
        ));
    }
    let result: SqlJson<Value> = sqlx::query_scalar(AssertSqlSafe(search_sql()))
        .bind(text)
        .bind(input.kind)
        .bind(user.unrestricted)
        .bind(user.is_admin)
        .bind(user.account_id)
        .bind((page - 1) * size)
        .bind(page * size)
        .fetch_one(&pool)
        .await?;
    Ok(([(header::CACHE_CONTROL, "no-store")], Json(result.0)))
}

fn search_sql() -> String {
    format!(
        r#"with term as (select {term} value),
visible as materialized (
    select t.id, t.title_ar, t.canonical_title, t.release_year,
        coalesce(nullif(btrim(t.title_ar),''),t.canonical_title) display,
        array(select a.title from title_aliases a where a.title_id=t.id order by a.is_preferred desc,a.id) aliases
    from titles t where $3 and (not t.is_private or $4) and ($4 or t.workflow_status in ('draft','published'))
), candidates(kind,id,title,detail,work_id,installment_id,avatar_key,names,context_names) as (
    select 'work',t.id,t.display,concat_ws(' · ',nullif(t.canonical_title,t.display),t.release_year),
        t.id,null::uuid,null::text,array[t.title_ar,t.canonical_title] || t.aliases,array[]::text[]
    from visible t where $2::text is null or $2='work'
    union all
    select case when i.kind='season' then 'season' else 'release' end,i.id,i.title,
        concat_ws(' · ',t.display,extract(year from i.release_date)::int),t.id,i.id,null,
        array[i.title,case when i.kind='season' then 'الموسم '||i.position end,
            case when i.kind='season' then 'season '||i.position end],
        array(select concat_ws(' ',parent,part) from unnest(array[t.title_ar,t.canonical_title]||t.aliases) parent
            cross join unnest(array[nullif(btrim(i.title),''),case when i.kind='season' then 'الموسم '||i.position end,
                case when i.kind='season' then 'season '||i.position end]) part
            where parent is not null and part is not null)
    from installments i join visible t on t.id=i.title_id
    where $2 is null or $2=case when i.kind='season' then 'season' else 'release' end
    union all
    select 'episode',e.id,coalesce(nullif(btrim(e.title),''),'الحلقة '||trim_scale(e.number)),
        concat_ws(' · ',t.display,i.title,'الحلقة '||trim_scale(e.number)),t.id,i.id,null,
        array[e.title,'الحلقة '||trim_scale(e.number),'episode '||trim_scale(e.number)],
        array(select concat_ws(' ',parent,part) from unnest(array[t.title_ar,t.canonical_title]||t.aliases) parent
            cross join unnest(array[nullif(btrim(e.title),''),trim_scale(e.number)::text,
                'الحلقة '||trim_scale(e.number),'episode '||trim_scale(e.number)]) part
            where parent is not null and part is not null)
    from episodes e join installments i on i.id=e.installment_id join visible t on t.id=i.title_id
    where $2 is null or $2='episode'
    union all
    select 'profile',a.id,a.display_name,null,null,null,nullif(a.avatar_key,''),
        array[a.display_name],array[]::text[]
    from accounts a where ($2 is null or $2='profile') and a.status='active' and (a.is_discoverable or a.id=$5::uuid)
    union all
    select case when e.kind='person' then 'person' else 'studio' end,e.id,
        coalesce(case when e.name !~ '[ء-ي]' then (
            select a.alias from entity_aliases a where a.entity_id=e.id and a.alias ~ '[ء-ي]'
            order by (a.language='ar' or a.language like 'ar-%') desc nulls last,a.alias,a.id limit 1
        ) end,e.name),e.name,null,null,null,
        array[e.name,e.sort_name] || array(select a.alias from entity_aliases a where a.entity_id=e.id order by a.id),
        array[]::text[]
    from entities e where ($2 is null or $2=case when e.kind='person' then 'person' else 'studio' end)
        and exists(select 1 from contributions c join visible t on t.id=c.title_id where c.entity_id=e.id)
    union all
    select 'planet',p.id,p.name_ar,p.name_en,null,null,null,array[p.name_ar,p.name_en,p.slug],array[]::text[]
    from planets p where $3 and p.is_active and ($2 is null or $2='planet')
    union all
    select 'media',v.id,coalesce(nullif(btrim(v.title),''),t.display),t.display,t.id,null,null,
        array[v.title,t.title_ar,t.canonical_title] || t.aliases,array[]::text[]
    from title_trailers v join visible t on t.id=v.title_id
    where ($2 is null or $2='media') and exists(select 1 from titles public_work
        where public_work.id=t.id and not public_work.is_private and public_work.workflow_status in ('draft','published'))
), matched as (
    select c.*, best.rank, case when best.ordinal<=cardinality(c.names) then best.name end matched_name
    from candidates c cross join term
    cross join lateral (
        select name,ordinal,case when normalized=term.value then 0
            when strpos(normalized,term.value)=1 then 1 else 2 end
            + case when ordinal>cardinality(c.names) then 3 else 0 end rank
        from unnest(c.names || c.context_names) with ordinality n(name,ordinal)
        cross join lateral (select {name} normalized) k
        where term.value<>'' and strpos(normalized,term.value)>0
            and (ordinal<=cardinality(c.names) or not exists (
                select 1 from visible parent cross join lateral unnest(array[parent.title_ar,parent.canonical_title]||parent.aliases) pn(name)
                where parent.id=c.work_id and strpos({parent_name},term.value)>0
            ))
        order by rank,ordinal limit 1
    ) best
), ranked as (
    select *,count(*) over (partition by kind) total,
        row_number() over (partition by kind order by rank,title,id) ordinal
    from matched
), groups as (
    select kind,max(total) total,coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object(
        'id',r.id,'title',r.title,'detail',nullif(nullif(r.detail,r.title),''),
        'matchedName',nullif(nullif(r.matched_name,r.title),r.detail),
        'workId',r.work_id,'installmentId',r.installment_id,'avatarKey',r.avatar_key,
        'artworkId',case
            when r.kind='planet' then ({planet_art})
            when r.kind in ('person','studio') then (
                select m.asset_id from media_asset_assignments m join media_assets a on a.id=m.asset_id
                where m.entity_id=r.id and m.role in ('profile','logo')
                    and a.mime_type in ('image/png','image/jpeg','image/webp','image/gif','image/avif')
                order by (m.role::text=case when r.kind='studio' then 'logo' else 'profile' end) desc,m.is_primary desc,m.id limit 1
            )
            else (
                select m.asset_id from media_asset_assignments m
                where m.is_primary and (
                    (r.kind='episode' and m.episode_id=r.id and m.role in ('still','poster'))
                    or (m.installment_id=r.installment_id and m.role='poster')
                    or (m.title_id=r.work_id and m.role='poster'))
                order by case when m.episode_id is not null then 0 when m.installment_id is not null then 1 else 2 end,m.id limit 1
            )
        end,
        'videoId',v.youtube_video_id
    )) || case when p.id is not null then jsonb_build_object('planet',jsonb_build_object(
            'id',p.id,'slug',p.slug,'nameAr',p.name_ar,'nameEn',p.name_en,'icon',p.icon,'description',p.description,
            'primaryColor',p.primary_color,'secondaryColor',p.secondary_color,'artworkId',{planet_art},
            'count',(select count(*) from title_planets tp join titles t on t.id=tp.title_id
                where tp.planet_id=p.id and not t.is_private and t.workflow_status in ('draft','published'))
        )) else '{{}}'::jsonb end order by ordinal) filter (where ordinal>$6 and ordinal<=$7),'[]') items
    from ranked r left join planets p on r.kind='planet' and p.id=r.id
    left join title_trailers v on r.kind='media' and v.id=r.id
    group by kind
)
select jsonb_build_object('groups',coalesce(jsonb_agg(jsonb_build_object('kind',kind,'total',total,'items',items)),'[]'))
from groups"#,
        term = search_key("$1::text"),
        name = search_key("n.name"),
        parent_name = search_key("pn.name"),
        planet_art = nahhasio_catalog::planets::ARTWORK,
    )
}
