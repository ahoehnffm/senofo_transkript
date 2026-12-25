import os, json
os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")
import numpy as np, pytest, httpx
from senofo import config as C, providers as P, hotkey as H
from senofo.pipeline import Pipeline
from senofo.config import Config

def test_config_roundtrip_no_keys(tmp_path):
    f = tmp_path / "c.json"; c = Config(); c.tone = "knapp"; c.save(f)
    assert Config.load(f).tone == "knapp"
    assert "api" not in f.read_text().lower()

def test_hotkey_parse():
    assert H.parse("<ctrl>+<alt>+space") == frozenset({"ctrl", "alt", "space"})

def test_hotkey_hold(monkeypatch):
    ev = []
    m = H.HotkeyManager(lambda n: ev.append(("p", n)), lambda n: ev.append(("r", n)))
    m.set_bindings({"d": "<ctrl>+<alt>+space"})
    from pynput.keyboard import Key
    for k in (Key.ctrl_l, Key.alt_l, Key.space): m._p(k)
    m._r(Key.space)
    assert ev == [("p", "d"), ("r", "d")]

class FakeResp:
    def __init__(s, code=200, js=None): s.status_code, s._j, s.text = code, js or {}, "x"
    def json(s): return s._j

def test_mistral_polish(monkeypatch):
    monkeypatch.setattr(P, "get_key", lambda p: "k")
    seen = {}
    def post(url, **kw): seen.update(kw, url=url); return FakeResp(js={"choices": [{"message": {"content": " Hallo. "}}]})
    monkeypatch.setattr(httpx, "post", post)
    assert P.MistralPolisher().polish("ähm hallo", "knapp", ["Senofo"]) == "Hallo."
    assert "Senofo" in seen["json"]["messages"][0]["content"] and "knapp" in seen["json"]["messages"][0]["content"]

def test_claude_polish(monkeypatch):
    monkeypatch.setattr(P, "get_key", lambda p: "k")
    monkeypatch.setattr(httpx, "post", lambda url, **kw: FakeResp(js={"content": [{"type": "text", "text": "Hi"}]}))
    assert P.ClaudePolisher().polish("hi", "x") == "Hi"

def test_stt_cloud(monkeypatch):
    monkeypatch.setattr(P, "get_key", lambda p: "k")
    monkeypatch.setattr(httpx, "post", lambda url, **kw: FakeResp(js={"text": "Guten Tag"}))
    a = np.zeros(16000, "float32")
    assert P.ElevenLabsSTT().transcribe(a) == "Guten Tag" and P.MistralSTT().transcribe(a) == "Guten Tag"

def test_missing_key(monkeypatch):
    monkeypatch.setattr(P, "get_key", lambda p: "")
    with pytest.raises(P.ProviderError): P.MistralPolisher().polish("a", "b")

def test_pipeline_fallback_and_polish_error(monkeypatch):
    c = Config(); c.asr_provider = "elevenlabs"; c.asr_fallback = "local"; c.polish_provider = "mistral"
    p = Pipeline(c)
    class Bad:
        def transcribe(self, *a): raise P.ProviderError("netz")
    class Good:
        def transcribe(self, *a): return "ähm hallo welt"
    p._asr = {("elevenlabs", c.whisper_model, c.whisper_compute): Bad(), ("local", c.whisper_model, c.whisper_compute): Good()}
    monkeypatch.setattr("senofo.pipeline.make_polisher", lambda c: type("X", (), {"polish": lambda s, *a: (_ for _ in ()).throw(P.ProviderError("401"))})())
    r = p.run(np.zeros(16000, "float32"))
    assert r.final == "ähm hallo welt" and "Rohtext" in r.note and r.warn

def test_local_only_skips_polish():
    c = Config(); c.local_only = True; assert P.make_polisher(c) is None

def test_ui_smoke(tmp_path, monkeypatch):
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    from PySide6.QtWidgets import QApplication
    from senofo import theme
    from senofo.dialogs import SettingsDialog
    from senofo.overlay import Overlay
    app = QApplication.instance() or QApplication([])
    c = Config(); theme.apply(app, c)
    from PySide6.QtWidgets import QMessageBox
    asked = []; monkeypatch.setattr(QMessageBox, "exec", lambda box: asked.append(box.text()))
    d = SettingsDialog(c); d.tone_text.setPlainText("Neu"); d._save()
    assert asked and c.tones[c.tone] != "Neu"      # Warnung nicht bestätigt: nichts gespeichert
    monkeypatch.setattr(SettingsDialog, "_confirm_prompts", lambda self: True)
    d._save()
    c2 = Config(); assert c.tones[c.tone] == "Neu"
    o = Overlay(); o.show_state("recording", "x"); o.set_level(.3); o._tick(); o.grab(); o.show_state("processing", "y"); o.grab()

