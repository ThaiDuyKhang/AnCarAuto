const $ = (s, r = document) => r.querySelector(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const ic = (n) => `<svg class="i" aria-hidden="true"><use href="/icons.svg#${n}"/></svg>`;
const num = (n) => Number(n || 0).toLocaleString('vi-VN');
const el = (html) => { const t = document.createElement('template'); t.innerHTML = html.trim(); return t.content.firstElementChild; };
let me = null, cfg = null, dirty = false, ticket = 0;

function toast(m) { const t = $('#toast'); t.textContent = m; t.classList.add('on'); clearTimeout(toast.t); toast.t = setTimeout(() => t.classList.remove('on'), 3500); }
async function api(path, method = 'GET', data) {
  let r;
  try { r = await fetch('/api/admin' + path, { method, headers: data ? { 'content-type': 'application/json' } : {}, body: data ? JSON.stringify(data) : undefined }); }
  catch { throw new Error('Không kết nối được máy chủ'); }
  const b = await r.json().catch(() => ({}));
  if (r.status === 401 && me) { me = null; boot(); }
  if (!r.ok) throw new Error(b.error || `Lỗi ${r.status}`);
  return b;
}
/** Tính khoá đăng nhập ngay trên máy; mật khẩu không rời khỏi trình duyệt. App Android tính y hệt. */
async function deriveKey(email, password) {
  const e = new TextEncoder(), hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');
  const base = await crypto.subtle.importKey('raw', e.encode(password.normalize('NFC')), 'PBKDF2', false, ['deriveBits']);
  const master = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: e.encode('ancarauto:v1:' + email.trim().toLowerCase()), iterations: 600000 }, base, 256);
  const h = await crypto.subtle.importKey('raw', master, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return hex(await crypto.subtle.sign('HMAC', h, e.encode('auth')));
}
const ago = (ms) => {
  if (!ms) return 'Chưa có'; const s = (Date.now() - ms) / 1000;
  if (s < 90) return 'Vừa xong'; if (s < 3600) return `${Math.round(s / 60)} phút trước`; if (s < 86400) return `${Math.round(s / 3600)} giờ trước`;
  if (s < 86400 * 30) return `${Math.round(s / 86400)} ngày trước`; return new Date(ms).toLocaleDateString('vi-VN');
};
const when = (ms) => new Date(ms).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' });
const busy = async (b, fn) => { b.disabled = true; try { await fn(); } catch (e) { toast(e.message); } finally { b.disabled = false; } };

function dialog(title, body, ok, fn, danger) {
  const d = $('#dlg');
  d.innerHTML = `<form method="dialog"><h2>${esc(title)}</h2><div class="stack">${body}</div><p class="msg"></p><div class="acts"><button type="button" class="btn t" data-no>Đóng</button>${ok ? `<button class="btn ${danger ? 'd' : 'p'}" data-ok>${esc(ok)}</button>` : ''}</div></form>`;
  $('[data-no]', d).onclick = () => d.close();
  $('form', d).onsubmit = async (e) => {
    e.preventDefault(); const b = $('[data-ok]', d); if (!b) return d.close();
    b.disabled = true; $('.msg', d).textContent = '';
    try { await fn(new FormData(e.target)); d.close(); } catch (x) { $('.msg', d).textContent = x.message; b.disabled = false; }
  };
  d.showModal(); return d;
}

// ---------------------------------------------------------------- đăng nhập
function authPage(setup) {
  document.title = 'AnCarAuto: quản trị';
  $('#app').innerHTML = `<div class="auth"><form><img class="logo" src="/favicon.svg" alt=""><h1>${setup ? 'Tạo tài khoản quản trị' : 'Đăng nhập quản trị'}</h1>
  ${setup ? '<p class="s">Đây là tài khoản quản trị đầu tiên. Hãy giữ kỹ mật khẩu vì không có cách lấy lại qua email.</p><label class="f">Tên<input name="name" required maxlength="60" autocomplete="name"></label>' : ''}
  <label class="f">Email<input name="email" type="email" required autocomplete="username"></label>
  <label class="f">Mật khẩu<input name="password" type="password" required minlength="${setup ? 10 : 1}" autocomplete="${setup ? 'new-password' : 'current-password'}"></label>
  <p class="msg" role="alert"></p><button class="btn p">${setup ? 'Tạo tài khoản' : 'Đăng nhập'}</button></form></div>`;
  $('form').onsubmit = async (e) => {
    e.preventDefault(); const f = new FormData(e.target), b = $('button', e.target); b.disabled = true; $('.msg').textContent = '';
    try {
      const key = await deriveKey(f.get('email'), f.get('password'));
      me = (await api(setup ? '/setup' : '/login', 'POST', { email: f.get('email'), name: f.get('name'), key })).user;
      cfg = await api('/config'); render();
    } catch (x) { $('.msg').textContent = x.message; b.disabled = false; }
  };
}

