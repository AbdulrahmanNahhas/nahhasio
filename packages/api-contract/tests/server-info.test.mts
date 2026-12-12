import assert from "node:assert/strict";
import { test } from "node:test";

import { ServerInfoSchema } from "../src/generated.ts";

test("server info accepts advertised capabilities and older servers without them", () => {
  const info = { product: "nahhasio", name: "Development", version: "0.1.2", apiVersion: 1 };
  assert.equal(ServerInfoSchema.safeParse(info).success, true);
  assert.deepEqual(
    ServerInfoSchema.parse({
      ...info,
      capabilities: { artworkVariants: true, rememberedAccounts: true },
    }).capabilities,
    { artworkVariants: true, rememberedAccounts: true },
  );
  assert.equal(
    ServerInfoSchema.safeParse({ ...info, capabilities: { artworkVariants: "true" } }).success,
    false,
  );
  for (const storedMedia of [true, false]) {
    assert.equal(
      ServerInfoSchema.parse({
        ...info,
        capabilities: { artworkVariants: true, rememberedAccounts: true, storedMedia },
      }).capabilities?.storedMedia,
      storedMedia,
    );
  }
});