def test_settings_reopen(tmp_path, monkeypatch):
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    from senofo import app as A
    from senofo.config import Config
    a = A.App(Config.load(tmp_path / "none.json"))
    a.cfg.first_run = False
    a.open_settings(); d1 = a.settings; assert d1.isVisible()
    d1.close(); assert not d1.isVisible()
    a.open_settings(); assert a.settings.isVisible()
    a.settings._save(); a.open_settings(); assert a.settings.isVisible()
    a._menu(); a._menu(); assert len([x for x in a._m.actions() if x.text().startswith("Einstell")]) == 1

def test_key_file_fallback(tmp_path, monkeypatch):
    import sys, types
    monkeypatch.setattr(C, "CONF_DIR", tmp_path); monkeypatch.setattr(C, "KEYFILE", tmp_path / "k.json")
    bad = types.ModuleType("keyring")
    def boom(*a): raise RuntimeError("no backend")
    bad.set_password = bad.get_password = bad.delete_password = boom
    monkeypatch.setitem(sys.modules, "keyring", bad)
    assert C.set_key("mistral", "abc") == "file" and C.get_key("mistral") == "abc"
    assert oct((tmp_path / "k.json").stat().st_mode)[-3:] == "600"
    C.delete_key("mistral"); assert C.get_key("mistral") == ""

def test_mistral_request_shape(monkeypatch):
    monkeypatch.setattr(P, "get_key", lambda p: "K")
    seen = {}
    def post(url, **kw): seen.update(kw, url=url); return FakeResp(js={"choices": [{"message": {"content": "x"}}]})
    monkeypatch.setattr(httpx, "post", post)
    P.test_connection("mistral")
    assert seen["url"] == "https://api.mistral.ai/v1/chat/completions" and seen["headers"]["Authorization"] == "Bearer K"

def _run_app(tmp_path, monkeypatch, asr, pol, fake_post, fallback=""):
    """Echter Ablauf: App -> stop_recording -> Pipeline -> HTTP (gemockt) -> Einfügen (gemockt)."""
    import time
    from PySide6.QtWidgets import QApplication
    from senofo import app as A, paste
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    monkeypatch.setattr(P, "get_key", lambda p: "KEY-" + p)
    monkeypatch.setattr(httpx, "post", fake_post)
    pasted = []
    monkeypatch.setattr(paste, "insert_text", lambda t: pasted.append(t) or True)
    monkeypatch.setattr(A.sounds, "play", lambda *a, **k: None)
    c = Config(); c.first_run = False; c.asr_provider = asr; c.polish_provider = pol; c.asr_fallback = fallback; c.sounds = False
    a = A.App(c)
    class FakeRec:
        def stop(self): return (np.random.randn(16000) * 0.1).astype("float32")
    a.rec = FakeRec(); a.state = "recording"
    a.stop_recording()
    for _ in range(100):
        QApplication.processEvents(); time.sleep(0.02)
        if pasted: break
    return a, pasted

def test_real_flow_mistral_both(tmp_path, monkeypatch):
    calls = []
    def post(url, **kw):
        calls.append((url, kw["headers"]))
        if "audio/transcriptions" in url: return FakeResp(js={"text": "ähm hallo welt"})
        return FakeResp(js={"choices": [{"message": {"content": "Hallo Welt."}}]})
    a, pasted = _run_app(tmp_path, monkeypatch, "mistral", "mistral", post)
    assert [u for u, _ in calls] == ["https://api.mistral.ai/v1/audio/transcriptions", "https://api.mistral.ai/v1/chat/completions"]
    assert all(h["Authorization"] == "Bearer KEY-mistral" for _, h in calls)
    assert pasted == ["Hallo Welt."]

def test_real_flow_settings_change_applies(tmp_path, monkeypatch):
    calls = []
    def post(url, **kw):
        calls.append(url); return FakeResp(js={"text": "x"} if "audio" in url else {"choices": [{"message": {"content": "Y"}}]})
    a, pasted = _run_app(tmp_path, monkeypatch, "mistral", "none", post)
    assert calls == ["https://api.mistral.ai/v1/audio/transcriptions"]     # Politur aus -> kein Chat-Aufruf
    a.cfg.polish_provider = "mistral"; a.pipe.reload(a.cfg)
    r = a.pipe.run(np.ones(16000, "float32") * .1)
    assert r.final == "Y" and calls[-1].endswith("/chat/completions") and r.via == "mistral → mistral"

