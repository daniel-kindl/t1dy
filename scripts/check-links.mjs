#!/usr/bin/env node
// Checks that each relative link in the tracked Markdown files points to a
// file or folder that exists. Web links, mail links and anchors in the same
// file are not checked.
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, realpathSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const LINK = /\[[^\]]*\]\(\s*([^)\s]+)(?:\s+"[^"]*")?\s*\)/g;
// A reference-style definition, for example `[doc]: docs/a.md "Title"`.
const DEFINITION = /^\s{0,3}\[[^\]]+\]:\s*<?([^\s>]+)>?/;

export function findBrokenLinks(root, files) {
  const broken = [];
  for (const file of files) {
    const lines = readFileSync(join(root, file), "utf8").split("\n");
    let inFence = false;
    lines.forEach((text, index) => {
      if (/^\s*(```|~~~)/.test(text)) {
        inFence = !inFence;
        return;
      }
      if (inFence) return;
      const withoutCode = text.replace(/`[^`]*`/g, "");
      const definition = withoutCode.match(DEFINITION);
      const targets = [...withoutCode.matchAll(LINK)].map((match) => match[1]);
      if (definition) targets.push(definition[1]);
      for (const target of targets) {
        if (/^[a-z][a-z0-9+.-]*:/i.test(target) || target.startsWith("#")) continue;
        const path = decodeURIComponent(target.split(/[?#]/)[0]);
        const resolved = path.startsWith("/") ? join(root, path) : resolve(root, dirname(file), path);
        if (!existsSync(resolved)) broken.push({ file, line: index + 1, target });
      }
    });
  }
  return broken;
}

function main() {
  const root = process.cwd();
  const files = execFileSync("git", ["ls-files", "-z", "*.md"], { cwd: root, encoding: "utf8" })
    .split("\0")
    .filter(Boolean);
  const broken = findBrokenLinks(root, files);
  for (const { file, line, target } of broken) console.error(`${file}:${line}: broken link ${target}`);
  if (broken.length > 0) process.exit(1);
  console.log(`PASS: ${files.length} Markdown files, no broken relative links`);
}

if (process.argv[1] && realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url))) {
  main();
}
