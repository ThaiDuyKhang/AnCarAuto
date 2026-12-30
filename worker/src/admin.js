import { HttpError, bad, json, body, str, int, email, now, dayKey } from './util.js';
import { log } from './db.js';
import { currentUser, createUser, newCredentials, removeUser, publicUser, hasAdmin, adminSetup, adminLogin, adminLogout } from './auth.js';
import { getConfig, saveConfig, cleanPart, PART_NAMES } from './config.js';

const ROLES = ['user', 'editor', 'admin'];
const ONLINE = 6 * 60_000;

export async function admin(req, db, path) {
  const m = req.method;
  if (m !== 'GET') {
    // Chống trang lạ gửi hộ: ngoài SameSite=Strict còn đòi đúng Origin
    const o = req.headers.get('origin');
    if (o !== new URL(req.url).origin) throw new HttpError(403, 'Yêu cầu không đến từ trang admin');
  }
  if (path === '/state' && m === 'GET') {
    const u = await currentUser(req, db, true);
    if (u && u.role !== 'user') return json({ user: publicUser(u) });
    return json({ user: null, setup: !(await hasAdmin(db)) });
  }
  if (path === '/setup' && m === 'POST') return adminSetup(req, db, await body(req));
  if (path === '/login' && m === 'POST') return adminLogin(req, db, await body(req));
  if (path === '/logout' && m === 'POST') return adminLogout(req, db);

  const me = await currentUser(req, db, true);
  if (!me || me.role === 'user') throw new HttpError(401, 'Hãy đăng nhập trang admin');
  const onlyAdmin = () => { if (me.role !== 'admin') throw new HttpError(403, 'Chỉ quản trị viên làm được việc này'); };
  const q = new URL(req.url).searchParams;

  if (path === '/overview' && m === 'GET') return overview(db);
  if (path === '/config' && m === 'GET') return json(await getConfig(db, true));
  let x = path.match(/^\/config\/([a-z]+)$/);
  if (x && m === 'PUT') {
    const part = x[1];
    if (part === 'apk') onlyAdmin();
    const b = await body(req), cur = await getConfig(db, true);
    if (int(b.v, 0, 2e9, -1) !== cur.v) throw new HttpError(409, 'Người khác vừa đổi cấu hình. Tải lại trang rồi sửa tiếp.');
    const value = cleanPart(part, b.value);
    const next = await saveConfig(db, { ...cur, [part]: value }, me.name, part);
    await log(db, 'admin', 'info', `${me.name} đổi ${PART_NAMES[part]}`, 'Trang admin').run();
    return json(next);
  }
  if (path === '/history' && m === 'GET') {
    const { results } = await db.prepare('SELECT id, by_name, note, ts FROM config ORDER BY id DESC LIMIT 30').all();
    return json({ items: results.map((r) => ({ ...r, note: PART_NAMES[r.note] || r.note })) });
  }
  x = path.match(/^\/history\/(\d+)\/restore$/);
  if (x && m === 'POST') {
    onlyAdmin();
    const row = await db.prepare('SELECT json FROM config WHERE id=?').bind(Number(x[1])).first();
    if (!row) throw new HttpError(404, 'Không còn bản này');
    // Khôi phục giao diện và tính năng, giữ nguyên bản APK đang phát hành
    const cur = await getConfig(db, true);
    const next = await saveConfig(db, { ...JSON.parse(row.json), apk: cur.apk }, me.name, `khôi phục bản ${x[1]}`);
    await log(db, 'admin', 'info', `${me.name} khôi phục cấu hình bản ${x[1]}`, 'Trang admin').run();
    return json(next);
  }
  if (path === '/logs' && m === 'GET') return logs(db, q);
  if (path === '/devices' && m === 'GET') {
    const { results } = await db.prepare(
      `SELECT d.model, d.os, d.app, d.mode, d.watching, d.seen, u.name FROM devices d LEFT JOIN users u ON u.id = d.user_id ORDER BY d.seen DESC LIMIT 50`).all();
    return json({ items: results.map((d) => ({ ...d, online: d.seen > now() - ONLINE })) });
  }

  // ---- người dùng: chỉ quản trị viên ----
  if (path.startsWith('/users')) onlyAdmin();
  if (path === '/users' && m === 'GET') return users(db, q);
  if (path === '/users.csv' && m === 'GET') return usersCsv(db);
  if (path === '/users' && m === 'POST') {
    const b = await body(req), role = ROLES.includes(b.role) ? b.role : 'user';
    const u = await createUser(db, { mail: email(b.email), name: str(b.name, 60), key: b.key, role });
    await log(db, 'admin', 'info', `${me.name} thêm người dùng ${u.name}`, u.email).run();
    return json({ user: publicUser(u) }, 201);
  }
  x = path.match(/^\/users\/([0-9a-f]{24})$/);
  if (x) {
    const u = await db.prepare('SELECT * FROM users WHERE id=?').bind(x[1]).first();
    if (!u) throw new HttpError(404, 'Không thấy người dùng này');
    if (m === 'DELETE') {
      if (u.id === me.id) throw bad('Bạn không thể tự xoá mình');
      await removeUser(db, u.id);
      await log(db, 'admin', 'warn', `${me.name} xoá người dùng ${u.name}`, u.email).run();
      return json({ ok: true });
    }
    if (m === 'PATCH') {
      const b = await body(req), jobs = [], did = [];
      if (b.role !== undefined) {
        if (!ROLES.includes(b.role)) throw bad('Vai trò không đúng');
        if (u.id === me.id) throw bad('Bạn không thể tự đổi vai trò của mình');
        jobs.push(db.prepare('UPDATE users SET role=? WHERE id=?').bind(b.role, u.id)); did.push('đổi vai trò');
      }
      if (b.status !== undefined) {
        if (!['active', 'locked'].includes(b.status)) throw bad('Trạng thái không đúng');
        if (u.id === me.id) throw bad('Bạn không thể tự khoá mình');
        jobs.push(db.prepare('UPDATE users SET status=? WHERE id=?').bind(b.status, u.id));
        if (b.status === 'locked') jobs.push(db.prepare('DELETE FROM sessions WHERE user_id=?').bind(u.id));
        did.push(b.status === 'locked' ? 'khoá' : 'mở khoá');
      }
      if (b.key !== undefined) {
        const c = await newCredentials(b.key);
        jobs.push(db.prepare('UPDATE users SET salt=?, hash=? WHERE id=?').bind(c.salt, c.hash, u.id));
        jobs.push(db.prepare('DELETE FROM sessions WHERE user_id=? AND token<>?').bind(u.id, me.session));
        jobs.push(db.prepare("DELETE FROM user_data WHERE user_id=? AND kind='sources'").bind(u.id));
        jobs.push(db.prepare("DELETE FROM throttle WHERE key = ?1 OR substr(key, 1, length(?1) + 1) = ?1 || '|'").bind('login:' + u.email));
        did.push('đặt lại mật khẩu');
      }
      if (!jobs.length) throw bad('Không có gì để đổi');
      jobs.push(log(db, 'admin', 'info', `${me.name} ${did.join(', ')}: ${u.name}`, u.email));
      await db.batch(jobs);
      return json({ ok: true });
    }
  }
  throw new HttpError(404, 'Không có địa chỉ này');
}

