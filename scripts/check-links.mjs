#!/usr/bin/env node
// Checks that each relative link in the tracked Markdown files points to a
// file or folder that exists. Web links, mail links and anchors in the same
// file are not checked.
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, realpathSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

// An inline link: [text](destination "title"). The destination can be in
// angle brackets; the title can use double quotes, single quotes or parentheses.
const LINK = /\[[^\]]*\]\(\s*(<[^>]*>|[^)\s]+)(?:\s+(?:"[^"]*"|'[^']*'|\([^)]*\)))?\s*\)/g;
// A reference definition: [label]: destination "title". The destination can be
// on the next line.
const DEFINITION = /^ {0,3}\[[^\]]+\]:\s*(<[^>]*>|\S+)?/;

function unwrap(target) {
  return target.startsWith("<") && target.endsWith(">") ? target.slice(1, -1) : target;
}

export function findBrokenLinks(root, files) {
  const broken = [];
  for (const file of files) {
    const lines = readFileSync(join(root, file), "utf8").split("\n");
    let inFence = false;
    let pendingDefinition = false;
    lines.forEach((text, index) => {
      if (/^\s*(```|~~~)/.test(text)) {
        inFence = !inFence;
        pendingDefinition = false;
        return;
      }
      if (inFence) return;
      const withoutCode = text.replace(/`[^`]*`/g, "");
      const targets = [];
      if (pendingDefinition) {
        const next = withoutCode.trim().match(/^(<[^>]*>|\S+)/);
        if (next) targets.push(next[1]);
        pendingDefinition = false;
      }
      const definition = withoutCode.match(DEFINITION);
      if (definition) {
        if (definition[1]) targets.push(definition[1]);
        else pendingDefinition = true;
      }
      for (const match of withoutCode.matchAll(LINK)) targets.push(match[1]);
      for (const raw of targets) {
        const target = unwrap(raw);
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
