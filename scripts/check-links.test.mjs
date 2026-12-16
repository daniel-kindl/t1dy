import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { findBrokenLinks } from "./check-links.mjs";

function fixture(files) {
  const root = mkdtempSync(join(tmpdir(), "check-links-"));
  for (const [path, text] of Object.entries(files)) {
    mkdirSync(join(root, path, ".."), { recursive: true });
    writeFileSync(join(root, path), text);
  }
  return root;
}

test("a link to an existing file passes", () => {
  const root = fixture({ "a.md": "[b](docs/b.md)\n", "docs/b.md": "# B\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md", "docs/b.md"]), []);
});

test("a link is resolved from the folder of its file", () => {
  const root = fixture({ "docs/a.md": "[spec](../SPEC.md)\n", "SPEC.md": "# S\n" });
  assert.deepEqual(findBrokenLinks(root, ["docs/a.md", "SPEC.md"]), []);
});

test("a link to a missing file fails with its file and line", () => {
  const root = fixture({ "a.md": "intro\n[x](missing.md#part)\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), [{ file: "a.md", line: 2, target: "missing.md#part" }]);
});

test("web links, mail links and anchors in the same file are not checked", () => {
  const root = fixture({ "a.md": "[w](https://example.com/x.md) [m](mailto:a@b.c) [h](#top)\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), []);
});

test("links in code spans and fenced code blocks are not checked", () => {
  const root = fixture({ "a.md": "`[x](gone.md)`\n```\n[y](gone.md)\n```\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), []);
});

test("a link with a title is resolved without the title", () => {
  const root = fixture({ "a.md": '[b](b.md "B file")\n', "b.md": "# B\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md", "b.md"]), []);
});

test("a reference-style link to a missing file fails at its definition", () => {
  const root = fixture({ "a.md": "See [the doc][doc].\n\n[doc]: missing.md\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), [{ file: "a.md", line: 3, target: "missing.md" }]);
});

test("a reference-style definition to an existing file or a web page passes", () => {
  const root = fixture({ "a.md": "[d][doc] [w][web]\n\n[doc]: b.md \"B\"\n[web]: https://example.com\n", "b.md": "# B\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md", "b.md"]), []);
});

test("a link with a single-quoted or parenthesized title is checked", () => {
  const root = fixture({ "a.md": "[x](missing.md 'T')\n[y](gone.md (T))\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), [
    { file: "a.md", line: 1, target: "missing.md" },
    { file: "a.md", line: 2, target: "gone.md" },
  ]);
});

test("a link in angle brackets is resolved without the brackets", () => {
  const root = fixture({ "a.md": "[s](<SPEC.md>)\n[t](<my file.md>)\n", "SPEC.md": "# S\n", "my file.md": "# M\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md", "SPEC.md", "my file.md"]), []);
});

test("a reference definition with its destination on the next line is checked", () => {
  const root = fixture({ "a.md": "[d][doc]\n\n[doc]:\n  missing.md\n" });
  assert.deepEqual(findBrokenLinks(root, ["a.md"]), [{ file: "a.md", line: 4, target: "missing.md" }]);
});
