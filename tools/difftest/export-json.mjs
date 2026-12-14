#!/usr/bin/env node
// Exports the recorded differential corpus as language-neutral JSON, so other
// implementations — JavaScript itself, Swift, a Python port — can run exactly
// the conformance cases this engine runs.
//
//   node tools/difftest/export-json.mjs [DiffFixture.kt] [output.json]
//
// Defaults: src/commonTest/kotlin/io/github/mgilbir/ecma262/DiffFixture.kt and
// conformance/regexp-exec.json.
//
// It reads the committed Kotlin fixture rather than asking node again. The
// fixture is the recording: what node answered, on the node it names. Exporting
// it means the JSON holds the same cases and the same answers by construction,
// and no node of the right Unicode version is needed to produce it. Run it after
// every regeneration of the fixture; RegExpConformanceJsonTest fails until you
// do.
//
// One case per line, so a regeneration diffs as the cases that changed. Strings
// are JSON strings; JSON.stringify writes a lone surrogate as a \uXXXX escape, so
// nothing is lost in the file, but a reader whose string type cannot hold one
// (Swift's String, for one) replaces it with U+FFFD. Those cases carry
// "wellFormed": false so such a reader can skip them rather than fail them.

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const IN = process.argv[2] ?? path.join(ROOT, "src/commonTest/kotlin/io/github/mgilbir/ecma262/DiffFixture.kt");
const OUT = process.argv[3] ?? path.join(ROOT, "conformance/regexp-exec.json");

const SYNTAX_ERROR = -2;
const NO_MATCH = -1;

const src = fs.readFileSync(IN, "utf8");

function constant(name) {
  const m = src.match(new RegExp(`internal const val ${name}: \\w+ = (.*)$`, "m"));
  if (!m) throw new Error(`no ${name} in ${IN}`);
  return m[1];
}
const oracle = JSON.parse(constant("ORACLE")); // a Kotlin string with no escapes is a JSON string
const caseCount = Number(constant("CASE_COUNT"));
if (Number(constant("SYNTAX_ERROR")) !== SYNTAX_ERROR || Number(constant("NO_MATCH")) !== NO_MATCH) {
  throw new Error("the fixture's sentinels changed; update this exporter");
}

// The chunks, in order. gen-fixture.mjs escapes exactly three characters in
// them — `"`, `\` and `$` — so those are the only Kotlin escapes to undo.
const chunks = [...src.matchAll(/^ {4}private const val C(\d+): String = "((?:[^"\\]|\\.)*)"$/gm)];
chunks.forEach((m, i) => {
  if (Number(m[1]) !== i) throw new Error(`chunk C${m[1]} found where C${i} was expected`);
});
const transport = chunks.map((m) => m[2].replace(/\\(["\\$])/g, "$1")).join("");

// Undoes gen-fixture.mjs's ASCII transport: `\\` is a backslash, `\XXXX` a code unit.
let blob = "";
for (let i = 0; i < transport.length; ) {
  if (transport[i] !== "\\") {
    blob += transport[i++];
  } else if (transport[i + 1] === "\\") {
    blob += "\\";
    i += 2;
  } else {
    blob += String.fromCharCode(parseInt(transport.slice(i + 1, i + 5), 16));
    i += 5;
  }
}

// The blob itself: mirrors the parser in DiffFixture.kt.
const cases = [];
{
  let i = 0;
  const readInt = (terminator) => {
    const end = blob.indexOf(terminator, i);
    const v = Number(blob.slice(i, end));
    i = end + 1;
    return v;
  };
  const readString = () => {
    if (blob[i] === "N") {
      i++;
      return null;
    }
    const len = readInt(":");
    const v = blob.slice(i, i + len);
    i += len;
    return v;
  };
  while (i < blob.length) {
    const index = readInt(",");
    const groupCount = readInt(",");
    const pattern = readString();
    const flags = readString();
    const input = readString();
    const groups = [];
    for (let g = 0; g < groupCount; g++) groups.push(readString());
    cases.push({ pattern, flags, input, index, groups });
  }
}
if (cases.length !== caseCount) {
  throw new Error(`decoded ${cases.length} cases, but the fixture says ${caseCount}`);
}

const isWellFormed = (c) =>
  [c.pattern, c.flags, c.input, ...c.groups].every((s) => s === null || s.isWellFormed());

function jsonCase(c) {
  const o = { pattern: c.pattern, flags: c.flags };
  if (c.index === SYNTAX_ERROR) {
    o.syntaxError = true;
  } else {
    o.input = c.input;
    o.match = c.index === NO_MATCH ? null : { index: c.index, captures: c.groups };
  }
  if (!isWellFormed(c)) o.wellFormed = false;
  return JSON.stringify(o);
}

const header = {
  format: 1,
  description:
    "ECMA-262 RegExp conformance cases, each with the exact result node produced. " +
    "Exported from the differential corpus of https://github.com/mgilbir/ktecma262 " +
    "by tools/difftest/export-json.mjs; do not edit.",
  oracle,
  semantics: [
    "Construct the RegExp from pattern and flags.",
    "If syntaxError is true, construction must throw a SyntaxError; the case has no input.",
    "Otherwise set lastIndex to 0 and call exec(input) once.",
    "match null: exec returned null.",
    "Otherwise match.index is the index of the match and match.captures the array exec returned: " +
      "captures[0] the whole match, captures[n] group n, null for a group that did not participate.",
    "Indices are UTF-16 code unit offsets.",
    "wellFormed false: at least one string in the case contains a lone surrogate.",
  ],
  excluded:
    "Cases that hit three known V8 defects are not in the corpus, since node's answer there is not the " +
    "specification's: see hasSingleCharQuotedString, hasModifierWithWordEscape and hasEndAnchorAstralMiss " +
    "in tools/difftest/corpus.mjs.",
  counts: {
    cases: cases.length,
    match: cases.filter((c) => c.index >= 0).length,
    noMatch: cases.filter((c) => c.index === NO_MATCH).length,
    syntaxError: cases.filter((c) => c.index === SYNTAX_ERROR).length,
    notWellFormed: cases.filter((c) => !isWellFormed(c)).length,
  },
};

const headerLines = Object.entries(header)
  .map(([k, v]) => `  ${JSON.stringify(k)}: ${JSON.stringify(v)},`)
  .join("\n");
const json = `{\n${headerLines}\n  "cases": [\n${cases.map((c) => "    " + jsonCase(c)).join(",\n")}\n  ]\n}\n`;
JSON.parse(json); // a malformed file is a bug here; fail now, not in a consumer

fs.mkdirSync(path.dirname(OUT), { recursive: true });
fs.writeFileSync(OUT, json);
console.log(`wrote ${path.relative(process.cwd(), OUT)} from ${path.relative(process.cwd(), IN)}`);
console.log(`  oracle: ${oracle}`);
console.log(`  ${JSON.stringify(header.counts)}`);
console.log(`  ${(fs.statSync(OUT).size / 1024).toFixed(0)} KiB`);
