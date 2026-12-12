import { defineConfig } from "oxlint";

export default defineConfig({
  ignorePatterns: [".agents/**", ".claude/**", ".codex/**", ".tmp/**", "target/**"],
  plugins: ["typescript", "unicorn", "oxc", "import", "vitest", "promise", "node"],
  categories: {
    correctness: "error",
    suspicious: "error",
    perf: "warn",
  },
  rules: {
    "unicorn/filename-case": "off",
    "import/no-unassigned-import": "error",
    // Sequential awaits inside SQL transactions and the v1 import scripts are deliberate: row
    // order and foreign keys depend on the previous statement having committed.
    "no-await-in-loop": "off",
    // `.map((x) => ({ ...x, y }))` is the immutable idiom this codebase prefers; the in-place
    // mutation the rule suggests is a micro-optimisation that would hide aliasing bugs.
    "oxc/no-map-spread": "off",
  },
});
