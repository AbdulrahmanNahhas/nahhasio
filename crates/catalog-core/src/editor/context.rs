//! Revision-guarded contextual edits, sharing the legacy Rust writes in the caller's transaction.
use super::{execute as legacy, fingerprint, providers};
use crate::{Error, Result, invalid, planets};
use serde::Deserialize;
use serde_json::{Map, Value, json};
use sqlx::{PgConnection, types::Json};
use std::collections::BTreeSet;

pub fn handles(operation: &str) -> bool {
    matches!(
        operation,
        "entityContextDetail"
            | "entityContextSave"
            | "entityContextOptions"
            | "entityContextImages"
            | "planetContextDetail"
            | "planetContextSave"
            | "planetContextWorks"
    )
}

pub fn writes(operation: &str) -> bool {
    matches!(operation, "entityContextSave" | "planetContextSave")
}

#[derive(Clone, Copy, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
enum Kind {
    Organization,
    Person,
    Planet,
}

impl Kind {
    fn entity(self) -> &'static str {
        match self {
            Self::Organization => "organization",
            Self::Person => "person",
            Self::Planet => "planet",
        }
    }

    fn metadata(self) -> &'static [&'static str] {
        match self {
            Self::Organization => &["translations", "foundedOn", "country"],
            Self::Person => &["translations", "birthDate", "deathDate", "birthPlace"],
            Self::Planet => &["translations"],
        }
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Translation {
    language: String,
    name: String,
    description: String,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Target {
    id: String,
    kind: Option<Kind>,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Save {
    id: String,
    kind: Option<Kind>,
    revision: String,
    draft: Map<String, Value>,
    #[serde(default)]
    membership: Vec<planets::ContextMembership>,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Options {
    id: String,
    kind: Option<Kind>,
    q: String,
    page: u32,
    members: Option<bool>,
    source: Option<String>,
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Images {
    id: String,
    kind: Kind,
    q: String,
    role: String,
}

fn input<T: serde::de::DeserializeOwned>(data: Value) -> Result<T> {
    serde_json::from_value(data).map_err(|_| invalid("طلب تحرير سياقي غير صالح."))
}

fn kind(operation: &str, value: Option<Kind>) -> Result<Kind> {
    match (operation.starts_with("planet"), value) {
        (true, None) => Ok(Kind::Planet),
        (false, Some(kind @ (Kind::Person | Kind::Organization))) => Ok(kind),
        _ => Err(invalid("نوع السجل غير صالح.")),
    }
}

fn scalar(value: &Value, max: usize) -> bool {
    value
        .as_str()
        .is_some_and(|s| s.chars().count() <= max && !s.chars().any(|c| c == '\0'))
}

fn validate_metadata(kind: Kind, metadata: &Map<String, Value>) -> Result<()> {
    for (field, value) in metadata {
        let valid = match field.as_str() {
            "translations" => {
                let rows: Vec<Translation> = input(value.clone())?;
                let mut languages = BTreeSet::new();
                rows.len() <= 35
                    && rows.into_iter().all(|row| {
                        let language = row.language.to_ascii_lowercase();
                        let mut parts = language.split('-');
                        let first = parts.next().unwrap_or_default();
                        (2..=3).contains(&first.len())
                            && first.bytes().all(|c| c.is_ascii_lowercase())
                            && language.len() <= 35
                            && parts.all(|part| {
                                (2..=8).contains(&part.len())
                                    && part.bytes().all(|c| c.is_ascii_alphanumeric())
                            })
                            && languages.insert(language)
                            && scalar(&json!(row.name), 300)
                            && scalar(&json!(row.description), 20000)
                            && !(row.name.trim().is_empty() && row.description.trim().is_empty())
                    })
            }
            "birthDate" | "deathDate" | "foundedOn" => {
                value.is_null()
                    || value.as_str().is_some_and(|s| {
                        s.len() == 10
                            && s.bytes().enumerate().all(|(i, b)| {
                                if i == 4 || i == 7 {
                                    b == b'-'
                                } else {
                                    b.is_ascii_digit()
                                }
                            })
                    })
            }
            "birthPlace" => value.is_null() || scalar(value, 300),
            "country" => value.is_null() || scalar(value, 100),
            _ => false,
        };
        if !valid || !kind.metadata().contains(&field.as_str()) {
            return Err(invalid(format!("حقل غير صالح: {field}")));
        }
    }
    if let (Some(birth), Some(death)) = (
        metadata.get("birthDate").and_then(Value::as_str),
        metadata.get("deathDate").and_then(Value::as_str),
    ) && birth > death
    {
        return Err(invalid("لا يمكن أن يسبق تاريخ الوفاة تاريخ الميلاد."));
    }
    Ok(())
}

fn valid_id(id: &str) -> bool {
    id.len() == 36
        && id.bytes().enumerate().all(|(i, b)| {
            if matches!(i, 8 | 13 | 18 | 23) {
                b == b'-'
            } else {
                b.is_ascii_hexdigit()
            }
        })
}

async fn legacy_read(
    c: &mut PgConnection,
    kind: Kind,
    id: &str,
    actor: &str,
    secret: &[u8],
) -> Result<Value> {
    if kind == Kind::Planet {
        planets::execute(c, planet_request("planetDetail", json!({"id":id}))?, None).await
    } else {
        legacy(
            c,
            "entityDetail",
            json!({"id":id,"kind":kind.entity()}),
            actor,
            secret,
        )
        .await
    }
}

fn planet_request(operation: &str, data: Value) -> Result<planets::Request> {
    input(json!({"operation":operation,"data":data}))
}

async fn metadata(c: &mut PgConnection, kind: Kind, id: &str) -> Result<Value> {
    let sql = if kind == Kind::Planet {
        "select context_metadata from planets where id=$1::uuid"
    } else {
        "select context_metadata from entities where id=$1::uuid"
    };
    Ok(sqlx::query_scalar::<_, Json<Value>>(sql)
        .bind(id)
        .fetch_one(c)
        .await?
        .0)
}

fn revision(original: &Value, extra: &Value) -> String {
    fingerprint(&json!([original["revision"], extra]))
}

async fn detail(
    c: &mut PgConnection,
    kind: Kind,
    id: &str,
    actor: &str,
    secret: &[u8],
) -> Result<Value> {
    let original = legacy_read(c, kind, id, actor, secret).await?;
    let extra = metadata(c, kind, id).await?;
    let mut draft = original["draft"]
        .as_object()
        .cloned()
        .ok_or_else(|| invalid("السجل غير صالح."))?;
    for &field in kind.metadata() {
        let value = extra.get(field).cloned().unwrap_or_else(|| {
            if field == "translations" {
                json!([])
            } else {
                Value::Null
            }
        });
        draft.insert(field.into(), value);
    }
    let fallback = if kind == Kind::Planet {
        let sql = format!(
            "select {}::text from planets p where p.id=$1::uuid",
            planets::ARTWORK
        );
        sqlx::query_scalar::<_, Option<String>>(sqlx::AssertSqlSafe(sql))
            .bind(id)
            .fetch_one(c)
            .await?
    } else {
        None
    };
    Ok(json!({"revision":revision(&original,&extra),"draft":draft,"fallbackImage":fallback}))
}

async fn save(
    c: &mut PgConnection,
    kind: Kind,
    mut request: Save,
    actor: &str,
    secret: &[u8],
) -> Result<Value> {
    let original = legacy_read(c, kind, &request.id, actor, secret).await?;
    let extra = metadata(c, kind, &request.id).await?;
    if revision(&original, &extra) != request.revision {
        return Err(Error::Conflict(
            "تغيّر السجل منذ فتحه؛ أعد تحميله قبل الحفظ.".into(),
        ));
    }
    if kind != Kind::Planet && !request.membership.is_empty() {
        return Err(invalid("الانتماء متاح للكواكب فقط."));
    }
    let mut proposed = extra.as_object().cloned().unwrap_or_default();
    for &field in kind.metadata() {
        if let Some(value) = request.draft.remove(field) {
            proposed.insert(field.into(), value);
        }
    }
    validate_metadata(kind, &proposed)?;
    for key in ["foundedOn", "birthDate", "deathDate"] {
        if let Some(value) = proposed.get(key).and_then(Value::as_str) {
            sqlx::query("select $1::date")
                .bind(value)
                .execute(&mut *c)
                .await?;
        }
    }
    let id = &request.id;
    let payload = json!({"id":id,"revision":original["revision"],"draft":request.draft});
    if kind == Kind::Planet {
        planets::execute(c, planet_request("planetSave", payload)?, Some(actor)).await?;
        planets::context_membership(c, id, request.membership, actor).await?;
    } else {
        let mut payload = payload;
        payload["kind"] = json!(kind.entity());
        legacy(c, "entitySave", payload, actor, secret).await?;
    }
    let next = Value::Object(proposed);
    if next != extra {
        let sql = if kind == Kind::Planet {
            "update planets set context_metadata=$2 where id=$1::uuid"
        } else {
            "update entities set context_metadata=$2 where id=$1::uuid"
        };
        sqlx::query(sql)
            .bind(id)
            .bind(Json(&next))
            .execute(&mut *c)
            .await?;
        let table = if kind == Kind::Planet {
            "planets"
        } else {
            "entities"
        };
        sqlx::query(
            "insert into audit_logs(actor_account_id,action,target_type,target_id,summary,changes)
            values($1::uuid,'admin.context.update',$2,$3,'Contextual editor', $4)",
        )
        .bind(actor)
        .bind(table)
        .bind(id)
        .bind(Json(json!({"before":extra,"after":next})))
        .execute(&mut *c)
        .await?;
    }
    detail(c, kind, id, actor, secret).await
}

async fn options(c: &mut PgConnection, kind: Kind, input: Options) -> Result<Value> {
    if !(1..=100_000).contains(&input.page) || !scalar(&json!(input.q), 200) || !valid_id(&input.id)
    {
        return Err(invalid("مرشحات الأعمال غير صالحة."));
    }
    if kind == Kind::Planet {
        if let Some(source) = &input.source {
            if source != "unassigned" && !valid_id(source) {
                return Err(invalid("مصدر الكوكب غير صالح."));
            }
        }
        return planets::context_works(
            c,
            &input.id,
            &input.q,
            input.page,
            input.members.unwrap_or(true),
            input.source.as_deref(),
        )
        .await;
    }
    let rows = sqlx::query_scalar::<_,Json<Value>>(
        "select jsonb_build_object('id',t.id,'title',t.canonical_title,'titleAr',t.title_ar,'year',t.release_year,
             'posterId',(select a.asset_id from media_asset_assignments a where a.title_id=t.id and a.role='poster' and a.is_primary))
         from titles t where $1='' or strpos(lower(concat_ws(' ',t.canonical_title,t.title_ar)),lower($1))>0
         or exists(select 1 from title_aliases a where a.title_id=t.id and strpos(lower(a.title),lower($1))>0)
         order by t.sort_title,t.id limit 25 offset $2",
    ).bind(&input.q).bind(i64::from(input.page-1)*24).fetch_all(&mut *c).await?;
    let roles = sqlx::query_scalar::<_,Json<Value>>(
        "select jsonb_build_object('id',id,'name',label_en,'label',coalesce(nullif(label_ar,''),label_en),'active',is_active)
         from roles where entity_kind::text=$1 and is_active order by position,label_en,id limit 500",
    ).bind(kind.entity()).fetch_all(c).await?;
    Ok(
        json!({"items":rows.iter().take(24).map(|row| &row.0).collect::<Vec<_>>(),
        "hasNext":rows.len()>24,"roles":roles.into_iter().map(|row|row.0).collect::<Vec<_>>() }),
    )
}

async fn images(input: Images) -> Result<Value> {
    if !valid_id(&input.id) || !scalar(&json!(input.q), 200) || input.q.trim().is_empty() {
        return Err(invalid("بحث الصور غير صالح."));
    }
    if matches!(
        (input.kind, input.role.as_str()),
        (Kind::Person, "profile") | (Kind::Organization, "logo")
    ) {
        return providers::context_portraits(input.kind.entity(), input.q.trim()).await;
    }
    Err(invalid("دور الصورة غير صالح."))
}

pub async fn execute(
    c: &mut PgConnection,
    operation: &str,
    data: Value,
    actor: Option<&str>,
    account: &str,
    secret: &[u8],
) -> Result<Value> {
    match operation {
        "entityContextDetail" | "planetContextDetail" => {
            let request: Target = input(data)?;
            detail(
                c,
                kind(operation, request.kind)?,
                &request.id,
                account,
                secret,
            )
            .await
        }
        "entityContextSave" | "planetContextSave" => {
            let request: Save = input(data)?;
            save(
                c,
                kind(operation, request.kind)?,
                request,
                actor.ok_or_else(|| invalid("يلزم تفويض المشرف."))?,
                secret,
            )
            .await
        }
        "entityContextOptions" | "planetContextWorks" => {
            let request: Options = input(data)?;
            options(c, kind(operation, request.kind)?, request).await
        }
        "entityContextImages" => images(input(data)?).await,
        _ => Err(invalid("عملية تحرير سياقي غير صالحة.")),
    }
}
