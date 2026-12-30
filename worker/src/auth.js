import { HttpError, bad, json, sha256, randomHex, same, str, email, authKey, clientIp, now, dayKey } from './util.js';
import { log, bump, throttled, strike } from './db.js';
import { getConfig } from './config.js';

const SESSION_MS = 180 * 86400_000;
const ADMIN_MS = 14 * 86400_000;
const LOCK_MS = 15 * 60_000;
export const COOKIE = 'aca_admin';

const hashKey = (salt, key) => sha256(`${salt}:${key}`);
export const publicUser = (u) => ({ id: u.id, email: u.email, name: u.name, role: u.role });

export async function newCredentials(key) {
  const salt = randomHex(16);
  return { salt, hash: await hashKey(salt, authKey(key)) };
}

export async function createUser(db, { mail, name, key, role = 'user' }) {
  const c = await newCredentials(key);
  const u = { id: randomHex(12), email: mail, name: name || mail.split('@')[0], role, created: now() };
  try {
    await db.prepare('INSERT INTO users (id,email,name,salt,hash,role,created,seen) VALUES (?,?,?,?,?,?,?,?)')
      .bind(u.id, u.email, u.name, c.salt, c.hash, role, u.created, u.created).run();
  } catch (e) {
    if (/UNIQUE/i.test(String(e?.message))) throw new HttpError(409, 'Email này đã có tài khoản');
    throw e;
  }
  return u;
}

async function openSession(db, userId, device, ms) {
  const token = randomHex(32);
  await db.prepare('INSERT INTO sessions (token,user_id,device,created,expires) VALUES (?,?,?,?,?)')
    .bind(await sha256(token), userId, device, now(), now() + ms).run();
  return token;
}

/** Người dùng của request, hoặc null. App gửi Bearer; trang admin dùng cookie. */
export async function currentUser(req, db, viaCookie = false) {
  let token = '';
  if (viaCookie) token = (req.headers.get('cookie') || '').match(/(?:^|;\s*)aca_admin=([0-9a-f]{64})/)?.[1] || '';
  else token = (req.headers.get('authorization') || '').match(/^Bearer ([0-9a-f]{64})$/)?.[1] || '';
  if (!token) return null;
  const hash = await sha256(token);
  const u = await db.prepare(
    `SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ? AND s.expires > ?`,
  ).bind(hash, now()).first();
  if (!u || u.status !== 'active') return null;
  return { ...u, session: hash };
}
export async function requireUser(req, db) {
  const u = await currentUser(req, db);
  if (!u) throw new HttpError(401, 'Phiên đăng nhập đã hết, hãy đăng nhập lại');
  return u;
}

async function verify(req, db, b) {
  const mail = email(b.email), key = authKey(b.key);
  // Khoá theo cặp email + mạng, để người lạ gõ sai không khoá được tài khoản của bạn ở mạng khác
  const ip = (await sha256(clientIp(req))).slice(0, 24);
  const ipKey = 'ip:' + ip, allKey = `login:${mail}`, mailKey = `${allKey}|${ip}`;
  const [a, i, g] = await Promise.all([throttled(db, mailKey), throttled(db, ipKey), throttled(db, allKey)]);
  if (a.n >= 5 || i.n >= 30 || g.n >= 100) throw new HttpError(429, 'Sai quá nhiều lần. Hãy thử lại sau 15 phút.');
  const u = await db.prepare('SELECT * FROM users WHERE email = ?').bind(mail).first();
  // Email không tồn tại vẫn băm như thường để không lộ email nào đã đăng ký
  const h = await hashKey(u?.salt || '00', key);
  if (!u || !same(h, u.hash)) {
    await strike(db, mailKey, LOCK_MS); await strike(db, ipKey, LOCK_MS); await strike(db, allKey, LOCK_MS);
    const jobs = [bump(db, dayKey(), 'badLogin')];
    if (a.n + 1 === 5) jobs.push(log(db, 'login', 'error', 'Sai mật khẩu 5 lần, tạm khoá 15 phút', mail));
    await db.batch(jobs);
    throw new HttpError(401, 'Email hoặc mật khẩu chưa đúng');
  }
  if (u.status !== 'active') throw new HttpError(403, 'Tài khoản đang bị khoá');
  if (a.n) await db.prepare('DELETE FROM throttle WHERE key = ?').bind(mailKey).run();
  return u;
}

