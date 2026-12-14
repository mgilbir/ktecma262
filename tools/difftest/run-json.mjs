#!/usr/bin/env node
// Runs conformance/regexp-exec.json against this JavaScript engine's own RegExp.
//
//   node tools/difftest/run-json.mjs [conformance/regexp-exec.json]
//
// The reference consumer of the file: what the "semantics" lines in its header
// say, written out. A port to another language does the same loop with its own
// engine. Exits non-zero on any disagreement, and prints the first few.
//
// Against a node whose Unicode version is not the one the file names, \p{…}
// cases can legitimately differ; the oracle line says which version it was.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const file = process.argv[2] ?? path.join(ROOT, "conformance/regexp-exec.json");
const { oracle, cases, counts } = JSON.parse(fs.readFileSync(file, "utf8"));

if (cases.length !== counts.cases) throw new Error(`${cases.length} cases, header says ${counts.cases}`);

const failures = [];
for (const c of cases) {
  let re;
  try {
    re = new RegExp(c.pattern, c.flags);
  } catch (e) {
    if (!(e instanceof SyntaxError)) throw e;
    if (!c.syntaxError) failures.push({ c, got: "SyntaxError" });
    continue;
  }
  if (c.syntaxError) {
    failures.push({ c, got: "compiled" });
    continue;
  }
  re.lastIndex = 0;
  const m = re.exec(c.input);
  const got = m === null ? null : { index: m.index, captures: [...m].map((g) => (g === undefined ? null : g)) };
  if (JSON.stringify(got) !== JSON.stringify(c.match)) failures.push({ c, got });
}

console.log(`${cases.length} cases from ${oracle}, run on node ${process.version} (Unicode ${process.versions.unicode})`);
for (const { c, got } of failures.slice(0, 10)) {
  console.log(`  /${c.pattern}/${c.flags} on ${JSON.stringify(c.input)}: expected ${JSON.stringify(c.syntaxError ? "SyntaxError" : c.match)}, got ${JSON.stringify(got)}`);
}
console.log(`${failures.length} disagreements`);
process.exit(failures.length === 0 ? 0 : 1);
