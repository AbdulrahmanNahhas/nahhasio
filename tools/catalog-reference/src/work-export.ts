import type { WorkDocument } from "@arcadia/contracts/work";
import { z } from "zod";

import type { Sql } from "./db";
import type { Row, SqlValue } from "./types";

/** Numeric columns arrive as strings from the driver. Null stays null. */
function number(value: SqlValue): number | null {
  return value == null ? null : Number(value);
}

export async function workExport(sql: Sql, canonicalTitle: string): Promise<WorkDocument> {
  const [title, duplicate] = await sql<Row[]>`
    select * from titles where canonical_title = ${canonicalTitle} limit 2`;
  if (!title || duplicate) throw new Error("Expected one exact fixture work");
  const titleId = String(title.id);

  const [
    aliases,
    trivia,
    genres,
    tones,
    tags,
    countries,
    planets,
    credits,
    externalIds,
    relations,
    media,
    installments,
    awards,
  ] = await Promise.all([
    sql<
      Array<{ title: string }>
    >`select title from title_aliases where title_id = ${titleId} order by title`,
    sql<
      Array<{ text: string }>
    >`select text from title_trivia where title_id = ${titleId} order by position`,
    sql<
      Array<{ slug: string }>
    >`select g.slug from title_genres j join genres g on g.id = j.value_id where j.title_id = ${titleId} order by g.slug`,
    sql<
      Array<{ slug: string }>
    >`select g.slug from title_tones j join tones g on g.id = j.value_id where j.title_id = ${titleId} order by g.slug`,
    sql<
      Array<{ slug: string }>
    >`select g.slug from title_tags j join tags g on g.id = j.value_id where j.title_id = ${titleId} order by g.slug`,
    sql<
      Array<{ slug: string }>
    >`select g.slug from title_countries j join countries g on g.id = j.value_id where j.title_id = ${titleId} order by g.slug`,
    sql<
      Array<{ slug: string }>
    >`select p.slug from title_planets j join planets p on p.id = j.planet_id where j.title_id = ${titleId} order by p.slug`,
    sql<
      Array<{
        entity: string;
        role: string;
        is_primary: boolean;
        position: number;
        languages: string[];
      }>
    >`
        select e.name as entity, r.slug as role, c.is_primary, c.position,c.languages
        from contributions c join entities e on e.id = c.entity_id join roles r on r.id = c.role_id
        where c.title_id = ${titleId} order by c.position, c.entity_id, c.role_id`,
    sql<Array<{ provider: string; external_id: string; url: string | null }>>`
        select provider, external_id, url from external_identities where title_id = ${titleId} order by provider, external_id, id`,
    sql<Array<{ target: string; kind: string; notes: string }>>`
        select t.canonical_title as target, r.kind, r.notes
        from title_relations r join titles t on t.id = r.target_title_id
        where r.source_title_id = ${titleId} order by r.kind, r.target_title_id`,
    sql<Array<{ role: string; path: string }>>`
        select x.role, a.path from media_asset_assignments x join media_assets a on a.id = x.asset_id
        where x.title_id = ${titleId} and x.is_primary order by x.role, x.id`,
    sql<Row[]>`
        select i.*, s.story, s.characters, s.depth, s.world_building, s.originality, s.craft
        from installments i left join installment_scores s on s.installment_id = i.id
        where i.title_id = ${titleId} order by i.position, i.id`,
    sql<Row[]>`
        select id, position, ceremony_id, organization_slug, category, year, result, is_featured, source_url, notes, installment_id
        from award_recognitions where title_id = ${titleId} order by position, id`,
  ]);

  const episodeMedia = new Map<string, Record<string, string>>();
  const episodeArtwork = await sql<
    { episode_id: string; role: string; path: string }[]
  >`select m.episode_id,m.role,a.path from media_asset_assignments m join media_assets a on a.id=m.asset_id join episodes e on e.id=m.episode_id join installments i on i.id=e.installment_id where i.title_id=${titleId} and m.is_primary order by m.id`;
  for (const image of episodeArtwork)
    episodeMedia.set(image.episode_id, {
      ...episodeMedia.get(image.episode_id),
      [image.role]: image.path,
    });
  const episodesByInstallment = new Map<string, Row[]>();
  const mediaByInstallment = new Map<string, Record<string, string>>();
  if (installments.length > 0) {
    const episodeRows = await sql<Row[]>`
      select * from episodes where installment_id in ${sql(installments.map((row) => String(row.id)))}
      order by position, id`;
    const artwork = await sql<
      { installment_id: string; role: string; path: string }[]
    >`select x.installment_id, x.role, a.path from media_asset_assignments x join media_assets a on a.id = x.asset_id where x.installment_id in ${sql(installments.map((row) => String(row.id)))} and x.is_primary order by x.role, x.id`;
    for (const asset of artwork)
      mediaByInstallment.set(asset.installment_id, {
        ...mediaByInstallment.get(asset.installment_id),
        [asset.role]: asset.path,
      });
    for (const episode of episodeRows) {
      const key = String(episode.installment_id);
      const bucket = episodesByInstallment.get(key);
      if (bucket) bucket.push(episode);
      else episodesByInstallment.set(key, [episode]);
    }
  }

  const positionById = new Map(
    installments.map((row) => [String(row.id), Number(row.position)] as const),
  );

  // SAFETY: every assertion below reads a column straight out of `titles`, `installments`,
  // `episodes`, or `award_recognitions`. Each one is constrained by a Postgres enum or a NOT
  // NULL/nullable text column whose members are exactly the union being asserted, so the
  // database has already guaranteed the narrowing that TypeScript cannot see through `Row`.
  return {
    id: String(title.id),
    canonicalTitle: String(title.canonical_title),
    sortTitle: String(title.sort_title),
    titleAr: (title.title_ar as string | null) ?? null,
    summary: String(title.summary ?? ""),
    contentWarnings: (title.content_warnings as string | null) ?? null,
    analysisNotes: (title.analysis_notes as string | null) ?? null,
    curatorNotes: String(title.curator_notes ?? ""),
    releaseYear: number(title.release_year),
    format: title.format as "animated" | "live-action",
    isPrivate: Boolean(title.is_private),
    workflowStatus: title.workflow_status as WorkDocument["workflowStatus"],
    playbackPolicy: z.enum(["torrents-allowed", "files-only"]).parse(title.playback_policy),
    dubLanguages: z.array(z.string()).parse(title.dub_languages),
    languages: z.array(z.string()).parse(title.languages),
    dubbingNotes: String(title.dubbing_notes ?? ""),
    trailers: await sql<
      {
        id: string;
        youtube_video_id: string;
        title: string;
        language: string | null;
        is_primary: boolean;
        position: number;
      }[]
    >`select id,youtube_video_id,title,language,is_primary,position from title_trailers where title_id=${titleId} order by position,id`.then(
      (rows) =>
        rows.map((row) => ({
          id: row.id,
          youtubeVideoId: row.youtube_video_id,
          title: row.title,
          language: row.language,
          isPrimary: row.is_primary,
          position: row.position,
        })),
    ),
    qualityScore: Number(title.quality_score ?? 0),
    audience: title.audience as WorkDocument["audience"],
    age: title.age as WorkDocument["age"],
    sexualityRisk: title.sexuality_risk as WorkDocument["sexualityRisk"],
    behavioralRisk: title.behavioral_risk as WorkDocument["behavioralRisk"],
    theologyRisk: title.theology_risk as WorkDocument["theologyRisk"],
    tmdbId: number(title.tmdb_id),
    imdbId: (title.imdb_id as string | null) ?? null,
    anilistId: number(title.anilist_id),
    malId: number(title.mal_id),
    aliases: aliases.map((row) => row.title),
    trivia: trivia.map((row) => row.text),
    genres: genres.map((row) => row.slug),
    tones: tones.map((row) => row.slug),
    tags: tags.map((row) => row.slug),
    countries: countries.map((row) => row.slug),
    planets: planets.map((row) => row.slug),
    credits: credits.map((row) => ({
      entity: row.entity,
      role: row.role,
      languages: z.array(z.string()).parse(row.languages),
      isPrimary: row.is_primary,
      position: row.position,
    })),
    externalIds: externalIds.map((row) => ({
      provider: row.provider,
      externalId: row.external_id,
      url: row.url,
    })),
    relations: relations.map((row) => ({
      target: row.target,
      kind: row.kind as NonNullable<WorkDocument["relations"]>[number]["kind"],
      notes: row.notes,
    })),
    media: Object.fromEntries(media.map((row) => [row.role, row.path])),
    installments: installments.map((row) => ({
      id: String(row.id),
      kind: row.kind as "season" | "movie" | "special",
      position: Number(row.position),
      title: String(row.title),
      summary: String(row.summary ?? ""),
      status: row.status as "announced" | "airing" | "completed" | "unknown",
      releaseDate: (row.release_date as string | null) ?? null,
      runtimeMinutes: number(row.runtime_minutes),
      languages: z.array(z.string()).nullable().parse(row.languages),
      audienceOverride: (row.audience_override as string | null) ?? null,
      ageOverride: (row.age_override as string | null) ?? null,
      sexualityRiskOverride: (row.sexuality_risk_override as string | null) ?? null,
      behavioralRiskOverride: (row.behavioral_risk_override as string | null) ?? null,
      theologyRiskOverride: (row.theology_risk_override as string | null) ?? null,
      tmdbId: number(row.tmdb_id),
      imdbId: (row.imdb_id as string | null) ?? null,
      anilistId: number(row.anilist_id),
      malId: number(row.mal_id),
      score: {
        story: number(row.story),
        characters: number(row.characters),
        depth: number(row.depth),
        worldBuilding: number(row.world_building),
        originality: number(row.originality),
        craft: number(row.craft),
      },
      media: mediaByInstallment.get(String(row.id)) ?? {},
      episodes: (episodesByInstallment.get(String(row.id)) ?? []).map((episode) => ({
        id: String(episode.id),
        number: Number(episode.number),
        position: Number(episode.position),
        title: (episode.title as string | null) ?? null,
        summary: String(episode.summary ?? ""),
        releaseDate: (episode.release_date as string | null) ?? null,
        runtimeMinutes: number(episode.runtime_minutes),
        media: episodeMedia.get(String(episode.id)) ?? {},
      })),
    })),
    awards: awards.map((row) => ({
      id: String(row.id),
      ceremonyId: (row.ceremony_id as string | null) ?? null,
      position: Number(row.position),
      organization: String(row.organization_slug),
      category: String(row.category),
      year: number(row.year),
      result: row.result as "winner" | "nominee",
      installment: row.installment_id
        ? (positionById.get(String(row.installment_id)) ?? null)
        : null,
      isFeatured: Boolean(row.is_featured),
      sourceUrl: (row.source_url as string | null) ?? null,
      notes: (row.notes as string | null) ?? null,
    })),
  };
}
