import { HttpError, json, body } from './util.js';
import { ensureSchema, cleanup } from './db.js';
import { getConfig } from './config.js';
import { register, login, logout, changePassword, deleteAccount } from './auth.js';
import { sync, ping } from './sync.js';
import { admin } from './admin.js';

async function route(req, env) {
  const url = new URL(req.url), p = url.pathname, db = env.DB;
  await ensureSchema(db);
  if (p.startsWith('/api/admin/')) return admin(req, db, p.slice('/api/admin'.length));
  if (p === '/api/config' && req.method === 'GET') return json(await getConfig(db), 200, { 'cache-control': 'public, max-age=30' });
  if (req.method === 'POST') {
    switch (p) {
      case '/api/register': return register(req, db, await body(req));
      case '/api/login': return login(req, db, await body(req));
      case '/api/logout': return logout(req, db);
      case '/api/password': return changePassword(req, db, await body(req));
      case '/api/delete-account': return deleteAccount(req, db, await body(req));
      case '/api/sync': return sync(req, db, await body(req));
      case '/api/ping': return ping(req, db, await body(req, 20_000));
    }
  }
  throw new HttpError(404, 'Không có địa chỉ này');
}

export default {
  async fetch(req, env) {
    try {
      return await route(req, env);
    } catch (e) {
      if (e instanceof HttpError) return json({ error: e.message }, e.status);
      if (/daily row (read|write) limit/i.test(String(e?.message))) return json({ error: 'Máy chủ đã hết lượt miễn phí hôm nay, sẽ chạy lại lúc 7 giờ sáng' }, 503);
      console.error(e?.stack || e);
      return json({ error: 'Máy chủ gặp lỗi, hãy thử lại' }, 500);
    }
  },
  async scheduled(_event, env) {
    await ensureSchema(env.DB);
    await cleanup(env.DB);
  },
};