export async function register(req, db, b) {
  const cfg = await getConfig(db);
  if (!cfg.flags.register) throw new HttpError(403, 'Hiện chưa nhận đăng ký mới');
  const mail = email(b.email), name = str(b.name, 60);
  const ipKey = 'reg:' + (await sha256(clientIp(req))).slice(0, 24);
  if ((await throttled(db, ipKey)).n >= 5) throw new HttpError(429, 'Mạng này đã tạo nhiều tài khoản. Hãy thử lại vào ngày mai.');
  const u = await createUser(db, { mail, name, key: b.key });
  await strike(db, ipKey, 86400_000);
  await db.batch([bump(db, dayKey(), 'register'), log(db, 'user', 'info', `${u.name} tạo tài khoản mới`, mail)]);
  return json({ token: await openSession(db, u.id, str(b.device, 80), SESSION_MS), user: publicUser(u) }, 201);
}
export async function login(req, db, b) {
  const u = await verify(req, db, b);
  return json({ token: await openSession(db, u.id, str(b.device, 80), SESSION_MS), user: publicUser(u) });
}
export async function logout(req, db) {
  const u = await currentUser(req, db);
  if (u) await db.prepare('DELETE FROM sessions WHERE token = ?').bind(u.session).run();
  return json({ ok: true });
}
/** Đổi mật khẩu: các máy khác bị đăng xuất; nguồn phát mã hoá bằng khoá cũ bị bỏ, app sẽ gửi lại bằng khoá mới. */
export async function changePassword(req, db, b) {
  const u = await requireUser(req, db);
  const cur = await hashKey(u.salt, authKey(b.oldKey));
  if ((await throttled(db, 'login:' + u.email)).n >= 5) throw new HttpError(429, 'Sai quá nhiều lần. Hãy thử lại sau 15 phút.');
  if (!same(cur, u.hash)) { await strike(db, 'login:' + u.email, LOCK_MS); throw new HttpError(401, 'Mật khẩu hiện tại chưa đúng'); }
  const c = await newCredentials(b.newKey);
  await db.batch([
    db.prepare('UPDATE users SET salt=?, hash=? WHERE id=?').bind(c.salt, c.hash, u.id),
    db.prepare('DELETE FROM sessions WHERE user_id=? AND token<>?').bind(u.id, u.session),
    db.prepare("DELETE FROM user_data WHERE user_id=? AND kind='sources'").bind(u.id),
  ]);
  return json({ ok: true });
}
export async function deleteAccount(req, db, b) {
  const u = await requireUser(req, db);
  if (u.role === 'admin') throw bad('Tài khoản quản trị không tự xoá được trong app');
  if (!same(await hashKey(u.salt, authKey(b.key)), u.hash)) throw new HttpError(401, 'Mật khẩu chưa đúng');
  await removeUser(db, u.id);
  return json({ ok: true });
}
export const removeUser = (db, id) => db.batch([
  db.prepare('DELETE FROM sessions WHERE user_id=?').bind(id),
  db.prepare('DELETE FROM user_data WHERE user_id=?').bind(id),
  db.prepare("UPDATE devices SET user_id='' WHERE user_id=?").bind(id),
  db.prepare('DELETE FROM users WHERE id=?').bind(id),
]);

// ---------------- trang admin ----------------
const cookie = (req, value, age) =>
  `${COOKIE}=${value}; Path=/api/admin; HttpOnly; SameSite=Strict; Max-Age=${age}${new URL(req.url).protocol === 'https:' ? '; Secure' : ''}`;

export const hasAdmin = async (db) => !!(await db.prepare("SELECT 1 x FROM users WHERE role='admin' LIMIT 1").first());

/** Lần đầu: chưa có quản trị viên nào thì người mở trang admin tạo tài khoản quản trị. */
export async function adminSetup(req, db, b) {
  if (await hasAdmin(db)) throw new HttpError(403, 'Đã có tài khoản quản trị');
  const u = await createUser(db, { mail: email(b.email), name: str(b.name, 60), key: b.key, role: 'admin' });
  await log(db, 'admin', 'info', `${u.name} tạo tài khoản quản trị đầu tiên`, 'Trang admin').run();
  return json({ user: publicUser(u) }, 201, { 'set-cookie': cookie(req, await openSession(db, u.id, 'admin', ADMIN_MS), ADMIN_MS / 1000) });
}
export async function adminLogin(req, db, b) {
  const u = await verify(req, db, b);
  if (u.role === 'user') throw new HttpError(403, 'Tài khoản này không có quyền quản trị');
  await log(db, 'admin', 'info', `${u.name} đăng nhập trang admin`, 'Trang admin').run();
  return json({ user: publicUser(u) }, 200, { 'set-cookie': cookie(req, await openSession(db, u.id, 'admin', ADMIN_MS), ADMIN_MS / 1000) });
}
export async function adminLogout(req, db) {
  const u = await currentUser(req, db, true);
  if (u) await db.prepare('DELETE FROM sessions WHERE token = ?').bind(u.session).run();
  return json({ ok: true }, 200, { 'set-cookie': cookie(req, '', 0) });
}
