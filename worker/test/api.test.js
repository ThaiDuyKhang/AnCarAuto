// Chạy: npx wrangler dev --port 8799 (kho dữ liệu trống), rồi npm test
import test from 'node:test';
import assert from 'node:assert/strict';
const B = process.env.BASE || 'http://localhost:8799';
const k = (c) => c.repeat(64);
let cookie = '';
const call = async (path, { method = 'POST', data, token, admin, origin = B } = {}) => {
  const r = await fetch(B + path, { method, body: data ? JSON.stringify(data) : undefined, headers: { 'content-type': 'application/json', ...(token && { authorization: 'Bearer ' + token }), ...(admin && { cookie, origin }) } });
  const c = r.headers.get('set-cookie'); if (c) cookie = c.split(';')[0];
  return { s: r.status, b: await r.json().catch(() => null) };
};
let token, token2, uid;
test('cấu hình mặc định', async () => { const r = await call('/api/config', { method: 'GET' }); assert.equal(r.s, 200); assert.equal(r.b.look.seed, '#FF8A34'); });
test('tạo quản trị đầu tiên, lần hai bị từ chối', async () => {
  assert.equal((await call('/api/admin/setup', { data: { email: 'ad@example.com', key: k('a') }, admin: true, origin: 'https://evil.example' })).s, 403);
  assert.equal((await call('/api/admin/setup', { data: { email: 'ad@example.com', name: 'Quản trị', key: k('a') }, admin: true })).s, 201);
  assert.equal((await call('/api/admin/setup', { data: { email: 'x@example.com', key: k('a') }, admin: true })).s, 403);
});
test('đăng ký, trùng email, đăng nhập', async () => {
  const r = await call('/api/register', { data: { email: 'An@Example.com', name: '=An', key: k('b') } });
  assert.equal(r.s, 201); token = r.b.token; uid = r.b.user.id;
  assert.equal((await call('/api/register', { data: { email: 'an@example.com', key: k('b') } })).s, 409);
  assert.equal((await call('/api/register', { data: { email: 'sai', key: k('b') } })).s, 400);
  const l = await call('/api/login', { data: { email: 'an@example.com', key: k('b') } });
  assert.equal(l.s, 200); token2 = l.b.token;
});
test('đồng bộ hai máy: mục mới thắng, xoá lan sang máy kia', async () => {
  const t = Date.now() - 10_000;
  let r = await call('/api/sync', { token, data: { rev: {}, data: { favs: { a: { t, n: 'A' }, b: { t, n: 'B' } }, sources: { s: { t, x: 'mahoa' } } } } });
  assert.equal(r.s, 200); assert.equal(r.b.rev.favs, 1);
  r = await call('/api/sync', { token: token2, data: { rev: {}, data: { favs: { a: { t: t + 5, d: 1 }, b: { t: t - 5, n: 'cũ' } } } } });
  assert.equal(r.b.data.favs.a.d, 1); assert.equal(r.b.data.favs.b.n, 'B'); assert.equal(r.b.data.sources.s.x, 'mahoa');
  r = await call('/api/sync', { token, data: { rev: { favs: 1, sources: 1 } } });
  assert.equal(r.b.data.favs.a.d, 1); assert.equal(r.b.data.sources, undefined);
});
test('hai máy ghi cùng lúc không mất dữ liệu', async () => {
  const t = Date.now();
  await Promise.all([...Array(4)].map((_, i) => call('/api/sync', { token: i % 2 ? token : token2, data: { data: { history: { ['h' + i]: { t, n: i } } } } }).then((r) => r.s === 409 ? call('/api/sync', { token, data: { data: { history: { ['h' + i]: { t, n: i } } } } }) : r)));
  const r = await call('/api/sync', { token, data: { rev: {} } });
  assert.equal(Object.keys(r.b.data.history).length, 4);
});
test('ping ghi thống kê và xoá đường dẫn khỏi lỗi', async () => {
  const id = 'c'.repeat(32);
  assert.equal((await call('/api/ping', { token, data: { id, model: 'Pixel', app: '1.0.0', watching: true, watch: 99999, plays: 4, fails: 1, errors: [{ type: 'play', msg: 'HTTP 403 http://bi.mat/user/pass' }] } })).s, 200);
  assert.equal((await call('/api/ping', { data: { id: 'x' } })).s, 400);
  const o = (await call('/api/admin/overview', { method: 'GET', admin: true })).b;
  assert.equal(o.days[6].watch, 900); assert.equal(o.devices.watching, 1); assert.equal(o.days[6].active, 1);
  const l = (await call('/api/admin/logs?type=play', { method: 'GET', admin: true })).b;
  assert.ok(!l.items[0].msg.includes('bi.mat'));
});
test('đổi cấu hình, xung đột phiên bản, dữ liệu sai', async () => {
  const c = (await call('/api/admin/config', { method: 'GET', admin: true })).b;
  const flags = { ...c.flags, guest: false };
  const put = (part, v, value) => call('/api/admin/config/' + part, { method: 'PUT', admin: true, data: { v, value } });
  const r = await put('flags', c.v, flags); assert.equal(r.s, 200); assert.equal(r.b.flags.guest, false);
  assert.equal((await put('flags', c.v, flags)).s, 409);
  assert.equal((await put('apk', r.b.v, { url: 'https://a.vn/a.apk', version: '1', code: 1 })).s, 400);
  assert.equal((await put('sources', r.b.v, [{ name: 'x', url: 'javascript:alert(1)' }])).s, 400);
  assert.equal((await put('constructor', r.b.v, {})).s, 400);
  assert.equal((await call('/api/config', { method: 'GET' })).b.flags.guest, false);
});
test('phân quyền', async () => {
  assert.equal((await call('/api/admin/users', { method: 'GET' })).s, 401);
  assert.equal((await call('/api/admin/login', { data: { email: 'an@example.com', key: k('b') }, admin: true })).s, 403);
  const keep = cookie;
  await call('/api/admin/users', { admin: true, data: { email: 'bt@example.com', name: 'Biên tập', key: k('d'), role: 'editor' } });
  assert.equal((await call('/api/admin/login', { data: { email: 'bt@example.com', key: k('d') }, admin: true })).s, 200);
  assert.equal((await call('/api/admin/users', { method: 'GET', admin: true })).s, 403);
  assert.equal((await call('/api/admin/overview', { method: 'GET', admin: true })).s, 200);
  cookie = keep;
  const csv = await (await fetch(B + '/api/admin/users.csv', { headers: { cookie } })).text(); assert.ok(csv.includes(`"'=An"`));
});
test('khoá người dùng thì phiên hết hiệu lực; đặt lại mật khẩu', async () => {
  const p = (data) => call('/api/admin/users/' + uid, { method: 'PATCH', admin: true, data });
  assert.equal((await p({ status: 'locked' })).s, 200);
  assert.equal((await call('/api/sync', { token, data: {} })).s, 401);
  assert.equal((await call('/api/login', { data: { email: 'an@example.com', key: k('b') } })).s, 403);
  await p({ status: 'active' }); await p({ key: k('e') });
  assert.equal((await call('/api/login', { data: { email: 'an@example.com', key: k('b') } })).s, 401);
  const l = await call('/api/login', { data: { email: 'an@example.com', key: k('e') } }); assert.equal(l.s, 200); token = l.b.token;
});
test('đổi mật khẩu trong app, xoá tài khoản', async () => {
  assert.equal((await call('/api/password', { token, data: { oldKey: k('1'), newKey: k('f') } })).s, 401);
  assert.equal((await call('/api/password', { token, data: { oldKey: k('e'), newKey: k('f') } })).s, 200);
  assert.equal((await call('/api/delete-account', { token, data: { key: k('f') } })).s, 200);
  assert.equal((await call('/api/sync', { token, data: {} })).s, 401);
});
test('sai 5 lần thì khoá 15 phút', async () => {
  for (let i = 0; i < 5; i++) assert.equal((await call('/api/login', { data: { email: 'ad@example.com', key: k('0') } })).s, 401);
  assert.equal((await call('/api/login', { data: { email: 'ad@example.com', key: k('a') } })).s, 429);
});
