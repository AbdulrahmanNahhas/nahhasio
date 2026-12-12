/** Independent read-only catalog export and report oracle for bin/test-rust-catalog. */
import { writeFile } from "node:fs/promises";
import { dirname, basename } from "node:path";

import { openFixtureDatabase } from "./db";
import { reports } from "./reports";
import { workExport } from "./work-export";

const { DATABASE_URL, PGHOST, PGPORT, PGUSER } = process.env;
if (
  DATABASE_URL !== "postgresql:///nahhasio_test_rust_migrations" ||
  !PGHOST ||
  !/^\/tmp\/nahhasio-catalog\.[a-zA-Z0-9]+$/.test(PGHOST) ||
  PGPORT !== "25483" ||
  PGUSER !== "nahhasio_fixture"
) {
  throw new Error("Private parity fixture required");
}

const destination = process.argv[2];
if (
  !destination ||
  dirname(destination) !== PGHOST ||
  basename(destination) !== "node-export.json"
) {
  throw new Error("Private fixture output required");
}

const sql = openFixtureDatabase(PGHOST, Number(PGPORT), PGUSER);
try {
  const document = await workExport(sql, "Rust whole-work fixture");
  const results = Object.fromEntries(
    await Promise.all([...reports].map(async ([name, report]) => [name, await report(sql)])),
  );
  await writeFile(destination, JSON.stringify({ document, reports: results }));
} finally {
  await sql.end({ timeout: 5 });
}
