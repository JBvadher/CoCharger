#!/usr/bin/env node
// Cross-platform prerequisite check (Windows, macOS, Linux): node scripts/check-prerequisites.mjs
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
let failed = false;

function report(ok, label, detail) {
  console.log(`${ok ? 'OK  ' : 'FAIL'} ${label}${detail ? ` – ${detail}` : ''}`);
  if (!ok) failed = true;
}

// Node.js >= 22.12 (Vite 8 requirement)
const [major, minor] = process.versions.node.split('.').map(Number);
report(major > 22 || (major === 22 && minor >= 12), 'Node.js >= 22.12', `found ${process.versions.node}`);

// Java >= 21 (java -version prints to stderr)
const java = spawnSync('java', ['-version'], { encoding: 'utf8', shell: process.platform === 'win32' });
if (java.error || java.status !== 0) {
  report(false, 'Java >= 21', 'java not found on PATH (install a JDK 21)');
} else {
  const match = `${java.stderr}${java.stdout}`.match(/version "(\d+)/);
  report(Boolean(match) && Number(match[1]) >= 21, 'Java >= 21', match ? `found ${match[1]}` : 'could not read version');
}

report(existsSync(path.join(root, '.env')), '.env file at repository root', 'copy .env.example to .env');

process.exit(failed ? 1 : 0);
