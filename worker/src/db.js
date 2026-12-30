const SCHEMA = [
  `CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY, email TEXT NOT NULL UNIQUE, name TEXT NOT NULL, salt TEXT NOT NULL, hash TEXT NOT NULL,
    role TEXT NOT NULL DEFAULT 'user', status TEXT NOT NULL DEFAULT 'active',
    created INTEGER NOT NULL, seen INTEGER NOT NULL DEFAULT 0, sources INTEGER NOT NULL DEFAULT 0)`,
  `CREATE TABLE IF NOT EXISTS sessions (
    token TEXT PRIMARY KEY, user_id TEXT NOT NULL, device TEXT NOT NULL DEFAULT '', created INTEGER NOT NULL, expires INTEGER NOT NULL)`,
  `CREATE INDEX IF NOT EXISTS sessions_user ON sessions(user_id)`,
  // Mỗi loại dữ liệu của một người là MỘT dòng JSON, nên mỗi lần đồng bộ chỉ tốn tối đa 4 dòng ghi
  `CREATE TABLE IF NOT EXISTS user_data (
    user_id TEXT NOT NULL, kind TEXT NOT NULL, json TEXT NOT NULL, rev INTEGER NOT NULL DEFAULT 1, updated INTEGER NOT NULL,
    PRIMARY KEY (user_id, kind)) WITHOUT ROWID`,
  `CREATE TABLE IF NOT EXISTS devices (
    id TEXT PRIMARY KEY, user_id TEXT NOT NULL DEFAULT '', model TEXT NOT NULL DEFAULT '', os TEXT NOT NULL DEFAULT '',
    app TEXT NOT NULL DEFAULT '', code INTEGER NOT NULL DEFAULT 0, mode TEXT NOT NULL DEFAULT '', watching INTEGER NOT NULL DEFAULT 0,
    first INTEGER NOT NULL, seen INTEGER NOT NULL) WITHOUT ROWID`,
  `CREATE TABLE IF NOT EXISTS daily (
    day TEXT NOT NULL, metric TEXT NOT NULL, value INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (day, metric)) WITHOUT ROWID`,
  `CREATE TABLE IF NOT EXISTS logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, type TEXT NOT NULL, level TEXT NOT NULL, msg TEXT NOT NULL, src TEXT NOT NULL DEFAULT '')`,
  `CREATE TABLE IF NOT EXISTS config (
    id INTEGER PRIMARY KEY AUTOINCREMENT, json TEXT NOT NULL, by_name TEXT NOT NULL, note TEXT NOT NULL, ts INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS throttle (
    key TEXT PRIMARY KEY, n INTEGER NOT NULL, until INTEGER NOT NULL) WITHOUT ROWID`,
];

let ready = false;
/** Tự tạo bảng. Mỗi isolate chỉ hỏi D1 một lần; đã có bảng thì tốn đúng một truy vấn đọc. */
export async function ensureSchema(db) {
  if (ready) return;
  try {
    await db.prepare('SELECT 1 FROM throttle LIMIT 1').first();
  } catch (e) {
    if (!/no such table/i.test(String(e?.message))) throw e;
    await db.batch(SCHEMA.map((s) => db.prepare(s)));
  }
  ready = true;
}

export const log = (db, type, level, msg, src = '') =>
  db.prepare('INSERT INTO logs (ts,type,level,msg,src) VALUES (?,?,?,?,?)').bind(Date.now(), type, level, msg.slice(0, 300), src.slice(0, 120));

export const bump = (db, day, metric, by = 1) =>
  db.prepare('INSERT INTO daily (day,metric,value) VALUES (?,?,?) ON CONFLICT(day,metric) DO UPDATE SET value = value + excluded.value').bind(day, metric, by);

/** Chặn thử sai nhiều lần. Chỉ ghi D1 khi có lần sai. */
export async function throttled(db, key) {
  const r = await db.prepare('SELECT n, until FROM throttle WHERE key = ?').bind(key).first();
  return r ? { n: r.until > Date.now() ? r.n : 0, until: r.until } : { n: 0, until: 0 };
}
export async function strike(db, key, windowMs) {
  const t = Date.now();
  await db.prepare(
    `INSERT INTO throttle (key,n,until) VALUES (?1,1,?2)
     ON CONFLICT(key) DO UPDATE SET n = CASE WHEN until < ?3 THEN 1 ELSE n + 1 END, until = ?2`,
  ).bind(key, t + windowMs, t).run();
}

export async function cleanup(db) {
  const t = Date.now();
  const r = await db.batch([
    db.prepare('DELETE FROM logs WHERE ts < ?').bind(t - 14 * 86400_000),
    db.prepare('DELETE FROM sessions WHERE expires < ?').bind(t),
    db.prepare('DELETE FROM throttle WHERE until < ?').bind(t),
    db.prepare('DELETE FROM devices WHERE seen < ?').bind(t - 180 * 86400_000),
    db.prepare('DELETE FROM config WHERE id NOT IN (SELECT id FROM config ORDER BY id DESC LIMIT 30)'),
  ]);
  const n = r[0].meta?.changes || 0;
  if (n) await log(db, 'system', 'info', `Đã xoá ${n} dòng nhật ký cũ`, 'Tác vụ định kỳ').run();
}