// ---------------------------------------------------------------- khung
const PAGES = [
  ['', 'layout-dashboard', 'Tổng quan', overview], ['giao-dien', 'palette', 'Giao diện app', look], ['tinh-nang', 'toggle-right', 'Tính năng', flags],
  ['nguoi-dung', 'users', 'Người dùng', users, 'admin'], ['theo-doi', 'activity', 'Theo dõi', logs], ['phien-ban', 'download', 'Phiên bản APK', apk, 'admin'],
  null, ['thong-bao', 'megaphone', 'Thông báo', notice], ['nguon-goi-y', 'server', 'Nguồn gợi ý', sources], ['lich-su', 'history', 'Lịch sử thay đổi', history],
];
const allowed = (p) => p && (!p[4] || me.role === p[4]);
async function render() {
  const id = location.hash.slice(1), page = PAGES.find((p) => allowed(p) && p[0] === id) || PAGES[0], my = ++ticket;
  dirty = false; document.title = `${page[2]}: AnCarAuto`;
  $('#app').innerHTML = `<div class="shell"><nav class="side" aria-label="Mục quản trị"><div class="brand"><img class="logo" src="/favicon.svg" alt="">${esc(cfg.look.name)}</div>
  ${PAGES.map((p) => p === null ? '<hr>' : allowed(p) ? `<a href="#${p[0]}" class="${p === page ? 'on' : ''}" ${p === page ? 'aria-current="page"' : ''}>${ic(p[1])}${p[2]}</a>` : '').join('')}
  <hr><button class="nav" id="out">${ic('log-out')}Đăng xuất</button></nav>
  <main class="main"><header class="head"><button class="ib menu" aria-label="Mở menu">${ic('menu')}</button><h1>${page[2]}</h1><div class="wrap" id="acts"></div></header><div id="view" class="stack"><p class="wait">Đang tải…</p></div></main></div>`;
  $('.menu').onclick = (e) => { e.stopPropagation(); $('.side').classList.add('open'); };
  $('.main').onclick = () => $('.side').classList.remove('open');
  $('#out').onclick = async () => { await api('/logout', 'POST').catch(() => {}); me = null; boot(); };
  try { await page[3]($('#view'), $('#acts'), () => my === ticket); } catch (e) { if (my === ticket) $('#view').innerHTML = `<div class="card empty">${esc(e.message)}</div>`; }
}
window.addEventListener('hashchange', () => { if (me) render(); });
window.addEventListener('beforeunload', (e) => { if (dirty) e.preventDefault(); });
async function save(part, value, msg = 'Đã lưu. App nhận thay đổi khi mở lại hoặc trong vài phút.') { cfg = await api('/config/' + part, 'PUT', { v: cfg.v, value }); dirty = false; toast(msg); }

// ---------------------------------------------------------------- tổng quan
const LV = { info: '', warn: 'warn', error: 'err' };
const TYPES = { play: 'Lỗi phát', crash: 'App dừng', admin: 'Quản trị', login: 'Đăng nhập', user: 'Người dùng', system: 'Hệ thống' };
async function overview(v, a, live) {
  const d = await api('/overview'); if (!live()) return;
  const t = d.days.at(-1), y = d.days.at(-2), max = Math.max(1, ...d.days.map((x) => x.active || 0)), rate = (x) => (x.plays ? `${((x.fails || 0) * 100 / x.plays).toFixed(1).replace('.', ',')}%` : 'Chưa có');
  const total = d.versions.reduce((s, x) => s + x.n, 0) || 1;
  const kpi = (k, n, s) => `<div class="card"><div class="k">${k}</div><div class="kv">${n}</div><div class="s">${s}</div></div>`;
  v.innerHTML = `<div class="g4">${kpi('Người dùng', num(d.users.n), `Thêm ${num(d.users.week)} trong 7 ngày`)}${kpi('Máy mở app hôm nay', num(t.active), `${num(d.devices.watching)} máy đang xem, ${num(d.devices.car)} ở chế độ xe`)}${kpi('Giờ xem hôm nay', num(Math.round((t.watch || 0) / 360) / 10), `Hôm qua ${num(Math.round((y.watch || 0) / 360) / 10)}`)}${kpi('Lượt phát bị lỗi', rate(t), `Hôm qua ${rate(y).toLowerCase()}`)}</div>
  <div class="g2"><section class="card"><h2>Máy mở app mỗi ngày</h2><div class="bars">${d.days.map((x) => `<div><b>${num(x.active)}</b><i data-h="${Math.round((x.active || 0) * 150 / max)}"></i><span>${x.day.slice(8)}/${x.day.slice(5, 7)}</span></div>`).join('')}</div></section>
  <section class="card"><h2>Phiên bản đang dùng (30 ngày)</h2>${d.versions.map((x) => `<div class="row"><span class="x"><b>${esc(x.app || 'Không rõ')}</b></span><span class="s">${num(x.n)} máy</span><b>${Math.round(x.n * 100 / total)}%</b></div>`).join('') || '<p class="empty">Chưa có máy nào mở app.</p>'}</section></div>
  <div class="g2"><section class="card"><h2>Vừa xảy ra</h2>${d.logs.map((l) => `<div class="row"><span class="x"><b>${esc(l.msg)}</b><span>${esc(l.src)}</span></span><span class="s">${ago(l.ts)}</span></div>`).join('') || '<p class="empty">Chưa có hoạt động.</p>'}</section>
  <section class="card"><h2>Máy chủ</h2><div class="row"><span class="x"><b>Dung lượng dữ liệu</b><span>Tối đa 500 MB ở gói miễn phí</span></span><b>${(d.dbBytes / 1048576).toFixed(1).replace('.', ',')} MB</b></div><div class="row"><span class="x"><b>Lượt gọi Worker và dòng D1</b><span>Xem trong trang Cloudflare, mục Workers và D1</span></span><a href="https://dash.cloudflare.com/" target="_blank" rel="noopener">Mở</a></div></section></div>`;
  v.querySelectorAll('[data-h]').forEach((i) => { i.style.height = i.dataset.h + 'px'; });
}

