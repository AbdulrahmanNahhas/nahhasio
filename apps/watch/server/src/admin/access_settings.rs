//! Settings management over fixed projections; never exposes login credentials or device secrets.
use super::{Error, no_store};
use axum::{
    Json, Router,
    extract::{DefaultBodyLimit, Path, Query, State},
    http::{HeaderMap, StatusCode},
    middleware,
    routing::{get, patch},
};
use serde::Deserialize;
use serde_json::{Value, json};
use sqlx::{PgPool, Postgres, Row, Transaction, types::Json as SqlJson};

pub(super) fn routes(pool: PgPool) -> Router {
    Router::new()
        .route("/api/v1/admin/settings/accounts", get(accounts))
        .route(
            "/api/v1/admin/settings/accounts/{id}",
            patch(update_account),
        )
        .route("/api/v1/admin/settings/devices", get(devices))
        .route("/api/v1/admin/settings/devices/{id}", patch(revoke_device))
        .route_layer(middleware::from_fn_with_state(
            pool.clone(),
            crate::auth::require_admin,
        ))
        .layer(DefaultBodyLimit::max(4096))
        .layer(middleware::from_fn(no_store))
        .with_state(pool)
}

#[derive(Default, Deserialize)]
#[serde(deny_unknown_fields)]
struct Page {
    page: Option<i64>,
    q: Option<String>,
}

impl Page {
    fn bounds(&self) -> Result<(i64, &str), Error> {
        let q = self.q.as_deref().unwrap_or("").trim();
        if !(1..=100_000).contains(&self.page.unwrap_or(1)) || q.chars().count() > 100 {
            return Err(invalid());
        }
        Ok(((self.page.unwrap_or(1) - 1) * 20, q))
    }
}

