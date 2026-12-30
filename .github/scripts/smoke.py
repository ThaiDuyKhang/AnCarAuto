"""Mở APK trên máy ảo: dùng không cần tài khoản, thêm nguồn M3U thử, xem, mở chế độ xe. Chụp ảnh và bắt lỗi dừng app."""
import http.server, os, re, subprocess, sys, threading, time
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


def fill(label, text):
    e = [x for x in nodes() if x.get("class") == "android.widget.EditText"]
    i = {"Tên nguồn": 0, "Đường dẫn M3U": 1}[label]
    if i < len(e): tap(e[i]); adb("shell", "input", "text", text)
    else: fails.append("không thấy ô " + label)


print(adb("install", "-r", APK, t=240)); adb("logcat", "-c")
adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity"); time.sleep(8); shot("dang-nhap")
click("Dùng không cần tài khoản"); time.sleep(2); shot("trang-chu-trong")
click("Thêm nguồn"); fill("Tên nguồn", "Thu"); fill("Đường dẫn M3U", "http://10.0.2.2:8123/k.m3u"); adb("shell", "input", "keyevent", "111"); time.sleep(1); shot("them-nguon")
click("Kiểm tra và lưu"); time.sleep(4); shot("trang-chu")
click("Yêu thích Kênh thử 1"); click("Trực tiếp"); time.sleep(1); shot("truc-tiep")
click("Kênh thử 1"); time.sleep(3)
if find("While using", 1) is None: fails.pop()
for e in nodes():
    if e.get("text") in ("Allow", "ALLOW"): tap(e)
time.sleep(14); shot("dang-xem")
adb("shell", "input", "tap", "1000", "300"); time.sleep(1); shot("dieu-khien")
adb("shell", "input", "keyevent", "4"); time.sleep(3); shot("phat-nho")
click("Trang chủ"); click("Mở chế độ xe"); time.sleep(5); shot("che-do-xe")
click("Cho phép vị trí"); time.sleep(2)
for e in nodes():
    if (e.get("text") or "").startswith("While using"): tap(e); break
time.sleep(2); adb("emu", "geo", "fix", "106.70", "10.77"); time.sleep(3); shot("che-do-xe-gps")
click("Kênh sau"); time.sleep(8); shot("xe-kenh-sau")
adb("shell", "input", "keyevent", "4"); time.sleep(3)
click("Cài đặt"); time.sleep(1); shot("cai-dat"); click("Nền"); click("Tối"); click("Xong"); shot("nen-toi")
click("Thư viện"); shot("thu-vien"); click("Lịch sử"); shot("lich-su")
click("Trực tiếp"); click("Kênh hỏng")
if find("Không phát được", 25) is not None: shot("bao-loi")
crash = adb("logcat", "-d", "-v", "brief", "AndroidRuntime:E", "*:S")
open(f"{OUT}/crash.txt", "w").write(crash)
if "FATAL" in crash: fails.append("app bị dừng"); print(crash[:5000])
print("KẾT QUẢ:", fails or "tốt"); sys.exit(1 if fails else 0)