// ---------------------------------------------------------------- giao diện
const mix = (a, b, k) => '#' + [1, 3, 5].map((i) => Math.round(parseInt(a.slice(i, i + 2), 16) * (1 - k) + parseInt(b.slice(i, i + 2), 16) * k).toString(16).padStart(2, '0')).join('');
const lum = (c) => [1, 3, 5].map((i) => { const v = parseInt(c.slice(i, i + 2), 16) / 255; return v <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4; }).reduce((s, v, i) => s + v * [.2126, .7152, .0722][i], 0);
const cr = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); };
/** Bảng màu từ một màu chính. Theme.kt trong app dùng đúng công thức này. */
function palette(seed, dark) {
  const ink = mix(seed, '#000000', .83), base = dark ? '#14110f' : '#ffffff', bg = mix(base, seed, dark ? .03 : .035);
  const p = dark ? mix(seed, '#ffffff', .38) : seed; let txt = p;
  for (let i = 0; i < 20 && cr(txt, bg) < 4.8; i++) txt = mix(txt, dark ? '#ffffff' : '#000000', .1);
  return { bg, box: mix(base, seed, dark ? .13 : .12), fg: dark ? '#f1e6df' : '#221a15', p, onP: cr(ink, p) >= cr('#ffffff', p) ? ink : '#ffffff', pc: dark ? mix(seed, '#000000', .58) : mix(seed, '#ffffff', .7), onPc: dark ? '#ffffff' : ink, txt };
}
const BLOCK = { car: 'Nút mở chế độ xe', resume: 'Xem tiếp', fav: 'Kênh yêu thích', live: 'Kênh trực tiếp', movies: 'Phim', local: 'Video trong máy' };
async function look(v, a) {
  const s = structuredClone(cfg.look), seeds = [['Cam', '#FF8A34'], ['Xanh ngọc', '#0B6B5E'], ['Xanh dương', '#2B5BA9'], ['Hồng mận', '#8E3A5B'], ['Xanh lá', '#3E6718']];
  a.innerHTML = `<button class="btn p" id="sv">${ic('save')}Áp dụng cho mọi máy</button>`;
  $('#sv').onclick = (e) => busy(e.currentTarget, () => save('look', s));
  v.innerHTML = '<div class="g2 look"><section class="card stack" id="c1"></section><section class="card" id="c2"></section><section class="stage" id="c3"></section></div>';
  const seg = (k, o) => `<div class="wrap">${o.map(([x, l]) => `<button class="seg" data-k="${k}" data-v="${x}" aria-pressed="${String(s[k]) === String(x)}">${l}</button>`).join('')}</div>`;
  const draw = () => {
    $('#c1').innerHTML = `<div><h2>Màu chính</h2><div class="wrap">${seeds.map(([n, c]) => `<button class="dot" data-c="${c}" aria-label="${n}" aria-pressed="${s.seed.toUpperCase() === c}"></button>`).join('')}<input type="color" class="pick" aria-label="Chọn màu khác" value="${esc(s.seed.toLowerCase())}"></div></div>
    <div><h2>Phông chữ</h2>${seg('font', [['roboto', 'Roboto'], ['inter', 'Inter']])}</div><div><h2>Độ bo góc</h2>${seg('radius', [[8, 'Gọn'], [20, 'Mềm'], [28, 'Tròn']])}</div><div><h2>Nền mặc định</h2>${seg('dark', [['system', 'Theo máy'], ['light', 'Sáng'], ['dark', 'Tối']])}</div>
    <label class="f">Tên hiện trong app và trang tải<input id="nm" maxlength="30" value="${esc(s.name)}"></label>`;
    $('#c2').innerHTML = `<h2>Khối trên trang chủ</h2>${s.blocks.map((b, i) => `<div class="row"><button class="ib" data-up="${i}" aria-label="Đưa ${BLOCK[b.id]} lên" ${i ? '' : 'disabled'}>${ic('arrow-up')}</button><span class="x"><b>${BLOCK[b.id]}</b></span><input type="checkbox" class="sw" data-b="${i}" aria-label="${BLOCK[b.id]}" ${b.on ? 'checked' : ''}></div>`).join('')}`;
    v.querySelectorAll('[data-c]').forEach((x) => { x.style.background = x.dataset.c; x.onclick = () => ch(() => { s.seed = x.dataset.c; }); });
    v.querySelectorAll('[data-k]').forEach((x) => { x.onclick = () => ch(() => { s[x.dataset.k] = x.dataset.k === 'radius' ? +x.dataset.v : x.dataset.v; }); });
    v.querySelectorAll('[data-up]').forEach((x) => { x.onclick = () => ch(() => { const i = +x.dataset.up;[s.blocks[i - 1], s.blocks[i]] = [s.blocks[i], s.blocks[i - 1]]; }); });
    v.querySelectorAll('[data-b]').forEach((x) => { x.onchange = () => { s.blocks[+x.dataset.b].on = x.checked; dirty = true; prev(); }; });
    $('.pick').oninput = (e) => { s.seed = e.target.value; dirty = true; prev(); }; $('.pick').onchange = () => draw();
    $('#nm').oninput = (e) => { s.name = e.target.value; dirty = true; };
    prev();
  };
  const ch = (f) => { f(); dirty = true; draw(); };
  const prev = () => {
    const c = palette(s.seed, s.dark === 'dark'), R = Math.min(s.radius, 24);
    const tiles = [['T24', '#D5E3FF', '#0F305F'], ['PX', '#FFDCBD', '#5A3300'], ['S1', '#CDEDA3', '#213600'], ['BÉ', '#FFD9E2', '#5C1130']];
    const row = (l, r) => `<div class="bx" data-s="background:${c.box};border-radius:${s.radius}px"><span data-s="flex:1">${l}</span><b data-s="color:${c.txt}">${r}</b></div>`;
    const inner = { car: `<div class="bx" data-s="background:${c.pc};color:${c.onPc};border-radius:${s.radius}px;font-weight:500">${ic('car')}Mở chế độ xe</div>`, resume: row('Đà Lạt mùa thông', 'Còn 18 phút'), fav: `<div class="g">${tiles.map(([n, b, f]) => `<b data-s="background:${b};color:${f};border-radius:${R}px">${n}</b>`).join('')}</div>`, live: row('Tin 24', 'Trực tiếp'), movies: row('Bến sông cũ', 'Phim'), local: row('41 video', 'Xem') };
    $('#c3').innerHTML = `<div class="ph" data-s="background:${c.bg};color:${c.fg};font-family:${s.font === 'inter' ? 'Inter' : 'Roboto'},sans-serif"><div class="bx" data-s="background:${c.box};border-radius:23px;padding-right:6px">${ic('search')}<span data-s="flex:1">Tìm kênh, phim</span><b data-s="width:34px;height:34px;border-radius:17px;background:${c.p};color:${c.onP};display:grid;place-items:center">K</b></div>
    ${s.blocks.filter((b) => b.on).map((b) => `<div>${b.id === 'car' ? '' : `<div class="t" data-s="margin-bottom:8px">${BLOCK[b.id]}</div>`}${inner[b.id]}</div>`).join('')}
    <div class="nv" data-s="background:${c.box}"><span data-s="background:${c.pc};color:${c.onPc}">${ic('house')}</span><span>${ic('tv')}</span><span>${ic('library')}</span><span>${ic('sliders-horizontal')}</span></div></div>`;
    $('#c3').querySelectorAll('[data-s]').forEach((x) => { x.style.cssText = x.dataset.s; });
  };
  draw();
}