async fn accounts(
    State(pool): State<PgPool>,
    Query(page): Query<Page>,
) -> Result<Json<Value>, Error> {
    let (offset, search) = page.bounds()?;
    let value = sqlx::query_scalar::<_, SqlJson<Value>>(r#"
        with matching as (
            select a.id, a.display_name, a.avatar_key, a.kind, a.status, a.last_seen_at,
                a.is_discoverable, a.updated_at, a.auth_user_id, u.role,
                case when p.account_id is null then 'blocked'
                     when (p.audience,p.age,p.sexuality_risk,p.behavioral_risk,p.theology_risk)
                        = ('adult','18+','high','high','high') and p.inclusion_filter is null then 'allowed'
                     else 'custom' end as access,
                case when p.account_id is not null then jsonb_build_object(
                    'audience',p.audience,'age',p.age,'sexualityRisk',p.sexuality_risk,
                    'behavioralRisk',p.behavioral_risk,'theologyRisk',p.theology_risk,
                    'hasInclusionFilter',p.inclusion_filter is not null) end as policy
            from accounts a left join auth_users u on u.id=a.auth_user_id
            left join account_content_policies p on p.account_id=a.id
            where strpos(lower(a.display_name),lower($2))>0 or $2=''
        ), listing as (
            select * from matching order by display_name,id limit 20 offset $1
        )
        select jsonb_build_object('total',(select count(*) from matching),'rows',coalesce((
            select jsonb_agg(jsonb_build_object(
                'id',id,'name',display_name,'avatarKey',avatar_key,'kind',kind,'status',status,
                'lastSeenAt',last_seen_at,'discoverable',is_discoverable,'access',access,'policy',policy,
                'revision',to_char(updated_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),
                'editable',kind<>'admin' and coalesce(role='member',false) and status in ('active','suspended')
            ) order by display_name,id) from listing),'[]'::jsonb))
    "#).bind(offset).bind(search).fetch_one(&pool).await?;
    Ok(Json(value.0))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct AccountChange {
    expected_revision: String,
    name: String,
    discoverable: bool,
    #[serde(default)]
    access: Option<bool>,
    #[serde(default)]
    suspended: Option<bool>,
    #[serde(default)]
    sign_out: bool,
}

async fn update_account(
    State(pool): State<PgPool>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Json(input): Json<AccountChange>,
) -> Result<Json<Value>, Error> {
    let name = input.name.trim();
    if crate::catalog::validate_id(&id).is_err()
        || name.is_empty()
        || name.chars().count() > 80
        || name.chars().any(char::is_control)
        || input.expected_revision.len() != 27
    {
        return Err(invalid());
    }
    let mut tx = write_tx(&pool).await?;
    let actor = crate::auth::lock_admin_session(&mut tx, &headers)
        .await
        .map_err(|_| forbidden())?;
    if id.eq_ignore_ascii_case(&actor) {
        return Err(forbidden());
    }
    let identity: Option<String> =
        sqlx::query_scalar("select auth_user_id from accounts where id=$1::uuid")
            .bind(&id)
            .fetch_optional(&mut *tx)
            .await?
            .flatten();
    let identity = identity.ok_or_else(forbidden)?;
    let member: Option<String> =
        sqlx::query_scalar("select id from auth_users where id=$1 and role='member' for update")
            .bind(&identity)
            .fetch_optional(&mut *tx)
            .await?;
    if member.is_none() {
        return Err(forbidden());
    }
    let account = sqlx::query(
        r#"select status::text,
        to_char(updated_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') as revision
        from accounts where id=$1::uuid and auth_user_id=$2 and kind<>'admin'
        and status in ('active','suspended') for update"#,
    )
    .bind(&id)
    .bind(&identity)
    .fetch_optional(&mut *tx)
    .await?
    .ok_or_else(forbidden)?;
    if account.get::<String, _>("revision") != input.expected_revision {
        return Err(conflict());
    }
    if let Some(allow) = input.access {
        let unrestricted: Option<bool> = sqlx::query_scalar(r#"select
            (audience,age,sexuality_risk,behavioral_risk,theology_risk)=('adult','18+','high','high','high')
            and inclusion_filter is null from account_content_policies where account_id=$1::uuid for update"#)
            .bind(&id).fetch_optional(&mut *tx).await?;
        // Never widen, discard or reinterpret a policy authored outside this editor.
        if unrestricted == Some(false) {
            return Err(conflict());
        }
        if allow {
            let inserted = sqlx::query(
                r#"insert into account_content_policies
                (account_id,audience,age,sexuality_risk,behavioral_risk,theology_risk)
                values($1::uuid,'adult','18+','high','high','high') on conflict do nothing"#,
            )
            .bind(&id)
            .execute(&mut *tx)
            .await?;
            if unrestricted.is_none() && inserted.rows_affected() != 1 {
                return Err(conflict());
            }
        } else if unrestricted == Some(true) {
            sqlx::query("delete from account_content_policies where account_id=$1::uuid")
                .bind(&id)
                .execute(&mut *tx)
                .await?;
        }
    }
    let status = match input.suspended {
        Some(true) => "suspended".into(),
        Some(false) => "active".into(),
        None => account.get::<String, _>("status"),
    };
    sqlx::query(
        r#"update accounts set display_name=$2,is_discoverable=$3,
        status=$4::account_status,updated_at=clock_timestamp() where id=$1::uuid"#,
    )
    .bind(&id)
    .bind(name)
    .bind(input.discoverable)
    .bind(status)
    .execute(&mut *tx)
    .await?;
    if input.sign_out || input.suspended == Some(true) {
        sqlx::query("delete from auth_sessions where user_id=$1")
            .bind(&identity)
            .execute(&mut *tx)
            .await?;
    }
    audit(&mut tx, &actor, "settings.account.update", "account", &id).await?;
    tx.commit().await?;
    Ok(Json(json!({"ok":true})))
}

async fn devices(
    State(pool): State<PgPool>,
    headers: HeaderMap,
    Query(page): Query<Page>,
) -> Result<Json<Value>, Error> {
    let (offset, search) = page.bounds()?;
    let token = crate::auth::bearer(&headers).map_err(|_| forbidden())?;
    let value = sqlx::query_scalar::<_, SqlJson<Value>>(r#"
        with matching as (
            select id,name,platform,last_seen_at,revoked_at,updated_at from devices
            where strpos(lower(name),lower($2))>0 or $2=''
        ), listing as (
            select * from matching order by revoked_at is not null,last_seen_at desc nulls last,id limit 20 offset $1
        )
        select jsonb_build_object('total',(select count(*) from matching),'rows',coalesce((
            select jsonb_agg(jsonb_build_object('id',id,'name',name,'platform',platform,'lastSeenAt',last_seen_at,
                'revoked',revoked_at is not null,'current',id=(select device_id from auth_sessions where token=$3),
                'revision',to_char(updated_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"')
            ) order by revoked_at is not null,last_seen_at desc nulls last,id) from listing),'[]'::jsonb))
    "#).bind(offset).bind(search).bind(token).fetch_one(&pool).await?;
    Ok(Json(value.0))
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct RevokeDevice {
    expected_revision: String,
    revoke: bool,
}

async fn revoke_device(
    State(pool): State<PgPool>,
    Path(id): Path<String>,
    headers: HeaderMap,
    Json(input): Json<RevokeDevice>,
) -> Result<Json<Value>, Error> {
    if !input.revoke
        || input.expected_revision.len() != 27
        || crate::catalog::validate_id(&id).is_err()
    {
        return Err(invalid());
    }
    let mut tx = write_tx(&pool).await?;
    let actor = crate::auth::lock_session(&mut tx, &headers, None)
        .await
        .map_err(|_| forbidden())?;
    if !actor.is_admin
        || actor
            .device_id
            .is_some_and(|device| id.eq_ignore_ascii_case(&device))
    {
        return Err(forbidden());
    }
    let changed = sqlx::query(
        r#"update devices set revoked_at=clock_timestamp(),updated_at=clock_timestamp()
        where id=$1::uuid and revoked_at is null
        and to_char(updated_at at time zone 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"')=$2"#,
    )
    .bind(&id)
    .bind(input.expected_revision)
    .execute(&mut *tx)
    .await?;
    if changed.rows_affected() != 1 {
        return Err(conflict());
    }
    // Keep sessions bound to the revoked installation; login/renewal and every guard deny them.
    audit(
        &mut tx,
        &actor.account_id,
        "settings.device.revoke",
        "device",
        &id,
    )
    .await?;
    tx.commit().await?;
    Ok(Json(json!({"ok":true})))
}

async fn write_tx(pool: &PgPool) -> Result<Transaction<'_, Postgres>, Error> {
    let mut tx = pool.begin().await?;
    sqlx::query("set transaction read write")
        .execute(&mut *tx)
        .await?;
    Ok(tx)
}

async fn audit(
    tx: &mut Transaction<'_, Postgres>,
    actor: &str,
    action: &str,
    kind: &str,
    id: &str,
) -> Result<(), Error> {
    sqlx::query("insert into audit_logs(actor_account_id,action,target_type,target_id,summary) values($1::uuid,$2,$3,$4,'Changed server access settings')")
        .bind(actor).bind(action).bind(kind).bind(id).execute(&mut **tx).await?;
    Ok(())
}

fn invalid() -> Error {
    Error(StatusCode::BAD_REQUEST, "مدخلات الإعدادات غير صالحة.")
}
fn forbidden() -> Error {
    Error(StatusCode::FORBIDDEN, "هذا التغيير غير مسموح.")
}
fn conflict() -> Error {
    Error(
        StatusCode::CONFLICT,
        "تغيّرت الإعدادات أو توجد سياسة خاصة. أعد تحميل الصفحة.",
    )
}
