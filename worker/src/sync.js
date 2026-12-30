import { json, str, int, now, dayKey, HttpError } from './util.js';
import { log, bump } from './db.js';
import { getConfig } from './config.js';
import { currentUser, requireUser, publicUser } from './auth.js';

const LIMITS = { sources: 30, favs: 500, history: 200, settings: 60 };
const TOMB_MS = 60 * 86400_000;

/** Gộp theo từng mục, mục có thời điểm sửa (t) mới hơn thì thắng. Mục xoá giữ dấu d=1 trong 60 ngày. */
export function merge(kind, a, b, t = now()) {
  const out = { ...a };
  for (const [id, v] of Object.entries(b)) {
    if (!id || id.length > 80 || id === '__proto__' || !v || typeof v !== 'object') continue;
    const item = { ...v, t: int(v.t, 0, t + 60_000, 0) };
    if (!Object.hasOwn(out, id) || item.t > out[id].t) out[id] = item;
  }
  let list = Object.entries(out).filter(([, v]) => !v.d || v.t > t - TOMB_MS);
  if (list.length > LIMITS[kind]) list = list.sort((x, y) => (x[1].d || 0) - (y[1].d || 0) || y[1].t - x[1].t).slice(0, LIMITS[kind]);
  return Object.fromEntries(list);
}

/** POST /api/sync {rev:{kind:n}, data:{kind:{id:item}}} → chỉ trả về loại dữ liệu có thay đổi. */
export async function sync(req, db, b) {
  const u = await requireUser(req, db);
  if (!(await getConfig(db)).flags.sync) throw new HttpError(403, 'Đồng bộ đang tạm tắt');
  const known = b.rev && typeof b.rev === 'object' ? b.rev : {};
  const incoming = b.data && typeof b.data === 'object' ? b.data : {};
  const out = {}, rev = {};
  for (let attempt = 0; attempt < 3; attempt++) {
    const { results } = await db.prepare('SELECT kind, json, rev FROM user_data WHERE user_id = ?').bind(u.id).all();
    const cur = Object.fromEntries(results.map((r) => [r.kind, r]));
    const writes = [], t = now();
    for (const kind of Object.keys(LIMITS)) {
      const row = cur[kind], push = incoming[kind];
      rev[kind] = row?.rev || 0; delete out[kind];
      if (push && typeof push === 'object' && Object.keys(push).length) {
        const text = JSON.stringify(merge(kind, row ? JSON.parse(row.json) : {}, push, t));
        if (text.length > 400_000) throw new HttpError(413, 'Dữ liệu đồng bộ quá lớn');
        if (text !== row?.json) {
          rev[kind] = (row?.rev || 0) + 1;
          writes.push(db.prepare(
            `INSERT INTO user_data (user_id,kind,json,rev,updated) VALUES (?1,?2,?3,?4,?5)
             ON CONFLICT(user_id,kind) DO UPDATE SET json=?3, rev=?4, updated=?5 WHERE user_data.rev = ?4 - 1`,
          ).bind(u.id, kind, text, rev[kind], t));
          if (kind === 'sources') {
            const n = Object.values(JSON.parse(text)).filter((x) => !x.d).length;
            writes.push(db.prepare('UPDATE users SET sources=? WHERE id=?').bind(n, u.id));
          }
          out[kind] = text;
          continue;
        }
      }
      if (row && Number(known[kind] || 0) !== row.rev) out[kind] = row.json;
    }
    if (!writes.length) break;
    const res = await db.batch(writes);
    if (res.every((r) => r.meta.changes > 0)) break; // máy khác vừa ghi xen vào → đọc lại rồi gộp lại
    if (attempt === 2) throw new HttpError(409, 'Máy khác đang đồng bộ, sẽ thử lại sau');
  }
  const data = Object.fromEntries(Object.entries(out).map(([k, v]) => [k, JSON.parse(v)]));
  return json({ rev, data, time: now(), user: publicUser(u) });
}

/**
 * POST /api/ping: app gửi lúc mở và mỗi 5 phút khi đang xem.
 * Chỉ gồm loại máy, phiên bản, số giây xem, số lượt phát và lỗi. Không gửi tên kênh hay đường dẫn nguồn.
 */
export async function ping(req, db, b) {
  const id = str(b.id, 40);
  if (!/^[0-9a-f]{32}$/.test(id)) throw new HttpError(400, 'Mã máy không hợp lệ');
  const u = await currentUser(req, db);
  const t = now(), day = dayKey(t);
  const old = await db.prepare('SELECT seen, user_id FROM devices WHERE id=?').bind(id).first();
  const jobs = [db.prepare(
    `INSERT INTO devices (id,user_id,model,os,app,code,mode,watching,first,seen) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?9)
     ON CONFLICT(id) DO UPDATE SET user_id=?2, model=?3, os=?4, app=?5, code=?6, mode=?7, watching=?8, seen=?9`,
  ).bind(id, u?.id || '', str(b.model, 60), str(b.os, 30), str(b.app, 20), int(b.code, 0, 2e9), b.mode === 'car' ? 'car' : 'phone', b.watching ? 1 : 0, t)];
  if (!old) jobs.push(bump(db, day, 'newDevice'));
  if (!old || dayKey(old.seen) !== day) {
    jobs.push(bump(db, day, 'active'));
    if (u) jobs.push(db.prepare('UPDATE users SET seen=? WHERE id=?').bind(t, u.id));
  }
  // Không tin số máy gửi: mỗi lần tối đa 15 phút
  const watch = int(b.watch, 0, 900), plays = int(b.plays, 0, 200), fails = int(b.fails, 0, plays);
  if (watch) jobs.push(bump(db, day, 'watch', watch));
  if (plays) jobs.push(bump(db, day, 'plays', plays));
  if (fails) jobs.push(bump(db, day, 'fails', fails));
  const cfg = await getConfig(db);
  if (cfg.flags.errors && Array.isArray(b.errors)) {
    for (const e of b.errors.slice(0, 3)) {
      const type = e?.type === 'crash' ? 'crash' : 'play', msg = str(e?.msg, 200);
      // Bỏ đường dẫn khỏi nội dung lỗi để không lưu nguồn của người dùng
      if (msg) jobs.push(log(db, type, type === 'crash' ? 'error' : 'warn', msg.replace(/[a-z]+:\/\/\S+/gi, '[đường dẫn]'), `${str(b.model, 40)}, bản ${str(b.app, 12)}`));
    }
  }
  await db.batch(jobs);
  return json({ v: cfg.v });
}
