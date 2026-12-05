import assert from "node:assert/strict";

import {
  LoginResponseSchema,
  ServerInfoSchema,
  ServerMediaFilesSchema,
  ServerMediaPageSchema,
  WorkViewerStateSchema,
} from "../src/generated.ts";

const origin = process.env.NAHHASIO_COMPOSE_VIEWER_TEST_ORIGIN ?? "";
assert.match(origin, /^http:\/\/127\.0\.0\.1:[0-9]+$/);
const request = (path: string, init?: RequestInit) =>
  fetch(origin + path, { ...init, redirect: "error", signal: AbortSignal.timeout(10_000) });
async function json(response: Response, status = 200): Promise<unknown> {
  assert.equal(response.status, status);
  assert.match(response.headers.get("content-type") ?? "", /^application\/json\b/);
  return response.json();
}
const info = ServerInfoSchema.parse(await json(await request("/api/v1/server/info")));
assert.equal(info.serverId, "97900000-0000-4000-8000-000000000001");

const work = "97100000-0000-4000-8000-000000000001";
const statePath = `/api/v1/works/${work}/state`;
const mediaPath = `/api/v1/works/${work}/media`;
assert.equal((await request(mediaPath)).status, 401);

async function login(email: string) {
  return LoginResponseSchema.parse(
    await json(
      await request("/api/v1/auth/login", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ email, password: "demo12345" }),
      }),
    ),
  );
}
const member = await login("resume@demo.local");
const headers = { Authorization: `Bearer ${member.token}` };
try {
  assert.equal((await request("/api/v1/admin/media", { headers })).status, 403);
  const state = WorkViewerStateSchema.parse(await json(await request(statePath, { headers })));
  assert.equal(state.workId, work);

  const response = await request(`${mediaPath}?fixture=viewer-contract-query-marker`, { headers });
  assert.match(response.headers.get("cache-control") ?? "", /\bno-store\b/);
  const files = ServerMediaFilesSchema.parse(await json(response));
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
  const { items } = ServerMediaPageSchema.parse(
    await json(await request(`/api/v1/admin/media?workId=${work}`, { headers: adminHeaders })),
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
