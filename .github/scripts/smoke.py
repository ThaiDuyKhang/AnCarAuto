"""Mở APK trên máy ảo: dùng không cần tài khoản, thêm nguồn M3U thử, xem, mở chế độ xe. Chụp ảnh và bắt lỗi dừng app."""
import hashlib, hmac, http.server, json, os, re, subprocess, sys, threading, time, urllib.request
import xml.etree.ElementTree as ET

APK, OUT, PKG = sys.argv[1], sys.argv[2], "vn.ancarauto.app"
os.makedirs(OUT, exist_ok=True)
# Luồng thử công khai của Mux và Apple
M3U = """#EXTM3U
#EXTINF:-1 group-title="Thử",Kênh thử 1
https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8
#EXTINF:-1 group-title="Thử",Kênh thử 2
https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_ts/master.m3u8
#EXTINF:-1 group-title="Khác",Kênh hỏng
http://10.0.2.2:8123/khong-co.m3u8
"""


class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        ok = self.path == "/k.m3u"
        self.send_response(200 if ok else 404); self.end_headers()
        if ok: self.wfile.write(M3U.encode())

    def log_message(self, *a): pass


threading.Thread(target=http.server.HTTPServer(("0.0.0.0", 8123), H).serve_forever, daemon=True).start()
fails, n = [], [0]


def adb(*a, t=60):
    try: return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ""


def shot(name):
    n[0] += 1
    subprocess.run(f"adb exec-out screencap -p > '{OUT}/{n[0]:02d}-{name}.png'", shell=True, timeout=60)


def nodes():
    for _ in range(4):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", t=40); x = adb("shell", "cat", "/sdcard/ui.xml")
        if "<hierarchy" in x:
            r = list(ET.fromstring(x[x.index("<hierarchy"):]).iter("node"))
            w = [e for e in r if e.get("text") in ("Wait", "Close app")]
            if not w: return r
            tap(w[0])
        time.sleep(1.5)
    return []


def tap(e):
    a, b, c, d = map(int, re.findall(r"\d+", e.get("bounds"))); adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2)); time.sleep(1.2)


def find(t, tries=8):
    for _ in range(tries):
        ns = nodes()
        for ok in (lambda v: v == t, lambda v: t in v):  # khớp trọn chữ trước, rồi mới khớp một phần
            for e in ns:
                if ok(e.get("text") or "") or ok(e.get("content-desc") or ""): return e
        time.sleep(1.5)
    fails.append(f"không thấy: {t}"); print("THIẾU", t, flush=True); shot("thieu"); return None


def click(t):
    e = find(t)
    if e is not None: tap(e)
    return e is not None


def click_last(t):
    e = [x for x in nodes() if x.get("text") == t]
    if e: tap(e[-1])
    else: fails.append("không thấy nút " + t); shot("thieu")


def key(mail, pw):
    m = hashlib.pbkdf2_hmac("sha256", pw.encode(), f"ancarauto:v1:{mail}".encode(), 600000)
    return hmac.new(m, b"auth", "sha256").hexdigest()


cookie = ""
def api(path, data=None, method=None, token=""):
    global cookie
    h = {"content-type": "application/json", "origin": "http://localhost:8799", "cookie": cookie}
    if token: h["authorization"] = "Bearer " + token
    r = urllib.request.urlopen(urllib.request.Request("http://localhost:8799" + path, json.dumps(data).encode() if data is not None else None, h, method=method))
    if r.headers.get("set-cookie"): cookie = r.headers["set-cookie"].split(";")[0]
    return json.loads(r.read())


def check(ok, what):
    print("ĐÚNG" if ok else "SAI", what, flush=True)
    if not ok: fails.append(what)


def edits(*v):
    for i, t in enumerate(v):
        e = [x for x in nodes() if x.get("class") == "android.widget.EditText"]
        if i < len(e): tap(e[i]); adb("shell", "input", "text", t)
        else: fails.append(f"thiếu ô nhập {i}")
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"): adb("shell", "input", "keyevent", "4")
    time.sleep(1.5)


def start(): adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(8)