async function overview(db) {
  const t = now(), days = [...Array(7)].map((_, i) => dayKey(t - (6 - i) * 86400_000));
  const r = await db.batch([
    db.prepare('SELECT COUNT(*) n, SUM(created > ?) week, SUM(status = ?) locked FROM users').bind(t - 7 * 86400_000, 'locked'),
    db.prepare('SELECT COUNT(*) n, SUM(seen > ?1) online, SUM(seen > ?1 AND watching = 1) watching, SUM(seen > ?1 AND mode = ?2) car FROM devices').bind(t - ONLINE, 'car'),
    db.prepare('SELECT day, metric, value FROM daily WHERE day >= ?').bind(days[0]),
    db.prepare('SELECT ts, type, level, msg, src FROM logs ORDER BY id DESC LIMIT 6'),
    db.prepare('SELECT app, COUNT(*) n FROM devices WHERE seen > ? GROUP BY app ORDER BY n DESC LIMIT 6').bind(t - 30 * 86400_000),
  ]);
  const daily = Object.fromEntries(days.map((d) => [d, {}]));
  for (const x of r[2].results) if (daily[x.day]) daily[x.day][x.metric] = x.value;
  return json({
    users: r[0].results[0], devices: r[1].results[0], days: days.map((d) => ({ day: d, ...daily[d] })),
    logs: r[3].results, versions: r[4].results, dbBytes: r[0].meta?.size_after || 0,
  });
}

