#!/usr/bin/env node
// Batch APK inspector — reads the core scanner out of ApkServerInspector.html
// so the browser tool and this CLI can never drift apart.
//
//   node tools/apk-server-inspect.mjs dist/*.apk
//   node tools/apk-server-inspect.mjs --json some.apk
//   node tools/apk-server-inspect.mjs --no-native some.apk

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const html = fs.readFileSync(path.join(here, 'ApkServerInspector.html'), 'utf8');
const core = /<script id="core">([\s\S]*?)<\/script>/.exec(html);
if (!core) {
  console.error('core script not found in ApkServerInspector.html');
  process.exit(1);
}
const scanner = new Function(core[1] + '\nreturn ApkScanner;')();

const args = process.argv.slice(2);
const asJson = args.includes('--json');
const scanNative = !args.includes('--no-native');
const targets = args.filter(a => !a.startsWith('--'));

if (!targets.length) {
  console.error('usage: node tools/apk-server-inspect.mjs [--json] [--no-native] <file.apk> [...]');
  process.exit(2);
}

let failed = false;
for (const target of targets) {
  let report;
  try {
    const bytes = new Uint8Array(fs.readFileSync(target));
    report = await scanner.scanApk(bytes, { name: path.basename(target), scanNative });
  } catch (err) {
    failed = true;
    console.error(`${target}: ${err.message}`);
    continue;
  }

  if (asJson) {
    console.log(JSON.stringify({ file: target, ...report }, null, 2));
    continue;
  }

  const b = report.build || {};
  console.log('');
  console.log(`${path.basename(target)}`);
  console.log(`  package   ${b.package || '?'}   ${b.versionName || '?'} (${b.versionCode != null ? b.versionCode : '?'})`);

  if (!report.keys.length) console.log('  key       (none found)');
  for (const k of report.keys) {
    console.log(`  key       ${k.bits}-bit  fingerprint ${k.fingerprint}  ${k.sources.join(', ')}`);
    if (k.classes.length) console.log(`            class ${k.classes.join(', ')}`);
  }

  const servers = report.hosts.filter(h => h.ports.length || h.keyLinked);
  if (!servers.length) console.log('  server    (none inferred)');
  for (const h of servers.slice(0, 10)) {
    const ports = h.ports.map(p => p.port + (p.score >= 10 ? '' : '?')).join(', ') || '-';
    const notes = [];
    if (h.keyLinked) notes.push('same class as key');
    if (h.ambiguous) notes.push('branch-dependent');
    console.log(`  server    ${h.host}  port ${ports}${notes.length ? '  (' + notes.join(', ') + ')' : ''}`);
  }
}

process.exit(failed ? 1 : 0);