api("/api/admin/setup", {"email": "ad@example.com", "name": "QT", "key": key("ad@example.com", "quantri-123")})
print(adb("install", "-r", APK, t=240)); adb("logcat", "-c")
start(); shot("dang-nhap")
click("Tạo tài khoản mới"); edits("An", "an@example.com", "matkhau12"); shot("dang-ky"); click_last("Tạo tài khoản"); time.sleep(12); shot("trang-chu-trong")
click("Thêm nguồn"); edits("Thu", "http://10.0.2.2:8123/k.m3u"); shot("them-nguon")
click("Kiểm tra và lưu"); time.sleep(4); shot("trang-chu")
click("Yêu thích Kênh thử 1"); click("Trực tiếp"); time.sleep(1); shot("truc-tiep")
click("Kênh thử 1"); time.sleep(14); shot("dang-xem")
adb("shell", "input", "tap", "1000", "300"); time.sleep(1); shot("dieu-khien")
adb("shell", "input", "keyevent", "4"); time.sleep(3); shot("phat-nho")
click("Trang chủ"); time.sleep(1); shot("trang-chu-du"); click("Mở chế độ xe"); time.sleep(4); shot("che-do-xe")
click("Cho phép vị trí"); time.sleep(2)
for e in nodes():
    if (e.get("text") or "").startswith("While using"): tap(e); break
for _ in range(8): adb("emu", "geo", "fix", "106.70", "10.77"); time.sleep(1)
click("Xe đã đỗ, hiện hình"); time.sleep(6); shot("xe-hien-hinh")
adb("emu", "geo", "fix", "106.70", "10.77", "5", "8", "30"); time.sleep(3); shot("xe-chay")
click("Kênh sau"); time.sleep(6); shot("xe-kenh-sau")
click("Thoát"); time.sleep(3)
click("Cài đặt"); time.sleep(1); shot("cai-dat"); click("Nền"); click("Tối"); click("Xong"); shot("nen-toi")
click("Trực tiếp"); click("Kênh hỏng"); t0 = time.time()
if find("Không phát được", 25) is not None: print("báo lỗi sau", round(time.time() - t0), "giây"); shot("bao-loi")
adb("shell", "input", "keyevent", "4"); time.sleep(2)
adb("shell", "input", "keyevent", "3"); time.sleep(6)  # về màn hình chính: app gửi nốt dữ liệu

tk = api("/api/login", {"email": "an@example.com", "key": key("an@example.com", "matkhau12")})["token"]
d = api("/api/sync", {"rev": {}}, token=tk)["data"]
check(len(d.get("favs", {})) == 1, "yêu thích đã lên máy chủ"); check(len(d.get("history", {})) >= 2, "lịch sử đã lên máy chủ")
src = list(d.get("sources", {}).values()); check(len(src) == 1 and "x" in src[0] and "k.m3u" not in json.dumps(d), "nguồn đã mã hoá, máy chủ không đọc được")
o = api("/api/admin/overview"); check(o["days"][-1].get("active") == 1, "trang Tổng quan thấy máy này")
c = api("/api/admin/config"); c = api("/api/admin/config/notice", {"v": c["v"], "value": {"on": True, "text": "Thong bao thu", "url": ""}}, "PUT")
look = {**c["look"], "seed": "#2B5BA9", "font": "inter"}; api("/api/admin/config/look", {"v": c["v"], "value": look}, "PUT")

adb("shell", "pm", "clear", PKG); start()  # như một máy mới
edits("an@example.com", "matkhau12"); click_last("Đăng nhập"); time.sleep(14); shot("may-moi")
find("Thong bao thu"); find("Kênh thử 1"); click("Thư viện"); time.sleep(1); shot("may-moi-yeu-thich"); find("Kênh thử 1")
crash = adb("logcat", "-d", "-v", "brief", "AndroidRuntime:E", "*:S")
open(f"{OUT}/crash.txt", "w").write(crash)
if "FATAL" in crash: fails.append("app bị dừng"); print(crash[:5000])
print("KẾT QUẢ:", fails or "tốt"); sys.exit(1 if fails else 0)