// ---------------------------------------------------------------- tính năng
const FLAGS = [
  ['Xem', [['live', 'tv', 'Kênh trực tiếp', 'Tab Trực tiếp'], ['movies', 'film', 'Phim', 'Phim lẻ từ tài khoản Xtream'], ['local', 'smartphone', 'Video trong máy', 'Người dùng tự chọn tệp'], ['pip', 'play', 'Cửa sổ nhỏ', 'Xem tiếp khi rời app'], ['background', 'radio', 'Nghe nền', 'Phát tiếng khi tắt màn hình']]],
  ['Trên xe', [['car', 'car', 'Chế độ xe', 'Nút lớn, luôn tự tắt hình khi xe chạy']]],
  ['Nguồn và tài khoản', [['xtream', 'key-round', 'Nguồn Xtream', 'Đăng nhập bằng máy chủ, tên và mật khẩu'], ['register', 'user', 'Cho đăng ký mới', 'Tắt thì chỉ quản trị viên thêm được'], ['guest', 'globe', 'Dùng không cần tài khoản', 'Tắt thì phải đăng nhập mới xem được'], ['sync', 'cloud', 'Đồng bộ', 'Nguồn phát được mã hoá trước khi gửi']]],
  ['Vận hành', [['maintenance', 'refresh-cw', 'Bảo trì', 'App hiện màn hình chờ, không xem được'], ['errors', 'triangle-alert', 'Nhận báo lỗi từ máy', 'Tự xoá sau 14 ngày']]],
];
async function flags(v, a) {
  const s = { ...cfg.flags };
  a.innerHTML = `<button class="btn p" id="sv">${ic('save')}Lưu thay đổi</button>`;
  $('#sv').onclick = (e) => busy(e.currentTarget, () => save('flags', s));
  v.innerHTML = `<div class="g2">${FLAGS.map(([g, l]) => `<section class="card"><h2>${g}</h2>${l.map(([k, i, t, d]) => `<label class="row">${ic(i)}<span class="x"><b>${t}</b><span>${d}</span></span><input type="checkbox" class="sw" data-k="${k}" ${s[k] ? 'checked' : ''}></label>`).join('')}</section>`).join('')}</div>`;
  v.querySelectorAll('.sw').forEach((x) => { x.onchange = () => { s[x.dataset.k] = x.checked; dirty = true; }; });
}

