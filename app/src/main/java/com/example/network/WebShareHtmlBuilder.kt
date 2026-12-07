package com.example.network

/**
 * Generates the self-contained responsive HTML5/CSS/JS dashboard served in Web Share Mode
 * so any PC/Mac/iPhone browser on the same Wi-Fi/Hotspot can download & upload without installing an app.
 */
object WebShareHtmlBuilder {

    fun buildPage(
        deviceAlias: String,
        allowUpload: Boolean,
        pinRequired: Boolean
    ): String {
        val escapedAlias = escapeHtml(deviceAlias)
        return """
<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>LanDrop • $escapedAlias</title>
<style>
  :root{--bg:#070d19;--card:#0f172a;--card2:#162238;--border:#24344f;--text:#f1f5f9;--muted:#94a3b8;--accent:#22d3ee;--accent2:#0284c7;--ok:#34d399;--err:#f87171}
  *{box-sizing:border-box}
  body{margin:0;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:radial-gradient(circle at top right,#0c243c 0%,var(--bg) 52%);color:var(--text);min-height:100vh;padding:24px 16px 64px}
  .wrap{max-width:860px;margin:0 auto}
  header{display:flex;flex-wrap:wrap;gap:12px;align-items:center;justify-content:space-between;background:var(--card);border:1px solid var(--border);border-radius:20px;padding:18px 22px;margin-bottom:20px}
  .brand{display:flex;align-items:center;gap:12px}
  .dot{width:12px;height:12px;border-radius:50%;background:var(--ok);box-shadow:0 0 12px var(--ok)}
  h1{margin:0;font-size:20px;letter-spacing:-0.02em}
  .sub{font-size:13px;color:var(--muted);margin-top:2px}
  .pill{font-size:12px;font-weight:600;padding:6px 12px;border-radius:999px;background:rgba(34,211,238,.12);color:var(--accent);border:1px solid rgba(34,211,238,.3)}
  .card{background:var(--card);border:1px solid var(--border);border-radius:20px;padding:20px;margin-bottom:18px}
  h2{margin:0 0 12px;font-size:16px;display:flex;align-items:center;justify-content:space-between}
  .btn{appearance:none;border:0;border-radius:12px;padding:10px 16px;font-weight:600;font-size:14px;cursor:pointer;background:linear-gradient(135deg,var(--accent),var(--accent2));color:#04121f;text-decoration:none;display:inline-flex;align-items:center;gap:6px}
  .btn-ghost{background:var(--card2);color:var(--text);border:1px solid var(--border)}
  .item{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:12px 14px;background:var(--card2);border:1px solid var(--border);border-radius:14px;margin-bottom:10px}
  .meta{min-width:0;flex:1}
  .name{font-weight:600;font-size:14px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
  .size{font-size:12px;color:var(--muted);margin-top:2px;font-family:ui-monospace,SFMono-Regular,Menlo,monospace}
  .drop{border:2px dashed var(--border);border-radius:16px;padding:28px 16px;text-align:center;transition:.2s;cursor:pointer;background:rgba(22,34,56,.45)}
  .drop.over{border-color:var(--accent);background:rgba(34,211,238,.08)}
  input[type=text],input[type=password],textarea{width:100%;background:var(--card2);color:var(--text);border:1px solid var(--border);border-radius:12px;padding:10px 12px;font-size:14px;font-family:inherit}
  .bar-bg{height:8px;background:var(--card2);border-radius:99px;overflow:hidden;margin-top:10px;display:none}
  .bar{height:100%;width:0%;background:linear-gradient(90deg,var(--accent),var(--ok));transition:width .1s}
  .status{font-size:13px;color:var(--muted);margin-top:8px;font-family:ui-monospace,monospace}
  .empty{color:var(--muted);font-size:14px;text-align:center;padding:22px 10px}
  .row{display:flex;gap:10px;align-items:center;flex-wrap:wrap}
  .text-box{white-space:pre-wrap;word-break:break-word;background:#0a1222;border-radius:10px;padding:10px;font-size:13px;margin-top:6px;border:1px solid var(--border)}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="brand">
      <div class="dot"></div>
      <div>
        <h1>LanDrop • $escapedAlias</h1>
        <div class="sub">Transfer Lokal P2P • Tanpa Internet • Tanpa Kompresi</div>
      </div>
    </div>
    <span class="pill">Mode Web Share</span>
  </header>

  ${if (pinRequired) """
  <div class="card">
    <h2>PIN Keamanan Diperlukan</h2>
    <div class="row">
      <input id="pinInput" type="password" inputmode="numeric" maxlength="6" placeholder="Masukkan PIN dari perangkat Android…" style="max-width:260px" />
      <button class="btn" onclick="loadItems()">Verifikasi</button>
    </div>
    <div id="pinHint" class="status"></div>
  </div>
  """ else ""}

  <div class="card">
    <h2>
      <span>File &amp; Teks Tersedia</span>
      <button class="btn btn-ghost" onclick="loadItems()">Muat Ulang</button>
    </h2>
    <div id="list"><div class="empty">Memuat daftar item…</div></div>
  </div>

  ${if (allowUpload) """
  <div class="card">
    <h2>Kirim File ke $escapedAlias</h2>
    <div id="dropZone" class="drop" onclick="document.getElementById('fileInput').click()">
      <div style="font-weight:600;font-size:15px">Seret &amp; lepas file di sini atau klik untuk memilih</div>
      <div class="sub" style="margin-top:6px">Mendukung banyak file sekaligus, ukuran besar, tanpa kompresi</div>
      <input id="fileInput" type="file" multiple style="display:none" />
    </div>
    <div id="barBg" class="bar-bg"><div id="bar" class="bar"></div></div>
    <div id="uploadStatus" class="status"></div>
  </div>

  <div class="card">
    <h2>Kirim Teks / Tautan (Clipboard)</h2>
    <textarea id="textInput" rows="3" placeholder="Tulis pesan atau tempel tautan untuk dikirim ke ponsel…"></textarea>
    <div style="margin-top:10px" class="row">
      <button class="btn" onclick="sendText()">Kirim Teks</button>
      <span id="textStatus" class="status" style="margin:0"></span>
    </div>
  </div>
  """ else """
  <div class="card"><div class="empty">Unggahan dari browser sedang dinonaktifkan di perangkat Android.</div></div>
  """}
</div>
<script>
const pinRequired = $pinRequired;
function getPin(){ const el = document.getElementById('pinInput'); return el ? el.value.trim() : ''; }
function fmtBytes(b){
  if(b<1024) return b+' B';
  if(b<1048576) return (b/1024).toFixed(1)+' KB';
  if(b<1073741824) return (b/1048576).toFixed(1)+' MB';
  return (b/1073741824).toFixed(2)+' GB';
}
function esc(s){ return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
async function loadItems(){
  const headers = {};
  if(getPin()) headers['X-LanDrop-Pin'] = getPin();
  const list = document.getElementById('list');
  const pinHint = document.getElementById('pinHint');
  try{
    const res = await fetch('/api/web/items', {headers});
    if(res.status === 401){
      if(pinHint) pinHint.textContent = 'PIN salah atau belum diisi.';
      list.innerHTML = '<div class="empty">Masukkan PIN yang benar untuk melihat item.</div>';
      return;
    }
    if(pinHint) pinHint.textContent = 'PIN terverifikasi.';
    const data = await res.json();
    if(!data.items || data.items.length === 0){
      list.innerHTML = '<div class="empty">Belum ada file yang dibagikan dari perangkat Android.</div>';
      return;
    }
    list.innerHTML = data.items.map(it => {
      if(it.isText){
        return '<div class="item"><div class="meta"><div class="name">Teks • '+esc(it.name)+'</div><div class="text-box">'+esc(it.textContent||'')+'</div></div><button class="btn btn-ghost" onclick="copyTxt(this)" data-txt="'+esc(it.textContent||'')+'">Salin</button></div>';
      }
      const q = getPin() ? ('?pin='+encodeURIComponent(getPin())) : '';
      return '<div class="item"><div class="meta"><div class="name">'+esc(it.relativePath || it.name)+'</div><div class="size">'+fmtBytes(it.sizeBytes)+' • '+esc(it.mimeType)+'</div></div><a class="btn" href="/api/web/download/'+encodeURIComponent(it.id)+q+'">Unduh</a></div>';
    }).join('');
  }catch(e){
    list.innerHTML = '<div class="empty">Gagal memuat daftar item: '+esc(e.message)+'</div>';
  }
}
function copyTxt(btn){
  navigator.clipboard.writeText(btn.getAttribute('data-txt')||'').then(()=>{ btn.textContent='Disalin!'; setTimeout(()=>btn.textContent='Salin',1500); });
}
async function uploadFiles(files){
  if(!files || !files.length) return;
  const barBg = document.getElementById('barBg');
  const bar = document.getElementById('bar');
  const st = document.getElementById('uploadStatus');
  barBg.style.display = 'block';
  for(let i=0;i<files.length;i++){
    const f = files[i];
    await new Promise((resolve)=>{
      const xhr = new XMLHttpRequest();
      const started = Date.now();
      const url = '/api/web/upload?fileName='+encodeURIComponent(f.name)+'&mimeType='+encodeURIComponent(f.type||'application/octet-stream');
      xhr.open('POST', url, true);
      if(getPin()) xhr.setRequestHeader('X-LanDrop-Pin', getPin());
      xhr.setRequestHeader('Content-Type', 'application/octet-stream');
      xhr.upload.onprogress = (ev)=>{
        if(ev.lengthComputable){
          const pct = Math.round((ev.loaded/ev.total)*100);
          bar.style.width = pct+'%';
          const dt = Math.max(0.2, (Date.now()-started)/1000);
          const spd = fmtBytes(ev.loaded/dt)+'/s';
          st.textContent = '('+(i+1)+'/'+files.length+') '+f.name+' — '+pct+'% • '+spd;
        }
      };
      xhr.onload = ()=>{
        if(xhr.status>=200 && xhr.status<300){
          st.textContent = 'Selesai: '+f.name+' ('+(i+1)+'/'+files.length+')';
        }else if(xhr.status===401){
          st.textContent = 'Gagal: PIN keamanan salah.';
        }else{
          st.textContent = 'Gagal mengunggah '+f.name+' (HTTP '+xhr.status+')';
        }
        resolve();
      };
      xhr.onerror = ()=>{ st.textContent = 'Koneksi terputus saat mengirim '+f.name; resolve(); };
      xhr.send(f);
    });
  }
}
async function sendText(){
  const ta = document.getElementById('textInput');
  const st = document.getElementById('textStatus');
  const text = (ta.value||'').trim();
  if(!text){ st.textContent='Teks masih kosong.'; return; }
  const headers = {'Content-Type':'text/plain; charset=utf-8'};
  if(getPin()) headers['X-LanDrop-Pin'] = getPin();
  try{
    const res = await fetch('/api/web/text',{method:'POST',headers,body:text});
    if(res.ok){ ta.value=''; st.textContent='Terkirim ke ponsel!'; }
    else if(res.status===401){ st.textContent='PIN salah.'; }
    else{ st.textContent='Gagal (HTTP '+res.status+')'; }
  }catch(e){ st.textContent='Error: '+e.message; }
}
const fi = document.getElementById('fileInput');
if(fi) fi.addEventListener('change', e => uploadFiles(e.target.files));
const dz = document.getElementById('dropZone');
if(dz){
  dz.addEventListener('dragover', e=>{ e.preventDefault(); dz.classList.add('over'); });
  dz.addEventListener('dragleave', ()=>dz.classList.remove('over'));
  dz.addEventListener('drop', e=>{ e.preventDefault(); dz.classList.remove('over'); uploadFiles(e.dataTransfer.files); });
}
loadItems();
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
