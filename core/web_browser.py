"""Navegador interno BeatSync (Spotify Web + YouTube Music) via Edge WebView2 (pywebview).

Roda em processo dedicado (para não conflitar com a main thread do CustomTkinter) e envia
links selecionados de volta para o BeatSync Desktop via arquivo IPC temporário.
A sessão do navegador fica 100% isolada do motor de download BeatSyncYtdl.
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Optional

from gui_settings import APP_DATA_DIR

_OVERLAY_JS = r"""
(function(){
  if (window.__bsBarInjected) return;
  window.__bsBarInjected = true;

  function detectLink(u) {
    if (!u) return null;
    var low = u.toLowerCase();
    if (low.indexOf('open.spotify.com/') !== -1) {
      if (low.indexOf('/playlist/') !== -1) return {url: u, label: 'Carregar Playlist Spotify', src: 'Spotify'};
      if (low.indexOf('/album/') !== -1) return {url: u, label: 'Carregar Álbum Spotify', src: 'Spotify'};
      if (low.indexOf('/track/') !== -1) return {url: u, label: 'Carregar Música Spotify', src: 'Spotify'};
      if (low.indexOf('/artist/') !== -1) return {url: u, label: 'Carregar Artista Spotify', src: 'Spotify'};
      return null;
    }
    if (low.indexOf('music.youtube.com/') !== -1 || low.indexOf('youtube.com/') !== -1 || low.indexOf('youtu.be/') !== -1) {
      var src = low.indexOf('music.youtube.com/') !== -1 ? 'YT Music' : 'YouTube';
      if (low.indexOf('list=') !== -1) return {url: u, label: 'Carregar Playlist ' + src, src: src};
      if (low.indexOf('watch?v=') !== -1 || low.indexOf('youtu.be/') !== -1) return {url: u, label: 'Carregar Música ' + src, src: src};
      return null;
    }
    return null;
  }

  var bar = document.createElement('div');
  bar.id = 'beatsync-floating-bar';
  bar.style.cssText = [
    'position:fixed', 'bottom:16px', 'left:50%', 'transform:translateX(-50%)',
    'z-index:2147483647', 'display:flex', 'align-items:center', 'gap:8px',
    'background:rgba(17,17,22,0.95)', 'backdrop-filter:blur(10px)',
    'border:1px solid #1DB954', 'border-radius:999px',
    'padding:8px 14px', 'box-shadow:0 10px 30px rgba(0,0,0,0.55)',
    'font-family:system-ui,-apple-system,Segoe UI,sans-serif', 'color:#f5f5f7',
    'font-size:12.5px', 'user-select:none'
  ].join(';');

  function makeBtn(txt, bg, fg, onClick) {
    var b = document.createElement('button');
    b.textContent = txt;
    b.style.cssText = 'border:none;border-radius:999px;padding:6px 12px;font-weight:700;font-size:12px;cursor:pointer;background:' + bg + ';color:' + fg + ';transition:.15s;white-space:nowrap;';
    b.onclick = onClick;
    return b;
  }

  var btnYtm = makeBtn('YT Music', '#252530', '#ff6b63', function(){ location.href = 'https://music.youtube.com/'; });
  var btnSp = makeBtn('Spotify', '#252530', '#1DB954', function(){ location.href = 'https://open.spotify.com/'; });
  var btnImport = makeBtn('Navegue até uma playlist ou música...', '#23232c', '#9a9aa8', function(){});
  btnImport.disabled = true;

  var dlSvg = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" style="vertical-align:-2px;margin-right:6px"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>';
  var toast = document.createElement('span');
  toast.style.cssText = 'color:#1ed760;font-weight:700;font-size:12px;display:none;padding:0 4px;';
  toast.textContent = 'Enviado!';

  bar.appendChild(btnYtm);
  bar.appendChild(btnSp);
  bar.appendChild(btnImport);
  bar.appendChild(toast);

  function mount() {
    if (document.body && !document.getElementById('beatsync-floating-bar')) {
      document.body.appendChild(bar);
    }
  }

  var lastUrl = '';
  function tick() {
    mount();
    var u = location.href || '';
    if (u === lastUrl) return;
    lastUrl = u;
    var info = detectLink(u);
    if (info) {
      btnImport.disabled = false;
      btnImport.innerHTML = dlSvg + info.label;
      btnImport.style.background = '#1DB954';
      btnImport.style.color = '#000';
      btnImport.onclick = function() {
        if (window.pywebview && window.pywebview.api) {
          window.pywebview.api.import_url(info.url);
          toast.style.display = 'inline';
          setTimeout(function(){ toast.style.display = 'none'; }, 2200);
        }
      };
    } else {
      btnImport.disabled = true;
      btnImport.textContent = 'Abra uma playlist ou música para importar';
      btnImport.style.background = '#23232c';
      btnImport.style.color = '#9a9aa8';
      btnImport.onclick = function(){};
    }
  }

  setInterval(tick, 500);
  tick();
})();
"""


def run_explore_browser_process(initial_site: str, ipc_file: str) -> int:
    """Executa a janela do navegador interno (Edge WebView2) na main thread do processo filho."""
    try:
        import webview
    except ImportError:
        return 2

    start_url = "https://open.spotify.com/" if initial_site == "spotify" else "https://music.youtube.com/"
    ipc_path = Path(ipc_file)
    profile_dir = APP_DATA_DIR / "webview_profile"
    profile_dir.mkdir(parents=True, exist_ok=True)

    class _BridgeApi:
        def import_url(self, url: str) -> bool:
            try:
                payload = {"url": str(url).strip(), "ts": time.time()}
                ipc_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
                return True
            except Exception:
                return False

    win = webview.create_window(
        title="BeatSync — Explorar Spotify & YouTube Music (Sessão Isolada)",
        url=start_url,
        width=1180,
        height=760,
        min_size=(820, 560),
        js_api=_BridgeApi(),
    )

    def _on_loaded() -> None:
        try:
            win.evaluate_js(_OVERLAY_JS)
        except Exception:
            pass

    win.events.loaded += _on_loaded
    webview.start(private_mode=False, storage_path=str(profile_dir))
    return 0


def launch_explore_browser_subprocess(entry_script: Optional[Path], initial_site: str = "ytm") -> tuple[subprocess.Popen, Path]:
    """Lança o navegador interno em processo separado e retorna (proc, ipc_file)."""
    fd, tmp_name = tempfile.mkstemp(prefix="beatsync_explore_", suffix=".json")
    os.close(fd)
    ipc_path = Path(tmp_name)
    ipc_path.write_text("", encoding="utf-8")

    if getattr(sys, "frozen", False):
        cmd = [sys.executable, "--explore-browser", f"--site={initial_site}", f"--ipc={ipc_path}"]
    else:
        script = str(entry_script or Path(__file__).resolve().parent.parent / "app.py")
        cmd = [sys.executable, script, "--explore-browser", f"--site={initial_site}", f"--ipc={ipc_path}"]

    proc = subprocess.Popen(cmd)
    return proc, ipc_path