// ---------------------------------------------------------------- người dùng
const ROLE = { user: 'Người dùng', editor: 'Biên tập', admin: 'Quản trị' };
async function users(v, a, live) {
  let q = '', f = '', page = 1;
  a.innerHTML = `<a class="btn" href="/api/admin/users.csv" download>${ic('download')}Xuất CSV</a><button class="btn p" id="add">${ic('plus')}Thêm người dùng</button>`;
  $('#add').onclick = () => dialog('Thêm người dùng', `<label class="f">Tên<input name="name" required maxlength="60"></label><label class="f">Email<input name="email" type="email" required></label><label class="f">Mật khẩu ban đầu<input name="pw" required minlength="8" autocomplete="off"></label><label class="f">Vai trò<select name="role">${Object.entries(ROLE).map(([k, l]) => `<option value="${k}">${l}</option>`).join('')}</select></label>`, 'Thêm', async (d) => {
    await api('/users', 'POST', { name: d.get('name'), email: d.get('email'), role: d.get('role'), key: await deriveKey(d.get('email'), d.get('pw')) }); toast('Đã thêm người dùng'); load();
  });
  v.innerHTML = `<div class="wrap"><div class="search">${ic('search')}<input type="search" placeholder="Tìm theo tên hoặc email" aria-label="Tìm người dùng"></div>${[['', 'Tất cả'], ['week', 'Hoạt động tuần này'], ['staff', 'Có quyền quản trị'], ['locked', 'Đã khoá']].map(([k, l]) => `<button class="seg" data-f="${k}" aria-pressed="${k === ''}">${l}</button>`).join('')}</div><div class="tw" id="tb"></div><div class="wrap" id="pg"></div>`;
  let timer; $('.search input').oninput = (e) => { clearTimeout(timer); timer = setTimeout(() => { q = e.target.value; page = 1; load(); }, 350); };
  v.querySelectorAll('[data-f]').forEach((b) => { b.onclick = () => { f = b.dataset.f; page = 1; v.querySelectorAll('[data-f]').forEach((x) => x.setAttribute('aria-pressed', x === b)); load(); }; });
  let seq = 0;
  async function load() {
    const n = ++seq, r = await api(`/users?q=${encodeURIComponent(q)}&f=${f}&page=${page}`).catch((e) => { toast(e.message); }); if (!r || n !== seq || !live()) return;
    $('#tb').innerHTML = r.items.length ? `<table><thead><tr><th>Người dùng</th><th>Vai trò</th><th>Nguồn</th><th>Phiên</th><th>Hoạt động</th><th>Trạng thái</th><th></th></tr></thead><tbody>${r.items.map((u, i) => `<tr><td><div class="n">${esc(u.name)}</div><div class="s">${esc(u.email)}</div></td><td>${ROLE[u.role]}</td><td>${num(u.sources)}</td><td>${num(u.devices)}</td><td>${ago(u.seen)}</td><td><span class="chip ${u.status === 'active' ? 'ok' : 'err'}">${u.status === 'active' ? 'Hoạt động' : 'Đã khoá'}</span></td><td><button class="ib" data-i="${i}" aria-label="Sửa ${esc(u.name)}">${ic('ellipsis-vertical')}</button></td></tr>`).join('')}</tbody></table>` : '<p class="empty">Không có người dùng nào khớp.</p>';
    $('#tb').querySelectorAll('[data-i]').forEach((b) => { b.onclick = () => edit(r.items[+b.dataset.i]); });
    const last = Math.max(1, Math.ceil(r.total / r.size));
    $('#pg').innerHTML = `<span class="s" data-grow>${num(r.total)} người, trang ${page}/${last}</span><button class="btn" id="pv" ${page > 1 ? '' : 'disabled'}>${ic('chevron-left')}Trước</button><button class="btn" id="nx" ${page < last ? '' : 'disabled'}>${ic('chevron-right')}Sau</button>`;
    $('#pg').style.alignItems = 'center'; $('[data-grow]').style.flex = '1'; $('#pv').onclick = () => { page--; load(); }; $('#nx').onclick = () => { page++; load(); };
  }
  function edit(u) {
    const self = u.id === me.id;
    const d = dialog(u.name, `<p class="s">${esc(u.email)}, tạo ngày ${new Date(u.created).toLocaleDateString('vi-VN')}</p>${self ? '<p>Đây là tài khoản của bạn, nên không đổi được vai trò hay khoá.</p>' : `<label class="f">Vai trò<select name="role">${Object.entries(ROLE).map(([k, l]) => `<option value="${k}" ${k === u.role ? 'selected' : ''}>${l}</option>`).join('')}</select></label>`}<label class="f">Mật khẩu mới (để trống nếu không đổi)<input name="pw" minlength="8" autocomplete="off"></label><p class="s">Đặt lại mật khẩu sẽ đăng xuất mọi máy. Nguồn phát đã mã hoá trên máy chủ bị bỏ, app gửi lại khi người dùng đăng nhập trên máy cũ.</p>${self ? '' : `<div class="wrap"><button type="button" class="btn" data-lock>${ic('lock')}${u.status === 'active' ? 'Khoá' : 'Mở khoá'}</button><button type="button" class="btn d" data-del>${ic('trash-2')}Xoá</button></div>`}`, 'Lưu', async (x) => {
      const p = {}; if (x.get('role') && x.get('role') !== u.role) p.role = x.get('role'); if (x.get('pw')) p.key = await deriveKey(u.email, x.get('pw'));
      if (Object.keys(p).length) { await api('/users/' + u.id, 'PATCH', p); toast('Đã lưu'); load(); }
    });
    if (self) return;
    $('[data-lock]', d).onclick = (e) => busy(e.currentTarget, async () => { await api('/users/' + u.id, 'PATCH', { status: u.status === 'active' ? 'locked' : 'active' }); d.close(); load(); });
    $('[data-del]', d).onclick = () => dialog(`Xoá ${u.name}?`, '<p>Tài khoản, lịch sử và nguồn đã đồng bộ sẽ bị xoá hẳn, không lấy lại được.</p>', 'Xoá', async () => { await api('/users/' + u.id, 'DELETE'); toast('Đã xoá'); load(); }, true);
  }
  await load();
}

