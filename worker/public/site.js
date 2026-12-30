const $ = (id) => document.getElementById(id);
try {
  const r = await fetch('/api/config');
  if (!r.ok) throw 0;
  const { apk, look } = await r.json();
  $('name').textContent = look.name;
  if (apk.url) {
    $('dl').href = apk.url; $('dl').hidden = false;
    const mb = apk.size ? `, ${(apk.size / 1048576).toFixed(1).replace('.', ',')} MB` : '';
    const d = apk.date ? `, ngày ${apk.date.split('-').reverse().join('/')}` : '';
    $('ver').textContent = `Bản ${apk.version}${d}${mb}. Cần Android 8 trở lên.`;
    if (apk.notes) { $('new').hidden = false; $('notes').textContent = apk.notes; $('sha').textContent = apk.sha256; }
  } else $('ver').textContent = 'Bản đầu tiên sắp có. Hãy quay lại sau.';
} catch { $('ver').textContent = 'Chưa kiểm tra được phiên bản. Hãy tải lại trang.'; }
