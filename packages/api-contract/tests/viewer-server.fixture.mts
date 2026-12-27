import assert from "node:assert/strict";

import type { ZodType } from "zod";

import {
  AwardsPageSchema,
  CatalogFiltersSchema,
  FacetCatalogSchema,
  EpisodesPageSchema,
  HomeFeedSchema,
  LoginResponseSchema,
  ServerInfoSchema,
  ServerMediaFilesSchema,
  ServerMediaPageSchema,
  WorkViewerStateSchema,
  WorkDetailSchema,
} from "../src/generated.ts";

const origin = process.env.NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN ?? "";
assert.match(origin, /^http:\/\/127\.0\.0\.1:[0-9]+$/);
const request = (path: string, init?: RequestInit) =>
  fetch(origin + path, { ...init, redirect: "error", signal: AbortSignal.timeout(10_000) });
async function json<T>(response: Response, schema: ZodType<T>): Promise<T> {
  assert.equal(response.status, 200);
  assert.match(response.headers.get("content-type") ?? "", /^application\/json\b/);
  return schema.parse(await response.json());
}
const info = await json(await request("/api/v1/server/info"), ServerInfoSchema);
assert.equal(info.serverId, "97900000-0000-4000-8000-000000000001");
assert.equal(info.capabilities?.torrentPlayback, undefined); // Strict older clients see the old shape.
const torrentInfo = await request("/api/v1/server/info", {
  headers: { Prefer: "include=torrent-playback" },
});
assert.match(torrentInfo.headers.get("vary") ?? "", /\bprefer\b/i);
assert.equal((await json(torrentInfo, ServerInfoSchema)).capabilities?.torrentPlayback, true);

const work = "97100000-0000-4000-8000-000000000001";
const statePath = `/api/v1/works/${work}/state`;
const mediaPath = `/api/v1/works/${work}/media`;
assert.equal((await request(mediaPath)).status, 401);