async function logs(db, q) {
  const type = q.get('type') || '', before = int(q.get('before'), 0, Number.MAX_SAFE_INTEGER, 0);
  const cond = [], args = [];
  if (type === 'error') cond.push("level <> 'info'");
  else if (['play', 'crash', 'admin', 'login', 'user', 'system'].includes(type)) { cond.push('type = ?'); args.push(type); }
  if (before) { cond.push('id < ?'); args.push(before); }
  const { results } = await db.prepare(`SELECT * FROM logs ${cond.length ? 'WHERE ' + cond.join(' AND ') : ''} ORDER BY id DESC LIMIT 50`).bind(...args).all();
  return json({ items: results });
}

async function users(db, q) {
  const s = str(q.get('q'), 80), f = q.get('f') || '', page = int(q.get('page'), 1, 10000, 1), size = 20;
  const cond = [], args = [];
  if (s) { const k = `%${s.replace(/[\\%_]/g, '\\$&')}%`; cond.push("(u.email LIKE ? ESCAPE '\\' OR u.name LIKE ? ESCAPE '\\')"); args.push(k, k); }
  if (f === 'staff') cond.push("u.role <> 'user'");
  if (f === 'locked') cond.push("u.status = 'locked'");
  if (f === 'week') { cond.push('u.seen > ?'); args.push(now() - 7 * 86400_000); }
  const where = cond.length ? 'WHERE ' + cond.join(' AND ') : '';
  const [n, list] = await db.batch([
    db.prepare(`SELECT COUNT(*) n FROM users u ${where}`).bind(...args),
    db.prepare(`SELECT u.id,u.email,u.name,u.role,u.status,u.created,u.seen,u.sources,
      (SELECT COUNT(*) FROM sessions s WHERE s.user_id=u.id AND s.device<>'admin') devices
      FROM users u ${where} ORDER BY u.created DESC LIMIT ? OFFSET ?`).bind(...args, size, (page - 1) * size),
  ]);
  return json({ total: n.results[0].n, page, size, items: list.results });
}

async function usersCsv(db) {
  const { results } = await db.prepare('SELECT name,email,role,status,created,seen FROM users ORDER BY created DESC LIMIT 5000').all();
  // Ô bắt đầu bằng = + - @ có thể bị Excel hiểu là công thức
  const cell = (v) => { let s = String(v ?? ''); if (/^[=+\-@\t\r]/.test(s)) s = "'" + s; return `"${s.replace(/"/g, '""')}"`; };
  const d = (ms) => (ms ? new Date(ms + 7 * 3600_000).toISOString().slice(0, 16).replace('T', ' ') : '');
  const rows = [['Tên', 'Email', 'Vai trò', 'Trạng thái', 'Ngày tạo', 'Hoạt động'], ...results.map((u) => [u.name, u.email, u.role, u.status, d(u.created), d(u.seen)])];
  return new Response('\ufeff' + rows.map((r) => r.map(cell).join(',')).join('\r\n'), {
    headers: { 'content-type': 'text/csv; charset=utf-8', 'content-disposition': 'attachment; filename="nguoi-dung.csv"', 'cache-control': 'no-store' },
  });
}