def test_asr_failure_is_visible_not_silent(tmp_path, monkeypatch):
    def post(url, **kw): return FakeResp(code=401)
    a, pasted = _run_app(tmp_path, monkeypatch, "mistral", "mistral", post, fallback="")
    assert pasted == [] and a.overlay.state == "error"

def test_saved_config_file_roundtrip_through_real_pipeline(tmp_path, monkeypatch):
    """Einstellungen speichern -> frische Config von Datei -> echte Pipeline -> Mistral (HTTP gemockt)."""
    import time
    from PySide6.QtWidgets import QApplication
    from senofo import app as A, paste, theme
    from senofo.dialogs import SettingsDialog
    f = tmp_path / "config.json"
    monkeypatch.setattr(C, "CONF_FILE", f); monkeypatch.setattr(A, "CONF_FILE", f)
    monkeypatch.setattr(C, "KEYFILE", tmp_path / "k.json"); monkeypatch.setattr(C, "CONF_DIR", tmp_path)
    import keyring
    store = {}
    monkeypatch.setattr(keyring, "set_password", lambda s, p, k: store.__setitem__(p, k))
    monkeypatch.setattr(keyring, "get_password", lambda s, p: store.get(p))
    qa = QApplication.instance() or QApplication([])
    c = Config(); theme.apply(qa, c)
    d = SettingsDialog(c)
    d.asr.setCurrentIndex(d.asr.findData("mistral")); d.pol.setCurrentIndex(d.pol.findData("mistral"))
    d.asr_fb.setCurrentIndex(d.asr_fb.findData(""))
    d.key_edits["mistral"].setText("MK"); d._save()
    assert json.loads(f.read_text())["asr_provider"] == "mistral" and json.loads(f.read_text())["polish_provider"] == "mistral"
    c2 = Config.load()                                  # wie ein Neustart der App
    assert (c2.asr_provider, c2.polish_provider, c2.local_only) == ("mistral", "mistral", False)
    assert P.get_key("mistral") == "MK"                 # gleicher Speicher wie beim Test-Button
    calls = []
    def post(url, **kw):
        calls.append((url, kw["headers"]["Authorization"]))
        return FakeResp(js={"text": "ähm test"} if "audio" in url else {"choices": [{"message": {"content": "Test."}}]})
    monkeypatch.setattr(httpx, "post", post)
    r = Pipeline(c2).run(np.ones(16000, "float32") * .1)
    assert r.final == "Test." and [u.split("/v1/")[1] for u, _ in calls] == ["audio/transcriptions", "chat/completions"]
    assert all(a == "Bearer MK" for _, a in calls)

def test_stats_periods(tmp_path):
    from datetime import datetime
    from senofo import stats
    db = tmp_path / "s.db"; now = datetime(2026, 12, 17, 12, 0)   # Donnerstag
    ts = lambda y, m, d: int(datetime(y, m, d, 10).timestamp())
    stats.record(10, 6, "local", "mistral", "neutral", path=db, ts=ts(2026, 12, 17))   # heute
    stats.record(20, 6, "local", "mistral", "neutral", path=db, ts=ts(2026, 12, 15))   # Di, diese Woche
    stats.record(40, 6, "local", "mistral", "neutral", path=db, ts=ts(2026, 12, 2))    # Monat
    stats.record(80, 6, "local", "mistral", "neutral", path=db, ts=ts(2026, 11, 20))   # Vormonat
    t = stats.totals(db, now)
    assert (t["day"]["words"], t["week"]["words"], t["month"]["words"], t["all"]["words"]) == (10, 30, 70, 150)
    s = stats.series("day", 3, db, now); assert [v for _, v in s] == [0, 20 - 20 + 0, 10] or s[-1][1] == 10
    assert sum(v for _, v in stats.series("month", 2, db, now)) == 150
    assert stats.unsynced(db) == []   # anonyme Zähler werden nie hochgeladen

def test_stats_view(tmp_path, monkeypatch):
    from senofo import stats, statsview, theme
    from PySide6.QtWidgets import QApplication
    monkeypatch.setattr(stats, "DB", tmp_path / "s.db")
    stats.record(5, 3, "local", None, "roh")
    app = QApplication.instance() or QApplication([]); theme.apply(app, Config())
    d = statsview.StatsDialog(); d.show_period("month"); d.show_period("week"); d.grab()