// ---------------------------------------------------------------- theo dõi
async function logs(v, a, live) {
  let type = '', items = [];
  a.innerHTML = `<button class="btn" id="rf">${ic('refresh-cw')}Tải lại</button>`; $('#rf').onclick = () => { load(); devs(); };
  v.innerHTML = `<section class="tw" id="dv"></section><div class="wrap">${[['', 'Tất cả'], ['error', 'Cảnh báo và lỗi'], ['play', 'Lỗi phát'], ['crash', 'App dừng'], ['admin', 'Quản trị'], ['login', 'Đăng nhập']].map(([k, l]) => `<button class="seg" data-t="${k}" aria-pressed="${!k}">${l}</button>`).join('')}</div><div class="tw" id="lg"></div><button class="btn" id="mr" hidden>Xem thêm</button>`;
  v.querySelectorAll('[data-t]').forEach((b) => { b.onclick = () => { type = b.dataset.t; v.querySelectorAll('[data-t]').forEach((x) => x.setAttribute('aria-pressed', x === b)); load(); }; });
  $('#mr').onclick = () => load(true);
  async function load(more) {
    const t = type, r = await api(`/logs?type=${t}${more && items.length ? '&before=' + items.at(-1).id : ''}`).catch((e) => { toast(e.message); }); if (!r || t !== type || !live()) return;
    items = more ? items.concat(r.items) : r.items; $('#mr').hidden = r.items.length < 50;
    $('#lg').innerHTML = items.length ? `<table><thead><tr><th>Lúc</th><th>Loại</th><th>Nội dung</th><th>Từ đâu</th></tr></thead><tbody>${items.map((l) => `<tr><td>${when(l.ts)}</td><td><span class="chip ${LV[l.level]}">${TYPES[l.type] || esc(l.type)}</span></td><td>${esc(l.msg)}</td><td class="s">${esc(l.src)}</td></tr>`).join('')}</tbody></table>` : '<p class="empty">Chưa có gì trong 14 ngày qua.</p>';
  }
  async function devs() {
    const r = await api('/devices').catch(() => null); if (!r || !live()) return;
    $('#dv').innerHTML = r.items.length ? `<table><thead><tr><th>Máy hoạt động gần nhất</th><th>Android</th><th>Bản app</th><th>Người dùng</th><th>Trạng thái</th></tr></thead><tbody>${r.items.slice(0, 10).map((d) => `<tr><td class="n">${esc(d.model)}</td><td>${esc(d.os)}</td><td>${esc(d.app)}</td><td>${esc(d.name || 'Khách')}</td><td>${d.online ? `<span class="chip ok">${d.watching ? (d.mode === 'car' ? 'Đang phát trên xe' : 'Đang xem') : 'Đang mở app'}</span>` : ago(d.seen)}</td></tr>`).join('')}</tbody></table>` : '<p class="empty">Chưa có máy nào mở app.</p>';
  }
  await Promise.all([load(), devs()]);
}

