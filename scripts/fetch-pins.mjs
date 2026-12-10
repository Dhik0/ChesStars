#!/usr/bin/env node
/**
 * 批量拉取 ban 位用的英雄贴图（Brawlify emoji/pin）到 .tmp/pins/{id}.png。
 *
 * 为什么用 emoji 而不是 borderless：
 *   排位 BP 界面里 ban 位显示的是英雄的 pin 表情图，和 public/brawlers 里的
 *   官方 2D 头像不是同一张画。拿 borderless 去匹配，无论怎么调都对不上。
 *
 * 源：https://cdn.brawlify.com/brawlers/emoji/{id}.png
 *
 * 注意：尾号 107 起（NORI / WENDY / COSMO / VINCE / THUNDER FROGS）CDN 上是
 * 低分辨率图（78~120px），这几张由 scripts/pin-sources/fankit/ 下的官方
 * Fan Kit 高清版覆盖，见 build-pin-features.py。
 *
 * 产物只作构建中间物，不进仓库；最终进仓库的是 public/pins/features.bin。
 *
 * 用法：node scripts/fetch-pins.mjs [--force]
 */
import { mkdir, readFile, writeFile, access } from 'node:fs/promises';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const META = join(ROOT, 'app', 'src', 'main', 'assets', 'data', 'brawl_meta.json');
const OUT = join(ROOT, '.tmp', 'pins');
const CDN = (id) => `https://cdn.brawlify.com/brawlers/emoji/${id}.png`;

const exists = async (p) => {
  try {
    await access(p);
    return true;
  } catch {
    return false;
  }
};

async function download(url, dest) {
  try {
    const res = await fetch(url, { headers: { 'User-Agent': 'brawl-draft-app/pin-fetcher' } });
    if (!res.ok) throw new Error(`${url} → HTTP ${res.status}`);
    const buf = Buffer.from(await res.arrayBuffer());
    await writeFile(dest, buf);
    return buf.length;
  } catch {
    // 某些环境（代理 / 受限网络）下 Node 的 fetch 连不上，退回系统 curl。
    // Windows 10+、macOS、主流 Linux 都自带 curl。
    execFileSync('curl', ['-sS', '--max-time', '30', '-o', dest, url]);
    return (await readFile(dest)).length;
  }
}

const main = async () => {
  const force = process.argv.includes('--force');
  const meta = JSON.parse(await readFile(META, 'utf8'));
  await mkdir(OUT, { recursive: true });

  let fetched = 0;
  let kept = 0;
  let total = 0;
  const failed = [];

  for (const b of meta.brawlers) {
    const dest = join(OUT, `${b.id}.png`);
    try {
      if (!force && (await exists(dest))) {
        kept += 1;
        total += (await readFile(dest)).length;
      } else {
        total += await download(CDN(b.id), dest);
        fetched += 1;
      }
    } catch (e) {
      failed.push(`${b.id} ${b.name}: ${e.message}`);
    }
  }

  console.log(`pin 贴图就绪：${meta.brawlers.length - failed.length}/${meta.brawlers.length}`);
  console.log(`  新下载 ${fetched} · 复用 ${kept} · 合计 ${(total / 1024).toFixed(0)}KB`);
  if (failed.length) {
    console.log('失败：');
    for (const f of failed) console.log('  ', f);
    process.exitCode = 1;
  }
};

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
