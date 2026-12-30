import { bad, str, int } from './util.js';

/** Cấu hình mặc định. App nhận bản này khi mở, nên đổi ở trang admin là mọi máy đổi theo, không cần APK mới. */
export const DEFAULTS = {
  look: {
    name: 'AnCarAuto', seed: '#FF8A34', font: 'roboto', radius: 20, dark: 'system',
    blocks: [
      { id: 'car', on: true }, { id: 'resume', on: true }, { id: 'fav', on: true }, { id: 'live', on: true },
      { id: 'movies', on: true }, { id: 'local', on: true },
    ],
  },
  flags: {
    live: true, movies: true, xtream: true, local: true, pip: true, background: true, car: true,
    register: true, guest: true, sync: true, errors: true, maintenance: false,
  },
  notice: { on: false, text: '', url: '' },
  sources: [],
  apk: { version: '', code: 0, url: '', sha256: '', size: 0, notes: '', date: '', minCode: 0, notify: true, rollout: 100 },
  support: { email: '', privacy: '' },
};
const BLOCKS = DEFAULTS.look.blocks.map((b) => b.id);

export function httpUrl(v, label, optional = true) {
  const s = str(v, 1000);
  if (!s && optional) return '';
  let u;
  try { u = new URL(s); } catch { throw bad(`${label}: đường dẫn chưa đúng`); }
  if (u.protocol !== 'https:' && u.protocol !== 'http:') throw bad(`${label}: chỉ nhận http hoặc https`);
  return u.href;
}

const PARTS = {
  look(v) {
    if (!/^#[0-9a-fA-F]{6}$/.test(v.seed || '')) throw bad('Màu chính chưa đúng');
    const seen = new Set();
    const blocks = (Array.isArray(v.blocks) ? v.blocks : [])
      .filter((b) => b && BLOCKS.includes(b.id) && !seen.has(b.id) && seen.add(b.id)).map((b) => ({ id: b.id, on: !!b.on }));
    for (const id of BLOCKS) if (!seen.has(id)) blocks.push({ id, on: false });
    const name = str(v.name, 30);
    if (!name) throw bad('Tên app không được để trống');
    return {
      name, seed: v.seed.toUpperCase(), font: v.font === 'inter' ? 'inter' : 'roboto', radius: int(v.radius, 0, 32, 20),
      dark: ['light', 'dark', 'system'].includes(v.dark) ? v.dark : 'system', blocks,
    };
  },
  flags: (v) => Object.fromEntries(Object.keys(DEFAULTS.flags).map((k) => [k, typeof v[k] === 'boolean' ? v[k] : DEFAULTS.flags[k]])),
  notice: (v) => ({ on: !!v.on, text: str(v.text, 200), url: httpUrl(v.url, 'Liên kết thông báo') }),
  sources: (v) => (Array.isArray(v) ? v : []).slice(0, 30).map((s) => {
    const name = str(s?.name, 60);
    if (!name) throw bad('Nguồn gợi ý cần có tên');
    return { name, url: httpUrl(s.url, name, false), note: str(s.note, 120) };
  }),
  apk(v) {
    const url = httpUrl(v.url, 'Đường dẫn APK');
    const sha = str(v.sha256, 64).toLowerCase();
    if (url && !url.startsWith('https://')) throw bad('Đường dẫn APK phải là https');
    if (sha && !/^[0-9a-f]{64}$/.test(sha)) throw bad('Mã SHA-256 phải có 64 ký tự hex');
    const code = int(v.code, 0, 2_000_000_000, 0), minCode = int(v.minCode, 0, 2_000_000_000, 0);
    if (url && (!code || !str(v.version))) throw bad('Cần nhập tên phiên bản và mã phiên bản');
    if (url && !sha) throw bad('Cần mã SHA-256 để app kiểm tra file tải về');
    if (minCode > code) throw bad('Bản tối thiểu không được cao hơn bản đang phát hành');
    return {
      version: str(v.version, 20), code, url, sha256: sha, size: int(v.size, 0, 2_000_000_000, 0), notes: str(v.notes, 1000),
      date: str(v.date, 10), minCode, notify: !!v.notify, rollout: int(v.rollout, 1, 100, 100),
    };
  },
  support: (v) => ({ email: str(v.email, 120), privacy: str(v.privacy, 5000) }),
};
export const PART_NAMES = { look: 'giao diện app', flags: 'tính năng', notice: 'thông báo', sources: 'nguồn gợi ý', apk: 'phiên bản APK', support: 'hỗ trợ' };
export function cleanPart(part, v) {
  if (!Object.hasOwn(PARTS, part)) throw bad('Không có mục cấu hình này');
  if (!v || typeof v !== 'object') throw bad('Dữ liệu cấu hình không đúng');
  return PARTS[part](v);
}

let cache = null;
const TTL = 30_000;
export async function getConfig(db, fresh = false) {
  if (!fresh && cache && cache.at > Date.now() - TTL) return cache.value;
  const row = await db.prepare('SELECT id, json FROM config ORDER BY id DESC LIMIT 1').first();
  const saved = row ? JSON.parse(row.json) : {};
  const value = { v: row?.id || 0 };
  for (const k of Object.keys(DEFAULTS)) {
    value[k] = Array.isArray(DEFAULTS[k]) ? saved[k] || [] : { ...DEFAULTS[k], ...(saved[k] || {}) };
  }
  cache = { at: Date.now(), value };
  return value;
}
export async function saveConfig(db, next, byName, note) {
  const { v, ...rest } = next;
  await db.prepare('INSERT INTO config (json,by_name,note,ts) VALUES (?,?,?,?)').bind(JSON.stringify(rest), byName, note, Date.now()).run();
  cache = null;
  return getConfig(db, true);
}