// ---------------------------------------------------------------- APK
async function apk(v, a) {
  const s = { ...cfg.apk }, today = new Date().toLocaleDateString('sv-SE');
  a.innerHTML = `<a class="btn" href="/" target="_blank">${ic('globe')}Xem trang tải</a><button class="btn p" id="sv">${ic('save')}Phát hành</button>`;
  v.innerHTML = `<div class="g2"><section class="card stack"><h2>Tệp phát hành</h2><p class="s">Tải APK lên web hoặc GitHub Releases của bạn, rồi điền ở đây. Chọn lại chính tệp đó bên dưới để tính mã kiểm tra; tệp không bị gửi đi.</p>
  <label class="f">Chọn tệp APK để tính mã<input type="file" id="file" accept=".apk"></label>
  <label class="f">Đường dẫn tải<input data-k="url" type="url" placeholder="https://" value="${esc(s.url)}"></label>
  <div class="g2 two"><label class="f">Tên phiên bản<input data-k="version" placeholder="1.0.0" value="${esc(s.version)}"></label><label class="f">Mã phiên bản (versionCode)<input data-k="code" type="number" min="0" value="${s.code || ''}"></label></div>
  <label class="f">Mã SHA-256<input data-k="sha256" value="${esc(s.sha256)}"></label><label class="f">Có gì mới<textarea data-k="notes" maxlength="1000">${esc(s.notes)}</textarea></label></section>
  <section class="card stack"><h2>Cập nhật trong app</h2><label class="row"><span class="x"><b>Báo có bản mới khi mở app</b><span>Người dùng bấm để tải, rồi xác nhận cài</span></span><input type="checkbox" class="sw" data-k="notify" ${s.notify ? 'checked' : ''}></label>
  <label class="f">Phát hành cho bao nhiêu phần trăm máy<select data-k="rollout">${[10, 20, 50, 100].map((n) => `<option ${n === s.rollout ? 'selected' : ''}>${n}</option>`).join('')}</select></label>
  <label class="f">Bắt buộc cập nhật với bản có mã thấp hơn (0 là không bắt buộc)<input data-k="minCode" type="number" min="0" value="${s.minCode || 0}"></label>
  <p class="s">Đang phát hành: ${s.url ? `bản ${esc(s.version)}, ${s.date.split('-').reverse().join('/')}` : 'chưa có bản nào'}.</p></section></div>`;
  $('.two').style.gridTemplateColumns = '1fr 1fr';
  v.querySelectorAll('[data-k]').forEach((x) => { x.oninput = () => { const k = x.dataset.k; s[k] = x.type === 'checkbox' ? x.checked : ['code', 'minCode', 'rollout'].includes(k) ? Number(x.value) : x.value; dirty = true; }; });
  $('#file').onchange = async (e) => {
    const f = e.target.files[0]; if (!f) return; toast('Đang tính mã kiểm tra…');
    s.sha256 = [...new Uint8Array(await crypto.subtle.digest('SHA-256', await f.arrayBuffer()))].map((b) => b.toString(16).padStart(2, '0')).join('');
    s.size = f.size; $('[data-k=sha256]').value = s.sha256; dirty = true;
    const m = f.name.match(/(\d+\.\d+\.\d+)/); if (m && !$('[data-k=version]').value) { s.version = m[1]; $('[data-k=version]').value = m[1]; }
    toast('Đã tính xong mã kiểm tra');
  };
  $('#sv').onclick = (e) => busy(e.currentTarget, async () => { if (s.code !== cfg.apk.code) s.date = today; await save('apk', s, 'Đã phát hành'); render(); });
}