async function login(email: string) {
  return json(
    await request("/api/v1/auth/login", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ email, password: "demo12345" }),
    }),
    LoginResponseSchema,
  );
}
const member = await login("resume@demo.local");
const headers = { Authorization: `Bearer ${member.token}` };
const privateArtwork = "/api/v1/artwork/97300000-0000-4000-8000-000000000004";
const sharedArtwork = "/api/v1/artwork/97300000-0000-4000-8000-000000000001";
try {
  const awardsPath = "/api/v1/catalog/awards?slug=fixture-awards&year=2025";
  const plainAwards = await json(await request(awardsPath, { headers }), AwardsPageSchema);
  assert.equal(plainAwards.programs[0]?.entries[0]?.work, undefined);
  const expandedAwards = await request(awardsPath, {
    headers: { ...headers, Prefer: "include=award-work" },
  });
  assert.match(expandedAwards.headers.get("vary") ?? "", /\bprefer\b/i);
  const expandedEntry = (await json(expandedAwards, AwardsPageSchema)).programs[0]?.entries[0];
  assert.equal(expandedEntry?.workId, work);
  assert.equal(expandedEntry?.work?.id, work);
  assert.equal((await request("/api/v1/admin/media", { headers })).status, 403);
  assert.equal((await request(privateArtwork, { headers })).status, 404);
  const shared = await request(sharedArtwork, { headers });
  assert.equal(shared.status, 200);
  const sharedTag = shared.headers.get("etag");
  assert.ok(sharedTag);
  assert.ok((await shared.arrayBuffer()).byteLength > 0);
  const revalidated = await request(sharedArtwork, {
    headers: { ...headers, "If-None-Match": sharedTag },
  });
  assert.equal(revalidated.status, 304);
  assert.equal((await revalidated.arrayBuffer()).byteLength, 0);
  const artworkAdmin = await login("admin@demo.local");
  const artworkAdminHeaders = { Authorization: `Bearer ${artworkAdmin.token}` };
  try {
    const privateImage = await request(privateArtwork, { headers: artworkAdminHeaders });
    assert.equal(privateImage.status, 200);
    assert.match(privateImage.headers.get("cache-control") ?? "", /\bno-cache\b/);
    const privateTag = privateImage.headers.get("etag");
    assert.ok(privateTag);
    assert.ok((await privateImage.arrayBuffer()).byteLength > 0);
    const conditional = { "If-None-Match": privateTag };
    assert.equal((await request(privateArtwork, { headers: conditional })).status, 401);
    const denied = await request(privateArtwork, { headers: { ...headers, ...conditional } });
    assert.equal(denied.status, 404);
    assert.equal(denied.headers.get("etag"), null);
    const notModified = await request(privateArtwork, {
      headers: { ...artworkAdminHeaders, ...conditional },
    });
    assert.equal(notModified.status, 304);
    assert.equal((await notModified.arrayBuffer()).byteLength, 0);
  } finally {
    assert.equal(
      (await request("/api/v1/auth/logout", { method: "POST", headers: artworkAdminHeaders }))
        .status,
      204,
    );
  }
  const aliasQuery = new URLSearchParams({ q: "اِسفار الى القمر 2", sort: "title" });
  for (const includeAlias of [false, true]) {
    const browse = await request(`/api/v1/catalog/browse?${aliasQuery}`, {
      headers: includeAlias ? { ...headers, Prefer: "include=matched-alias" } : headers,
    });
    assert.equal(browse.status, 200);
    const page = await browse.json();
    assert.equal(page.items[0]?.work.id, work);
    assert.equal(page.items[0]?.matchedAlias, includeAlias ? "أَسفارٌ إلى القمر ٢" : undefined);
  }
  for (const includeWatch of [false, true]) {
    const watchHeaders = includeWatch ? { ...headers, Prefer: "include=watch-actions" } : headers;
    const episodeResponse = await request("/api/v1/catalog/episodes", { headers: watchHeaders });
    assert.match(episodeResponse.headers.get("vary") ?? "", /\bprefer\b/i);
    const episodes = await json(episodeResponse, EpisodesPageSchema);
    assert.ok(episodes.items.length > 0);
    for (const episode of episodes.items) {
      assert.equal(Object.hasOwn(episode, "hasLinkedFile"), includeWatch);
    }
    const homeResponse = await request("/api/v1/catalog/home", { headers: watchHeaders });
    assert.match(homeResponse.headers.get("vary") ?? "", /\bprefer\b/i);
    const home = await json(homeResponse, HomeFeedSchema);
    assert.ok(home.recentEpisodes?.length, "The fixture home feed must include recent episodes");
    for (const episode of home.recentEpisodes) {
      assert.equal(Object.hasOwn(episode, "hasLinkedFile"), includeWatch);
    }
  }
  const state = await json(await request(statePath, { headers }), WorkViewerStateSchema);
  assert.equal(state.workId, work);

  for (const contextual of [false, true]) {
    const catalogHeaders = contextual
      ? { ...headers, Prefer: "include=contextual-catalog" }
      : headers;
    async function catalog<T>(path: string, schema: ZodType<T>) {
      const response = await request(path, { headers: catalogHeaders });
      assert.match(response.headers.get("vary") ?? "", /\bprefer\b/i);
      return json(response, schema);
    }
    const filters = await catalog("/api/v1/catalog/filters", CatalogFiltersSchema);
    assert.ok(filters.planets.length > 0);
    for (const planet of filters.planets) {
      assert.equal(Object.hasOwn(planet, "artworkId"), contextual);
      assert.equal(Object.hasOwn(planet, "description"), contextual);
    }
    const detail = await catalog(`/api/v1/works/${work}`, WorkDetailSchema);
    assert.ok(detail.planets.length > 0);
    for (const planet of detail.planets) {
      assert.equal(Object.hasOwn(planet, "artworkId"), contextual);
    }
    const facets = await catalog("/api/v1/catalog/facets", FacetCatalogSchema);
    const studios = facets.groups.find((group) => group.key === "studios")?.options ?? [];
    assert.ok(studios.length > 0);
    for (const studio of studios) {
      assert.equal(Object.hasOwn(studio, "description"), contextual);
    }
  }

  const response = await request(`${mediaPath}?fixture=viewer-contract-query-marker`, { headers });
  assert.match(response.headers.get("cache-control") ?? "", /\bno-store\b/);
  const files = await json(response, ServerMediaFilesSchema);
  assert.ok(files.length > 0);
  for (const file of files) {
    assert.equal(file.workId, work);
    assert.equal(file.relativePath, null);
    assert.deepEqual(file.probeMetadata, {});
    assert.equal(file.trashExpiresAt, null);
  }

  const file = files.find((item) => item.byteSize === 10);
  assert.ok(file);
  const range = await request(`/api/v1/media/${file.id}/content`, {
    headers: { ...headers, Range: "bytes=2-5" },
  });
  assert.equal(range.status, 206);
  assert.equal(range.headers.get("content-range"), "bytes 2-5/10");
  assert.equal(range.headers.get("content-length"), "4");
  assert.equal(await range.text(), "2345");
} finally {
  assert.equal((await request("/api/v1/auth/logout", { method: "POST", headers })).status, 204);
}
const admin = await login("admin@demo.local");
const adminHeaders = { Authorization: `Bearer ${admin.token}` };
try {
  const { items } = await json(
    await request(`/api/v1/admin/media?workId=${work}`, { headers: adminHeaders }),
    ServerMediaPageSchema,
  );
  const file = items.find((item) => item.byteSize === 10);
  assert.ok(file);
  assert.equal(file.relativePath, "range.mp4");
  assert.deepEqual(file.probeMetadata, { fixturePrivateValue: "inventory-only" });
} finally {
  assert.equal(
    (await request("/api/v1/auth/logout", { method: "POST", headers: adminHeaders })).status,
    204,
  );
}
console.log("Rust HTTP responses match the viewer contract and redact inventory metadata");
