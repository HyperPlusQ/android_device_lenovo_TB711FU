// parse-images.js - TB711FU official-image inspector (no extra deps, node >= 18).
// Usage: node parse-images.js [image-dir]
//   image-dir defaults to ../TB711_ZUXOS_2.5.11.118_Tool/image (official SPFT base).
// Scans: scatter sizes, boot/vendor_boot/init_boot headers, dtbo magic,
// vbmeta sizes, super LP partition names (first 512MB), sha256 of key images.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

const dir = process.argv[2] || 'TB711_ZUXOS_2.5.11.118_Tool/image';
const f = (n) => path.join(dir, n);
const exists = (n) => fs.existsSync(f(n));
const u32 = (b, o) => b.readUInt32LE(o);
function sha256(p) {
  const h = crypto.createHash('sha256');
  const fd = fs.openSync(p, 'r');
  const st = fs.fstatSync(fd);
  const buf = Buffer.alloc(8 * 1024 * 1024);
  let off = 0;
  while (off < st.size) {
    const len = Math.min(buf.length, st.size - off);
    fs.readSync(fd, buf, 0, len, off);
    h.update(buf.subarray(0, len));
    off += len;
  }
  fs.closeSync(fd);
  return { hex: h.digest('hex'), size: st.size };
}
function parseBoot(p) {
  const fd = fs.openSync(p, 'r');
  const h = Buffer.alloc(4096);
  fs.readSync(fd, h, 0, 4096, 0);
  fs.closeSync(fd);
  if (h.subarray(0, 8).toString() !== 'ANDROID!') throw new Error('bad boot magic');
  return {
    kernel_size: u32(h, 8), ramdisk_size: u32(h, 12), os_version: u32(h, 16),
    header_size: u32(h, 20), header_version: u32(h, 40),
  };
}
function parseVendorBoot(p) {
  const fd = fs.openSync(p, 'r');
  const h = Buffer.alloc(4096);
  fs.readSync(fd, h, 0, 4096, 0);
  fs.closeSync(fd);
  if (h.subarray(0, 8).toString() !== 'VNDRBOOT') throw new Error('bad vendor_boot magic');
  const cmd = h.subarray(28, 28 + 2048).toString('ascii').split('\0')[0];
  return {
    header_version: u32(h, 8), page_size: u32(h, 12),
    kernel_addr: '0x' + u32(h, 16).toString(16), ramdisk_addr: '0x' + u32(h, 20).toString(16),
    vendor_ramdisk_size: u32(h, 24), cmdline: cmd,
    tags_addr: '0x' + u32(h, 2076).toString(16), header_size: u32(h, 2096),
    dtb_size: u32(h, 2100), table_size: u32(h, 2112),
    entry_num: u32(h, 2116), entry_size: u32(h, 2120), bootconfig_size: u32(h, 2124),
  };
}
function bootconfigStrings(p) {
  // Bootconfig lives right after the DTB (~27MB in), not at EOF (file is zero-padded to 64MB).
  // Search the first 64MB for the fingerprint + hypervisor flag instead of reading the tail.
  const fd = fs.openSync(p, 'r');
  const st = fs.fstatSync(fd);
  const buf = Buffer.alloc(Math.min(st.size, 64 * 1024 * 1024));
  fs.readSync(fd, buf, 0, buf.length, 0);
  fs.closeSync(fd);
  const out = [];
  for (const key of ['ZUXOS_2.5.11', 'androidboot.hypervisor.protected_vm.supported', 'avbtool']) {
    const idx = buf.indexOf(key);
    if (idx < 0) { out.push(key + ': NOT FOUND'); continue; }
    const start = Math.max(0, idx - 80), end = Math.min(buf.length, idx + 160);
    out.push(buf.subarray(start, end).toString('ascii').split(/[^ -~]+/).filter((s) => s.length >= 4).join(' | ').slice(0, 220));
  }
  return out;
}
function scatterSuperSize() {
  const txt = fs.readFileSync(f('MT6991_Android_scatter.txt'), 'utf8');
  const m = txt.match(/partition_name:\s*super[\s\S]*?partition_size:\s*(0x[0-9a-fA-F]+)/);
  return m ? { hex: m[1], dec: parseInt(m[1], 16) } : null;
}
console.log('# TB711FU official image report - ' + dir);
for (const n of ['boot.img', 'vendor_boot.img', 'init_boot.img', 'dtbo.img', 'vbmeta.img', 'vbmeta_system.img', 'vbmeta_vendor.img', 'super.img']) {
  if (!exists(n)) { console.log(`- ${n}: MISSING`); continue; }
  const { hex, size } = sha256(f(n));
  console.log(`- ${n}: size=${size} sha256=${hex}`);
}
if (exists('boot.img')) console.log('boot header:', JSON.stringify(parseBoot(f('boot.img'))));
if (exists('vendor_boot.img')) console.log('vendor_boot header:', JSON.stringify(parseVendorBoot(f('vendor_boot.img'))));
if (exists('init_boot.img')) console.log('init_boot header:', JSON.stringify(parseBoot(f('init_boot.img'))));
if (exists('vendor_boot.img')) { console.log('vendor_boot bootconfig strings:'); for (const s of bootconfigStrings(f('vendor_boot.img'))) console.log('  ' + s.slice(0, 220)); }
try { console.log('scatter super:', JSON.stringify(scatterSuperSize())); } catch (e) { console.log('scatter: ' + e.message); }
// LP partition names from the start of super.img (sparse-aware enough for the LP metadata area).
try {
  const p = f('super.img');
  const fd = fs.openSync(p, 'r');
  const buf = Buffer.alloc(512 * 1024 * 1024);
  const n = fs.readSync(fd, buf, 0, buf.length, 0);
  fs.closeSync(fd);
  const names = ['system_a', 'system_ext_a', 'vendor_a', 'product_a', 'odm_a', 'odm_dlkm_a', 'system_dlkm_a', 'vendor_dlkm_a'];
  const view = buf.subarray(0, n);
  console.log('super LP names (first 512MB): ' + names.map((x) => `${x}=${view.indexOf(x) >= 0}`).join(' '));
} catch (e) { console.log('super scan: ' + e.message); }
console.log('# Suggested BoardConfig: SUPER=24696061952 MAIN=24691867648, drop odm, AVB patch 2026-10-24.');