// ---------------------------------------------------------------- thông báo, nguồn, lịch sử
async function notice(v, a) {
  const s = { ...cfg.notice }, p = { ...cfg.support };
  a.innerHTML = `<button class="btn p" id="sv">${ic('save')}Lưu</button>`;
  v.innerHTML = `<div class="g2"><section class="card stack"><h2>Dải thông báo trên trang chủ</h2><label class="row"><span class="x"><b>Hiện thông báo</b><span>Mọi máy thấy khi mở app</span></span><input type="checkbox" class="sw" id="on" ${s.on ? 'checked' : ''}></label><label class="f">Nội dung<textarea id="tx" maxlength="200">${esc(s.text)}</textarea></label><label class="f">Liên kết khi bấm (không bắt buộc)<input id="ur" type="url" value="${esc(s.url)}"></label></section>
  <section class="card stack"><h2>Hỗ trợ</h2><label class="f">Email hỗ trợ<input id="em" type="email" value="${esc(p.email)}"></label><label class="f">Chính sách riêng tư<textarea id="pr" maxlength="5000">${esc(p.privacy)}</textarea></label></section></div>`;
  v.oninput = () => { dirty = true; };
  $('#sv').onclick = (e) => busy(e.currentTarget, async () => { await save('notice', { on: $('#on').checked, text: $('#tx').value, url: $('#ur').value }); await save('support', { email: $('#em').value, privacy: $('#pr').value }); });
}
async function sources(v, a) {
  let s = structuredClone(cfg.sources);
  a.innerHTML = `<button class="btn" id="ad">${ic('plus')}Thêm nguồn</button><button class="btn p" id="sv">${ic('save')}Lưu</button>`;
  const draw = () => {
    v.innerHTML = `<p>Nguồn ở đây hiện ở màn Thêm nguồn cho mọi người. Chỉ thêm danh sách M3U mà bạn có quyền chia sẻ.</p>${s.length ? s.map((x, i) => `<section class="card stack"><div class="g2"><label class="f">Tên<input data-i="${i}" data-k="name" maxlength="60" value="${esc(x.name)}"></label><label class="f">Đường dẫn M3U<input data-i="${i}" data-k="url" type="url" value="${esc(x.url)}"></label></div><label class="f">Ghi chú<input data-i="${i}" data-k="note" maxlength="120" value="${esc(x.note)}"></label><div><button class="btn d" data-x="${i}">${ic('trash-2')}Xoá</button></div></section>`).join('') : '<div class="card empty">Chưa có nguồn gợi ý nào.</div>'}`;
    v.querySelectorAll('[data-k]').forEach((x) => { x.oninput = () => { s[+x.dataset.i][x.dataset.k] = x.value; dirty = true; }; });
    v.querySelectorAll('[data-x]').forEach((x) => { x.onclick = () => { s.splice(+x.dataset.x, 1); dirty = true; draw(); }; });
  };
  $('#ad').onclick = () => { s.push({ name: '', url: '', note: '' }); draw(); v.lastElementChild.querySelector('input').focus(); };
  $('#sv').onclick = (e) => busy(e.currentTarget, () => save('sources', s)); draw();
}
async function history(v, a, live) {
  const r = await api('/history'); if (!live()) return;
  v.innerHTML = `<div class="tw">${r.items.length ? `<table><thead><tr><th>Lúc</th><th>Người đổi</th><th>Mục</th><th></th></tr></thead><tbody>${r.items.map((x, i) => `<tr><td>${when(x.ts)}</td><td>${esc(x.by_name)}</td><td>${esc(x.note)}</td><td>${i && me.role === 'admin' ? `<button class="btn" data-r="${x.id}">${ic('undo-2')}Quay về bản này</button>` : i ? '' : '<span class="chip ok">Đang dùng</span>'}</td></tr>`).join('')}</tbody></table>` : '<p class="empty">Chưa có thay đổi nào.</p>'}</div>`;
  v.querySelectorAll('[data-r]').forEach((b) => { b.onclick = () => dialog('Quay về bản này?', '<p>Giao diện, tính năng, thông báo và nguồn gợi ý trở về như lúc đó. Bản APK đang phát hành giữ nguyên.</p>', 'Quay về', async () => { cfg = await api(`/history/${b.dataset.r}/restore`, 'POST', {}); toast('Đã khôi phục'); render(); }); });
}

async function boot() {
  try { const s = await api('/state'); me = s.user; if (!me) return authPage(s.setup); cfg = await api('/config'); render(); }
  catch (e) { $('#app').innerHTML = `<p class="wait">${esc(e.message)}. <a href="/admin/">Thử lại</a></p>`; }
}
boot();
