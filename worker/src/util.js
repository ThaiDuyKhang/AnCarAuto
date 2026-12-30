export class HttpError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}
export const bad = (m) => new HttpError(400, m);
export const json = (data, status = 200, headers = {}) =>
  new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff', ...headers },
  });

const enc = new TextEncoder();
export const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, '0')).join('');
export const sha256 = async (s) => hex(await crypto.subtle.digest('SHA-256', enc.encode(s)));
export const randomHex = (n) => hex(crypto.getRandomValues(new Uint8Array(n)));
export const now = () => Date.now();

/** Ngày theo giờ Việt Nam, dạng YYYY-MM-DD */
export const dayKey = (ms = Date.now()) => new Date(ms + 7 * 3600_000).toISOString().slice(0, 10);

/** So sánh không lộ thời gian (hai chuỗi hex cùng độ dài) */
export function same(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

export async function body(req, max = 300_000) {
  const len = Number(req.headers.get('content-length') || 0);
  if (len > max) throw new HttpError(413, 'Dữ liệu gửi lên quá lớn');
  const text = await req.text();
  if (text.length > max) throw new HttpError(413, 'Dữ liệu gửi lên quá lớn');
  let v;
  try { v = JSON.parse(text || '{}'); } catch { throw bad('Dữ liệu gửi lên không đúng định dạng'); }
  if (!v || typeof v !== 'object' || Array.isArray(v)) throw bad('Dữ liệu gửi lên không đúng định dạng');
  return v;
}

export const str = (v, max = 200) => (typeof v === 'string' ? v.trim().slice(0, max) : '');
export const int = (v, lo, hi, dflt = lo) => {
  const n = Math.trunc(Number(v));
  return Number.isFinite(n) ? Math.min(hi, Math.max(lo, n)) : dflt;
};
export function email(v) {
  const e = str(v, 120).toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(e)) throw bad('Email chưa đúng');
  return e;
}
/** Khoá đăng nhập 32 byte do máy người dùng tính từ mật khẩu; máy chủ không bao giờ thấy mật khẩu. */
export function authKey(v) {
  if (typeof v !== 'string' || !/^[0-9a-f]{64}$/.test(v)) throw bad('Khoá đăng nhập không hợp lệ');
  return v;
}
export const clientIp = (req) => req.headers.get('cf-connecting-ip') || '0.0.0.0';