def test_cloud_sync_and_claim(tmp_path, monkeypatch):
    from senofo import cloud, stats
    db = tmp_path / "s.db"; monkeypatch.setattr(stats, "DB", db)
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json"); monkeypatch.setattr(C, "KEYFILE", tmp_path / "k.json"); monkeypatch.setattr(C, "CONF_DIR", tmp_path)
    store = {}
    import keyring
    monkeypatch.setattr(keyring, "set_password", lambda s, p, k: store.__setitem__(p, k)); monkeypatch.setattr(keyring, "get_password", lambda s, p: store.get(p))
    stats.record(7, 3, "local", None, "roh")                      # anonym
    sent = []
    remote = [{"id": "r1", "ts": "2026-12-16T10:00:00+00:00", "words": 100, "seconds": 5, "asr": "x", "polish": None, "tone": "t", "mode": "ai", "device": "pc2"}]
    def req(method, url, **kw):
        if "grant_type=password" in url: return FakeResp(js={"access_token": "T", "refresh_token": "R", "expires_in": 3600, "user": {"id": "U1", "email": "a@b.c"}})
        if method == "POST" and "senofo_usage_events" in url: sent.extend(kw["json"]); return FakeResp(code=201)
        if "senofo_tones" in url or "senofo_dict" in url: return FakeResp(js=[]) if method == "GET" else FakeResp(code=201)
        if method == "GET": return FakeResp(js=remote)
        raise AssertionError(url)
    monkeypatch.setattr(httpx, "request", req)
    cfg = Config(); cl = cloud.Cloud(cfg); cl.sign_in("a@b.c", "pw"); cl.sync()
    assert cfg.account_uid == "U1" and len(sent) == 1 and sent[0]["words"] == 7
    assert "pw" not in json.dumps(vars(cfg)) and store["supabase_refresh"] == "R"
    assert stats.totals(db, uid="U1")["all"]["words"] == 107     # eigene + anderes Gerät
    assert stats.totals(db, uid=None)["all"]["words"] == 0       # abgemeldet: Konto-Daten nicht sichtbar
    assert stats.unsynced(db, uid="U1") == []

def test_cloud_error_messages(monkeypatch):
    from senofo import cloud
    class R:
        status_code = 400; text = ""
        def json(self): return {"error_description": "Invalid login credentials"}
    monkeypatch.setattr(httpx, "request", lambda *a, **k: R())
    with pytest.raises(cloud.CloudError, match="falsch"): cloud.Cloud(Config()).sign_in("a", "b")

def test_updater_versions_and_due(tmp_path, monkeypatch):
    from senofo import updater as U
    assert U.is_newer("0.4.0", "0.3.1") and U.is_newer("0.10.0", "0.9.9")
    assert not U.is_newer("0.3.1", "0.3.1") and not U.is_newer("x", "0.3.1")
    c = Config(); c.update_interval = "weekly"; c.update_last_check = 1000
    assert not U.due(c, now=1000 + 6 * 86400) and U.due(c, now=1000 + 7 * 86400)
    c.update_interval = "never"; assert not U.due(c, now=10**9)

def test_updater_check(tmp_path, monkeypatch):
    from senofo import updater as U
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json"); monkeypatch.setattr(U, "get_key", lambda p: "")
    class R:
        status_code = 200; text = '__version__ = "9.9.9"\n'
        def raise_for_status(self): pass
    monkeypatch.setattr(U.httpx, "get", lambda *a, **k: R())
    c = Config(); saved = []; monkeypatch.setattr(Config, "save", lambda self, p=None: saved.append(1))
    assert U.check(c, now=5) == "9.9.9" and c.update_last_check == 5 and saved
    R.status_code = 404
    with pytest.raises(RuntimeError): U.latest_version()

def test_tones_custom_crud(tmp_path, monkeypatch):
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    from PySide6.QtWidgets import QApplication
    from senofo.dialogs import SettingsDialog
    app = QApplication.instance() or QApplication([])
    c = Config(); d = SettingsDialog(c)
    d._tone_new(); d.tone_name.setText("Mein Ton"); d.tone_text.setPlainText("Pirat"); d._save()
    assert c.tones["Mein Ton"] == "Pirat" and c.tone == "Mein Ton"
    d = SettingsDialog(c); d.tone_name.setText("Piratig"); d._tone_commit()
    assert "Piratig" in d._tones_work and "Mein Ton" not in d._tones_work
    d._tone_del(); assert "Piratig" not in d._tones_work
    d._shown = "knapp"; d.tone_text.setPlainText("x"); d._tone_commit(); d._tone_del()
    assert d._tones_work["knapp"] == C.DEFAULT_TONES["knapp"]
    d._save(); assert set(C.DEFAULT_TONES) <= set(c.tones) and c.tone in c.tones

def test_load_keeps_custom_and_restores_defaults(tmp_path):
    f = tmp_path / "c.json"; c = Config(); c.tones = {"x": "y", "neutral": "mein"}; c.save(f)
    l = Config.load(f); assert l.tones["x"] == "y" and l.tones["neutral"] == "mein" and "formell" in l.tones

# --- Tonfall-Sync
from senofo import tonesync as TS

def _iso(ms): return TS._iso(ms)

def test_tones_edit_marks_dirty():
    c = Config(); c.account_uid = "u"; c.tones_uid = "u"
    orig = dict(c.tones); w = dict(orig); w["mein"] = "x"; w["neutral"] = "anders"; del w["locker"]
    TS.apply_edit(c, orig, w)
    m = c.tones_meta
    assert m["mein"]["dirty"] and not m["mein"]["deleted"]
    assert m["neutral"]["dirty"] and not m["neutral"]["deleted"] and c.tones["neutral"] == "anders"
    assert m["locker"]["deleted"] and c.tones["locker"] == C.DEFAULT_TONES["locker"]   # Standard kommt zurück
    w2 = dict(c.tones); w2["neutral"] = C.DEFAULT_TONES["neutral"]
    TS.apply_edit(c, dict(c.tones), w2)
    assert c.tones_meta["neutral"]["deleted"]       # Zurücksetzen = Tombstone

def test_tones_merge_lww_and_tombstone():
    c = Config(); c.tones["a"] = "lokal"; c.tones_meta = {"a": {"t": 2000, "deleted": False, "dirty": True}}
    rows = [{"name": "a", "prompt": "alt", "deleted": False, "updated_at": _iso(1000)},
            {"name": "b", "prompt": "neu", "deleted": False, "updated_at": _iso(3000)},
            {"name": "neutral", "prompt": "ov", "deleted": False, "updated_at": _iso(3000)}]
    assert TS.merge(c, rows)
    assert c.tones["a"] == "lokal" and c.tones_meta["a"]["dirty"]          # lokal neuer
    assert c.tones["b"] == "neu" and c.tones["neutral"] == "ov"
    TS.merge(c, [{"name": "b", "prompt": "", "deleted": True, "updated_at": _iso(4000)},
                 {"name": "neutral", "prompt": "", "deleted": True, "updated_at": _iso(4000)}])
    assert "b" not in c.tones and c.tones["neutral"] == C.DEFAULT_TONES["neutral"]

def test_tones_sync_roundtrip(monkeypatch, tmp_path):
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    c = Config(); c.account_uid = "u"; c.tones["mein"] = "p"
    sent = []
    class FakeCloud:
        cfg = c
        def _ensure(s): pass
        def _h(s): return {}
        def _req(s, m, path, **kw):
            if m == "GET": return FakeResp(js=[{"name": "fern", "prompt": "f", "deleted": False, "updated_at": _iso(5000)}])
            sent.append(kw["json"]); return FakeResp()
    assert TS.sync(FakeCloud())
    assert c.tones["fern"] == "f"
    assert [x["name"] for x in sent[0]] == ["mein"] and not c.tones_meta["mein"]["dirty"]

# --- Wörterbuch-Sync
from senofo import dictsync as DS

def test_dict_edit_and_merge():
    c = Config(); c.dictionary = ["a", "b"]
    DS.apply_edit(c, ["b", "c", "c", " "])
    assert c.dictionary == ["b", "c"]
    assert c.dict_meta["a"]["deleted"] and c.dict_meta["c"]["dirty"] and "b" not in c.dict_meta
    c.dict_meta["c"]["t"] = 2000
    DS.merge(c, [{"word": "c", "deleted": True, "updated_at": _iso(1000)},
                 {"word": "x", "deleted": False, "updated_at": _iso(3000)},
                 {"word": "b", "deleted": True, "updated_at": _iso(3000)}])
    assert c.dictionary == ["c", "x"] and c.dict_meta["b"]["deleted"]

def test_dict_sync_roundtrip(monkeypatch, tmp_path):
    monkeypatch.setattr(C, "CONF_FILE", tmp_path / "c.json")
    c = Config(); c.account_uid = "u"; c.dictionary = ["lokal"]; sent = []
    class FakeCloud:
        cfg = c
        def _ensure(s): pass
        def _h(s): return {}
        def _req(s, m, path, **kw):
            if m == "GET": return FakeResp(js=[{"word": "fern", "deleted": False, "updated_at": _iso(5000)}])
            sent.append(kw["json"]); return FakeResp()
    assert DS.sync(FakeCloud())
    assert set(c.dictionary) == {"lokal", "fern"}
    assert [x["word"] for x in sent[0]] == ["lokal"] and not c.dict_meta["lokal"]["dirty"]
