#!/data/data/com.termux/files/usr/bin/bash
# CORE <-> Termux Bridge helper v4.0.7 pipeline v2: Samsung first, 47821.
# Long-poll dispatch (no 2s sleep), 3 lanes (3rd urgent-reserved),
# streamed output chunks, metrics ~/.core-helper-metrics.json, one
# owner flock ~/.core-helper.lock (shared with core-tools helper —
# the two helpers can no longer both run). Pairing imported to
# ~/.secmon_token mode 600 then deleted; token never printed.
# Conceal/guard deferred. No clipboard ISSUES copying.
#   --install [--no-doctor]  ~/bin/core-helper + Boot autostart
#   --start                  start watchdog detached (one owner)
#   --doctor                 pairing/heartbeat truth + stored ISSUES (manual copy only)
#   (no args)                poll loop (watchdog owns restart)
set -u
export PATH="$HOME/bin:/data/data/com.termux/files/usr/bin:$PATH"
TOKEN_FILE="$HOME/.secmon_token"
LOCK="$HOME/.core-helper.lock"
LOG="$HOME/.core-helper.log"
CANDIDATES="$HOME/storage/downloads/secmon-bridge $HOME/downloads/secmon-bridge"
SHARED=""
for d in $CANDIDATES; do
  if mkdir -p "$d" 2>/dev/null && [ -w "$d" ]; then SHARED="$d"; break; fi
done
[ -n "$SHARED" ] || SHARED="$HOME/downloads/secmon-bridge"

import_pairing() {
  for d in $CANDIDATES; do
    f="$d/pairing.txt"; [ -f "$f" ] || continue
    tok=$(sed -n 's/^token=//p' "$f" | head -1 | tr -d '\r\n ')
    if [ "${#tok}" -ge 16 ]; then
      umask 077; printf '%s' "$tok" > "$TOKEN_FILE"; chmod 600 "$TOKEN_FILE"
      rm -f "$f"; echo "paired: token imported (mode 600), pairing file deleted"; return 0
    fi
    echo "pairing file present but invalid — tap Auto-connect in CORE again"; return 1
  done
  [ -s "$TOKEN_FILE" ]
}

send() {
  # Robust socket send: bridge down returns rc=1, NEVER kills helper
  # (old dev-tcp exec could terminate the shell on failure).
  [ -s "$TOKEN_FILE" ] || { echo "DENIED no token — tap Auto-connect in CORE"; return 1; }
  python3 - "$1" "$TOKEN_FILE" <<'PY' 2>/dev/null
import socket,sys
cmd,tf=sys.argv[1],sys.argv[2]
try: tok=open(tf).read().strip()
except Exception: print("DENIED no token"); sys.exit(1)
try:
    s=socket.create_connection(("127.0.0.1",47821),timeout=5)
    s.sendall((tok+" "+cmd+"\n").encode())
    data=b""
    while b"\n" not in data:
        chunk=s.recv(65536)
        if not chunk: break
        data+=chunk
    print(data.decode(errors="replace").splitlines()[0] if data else "")
except Exception as e:
    print("bridge unreachable 127.0.0.1:47821 — CORE Bridge ON? tap Auto-connect"); sys.exit(1)
PY
}

ISSUES_FILE="$HOME/.bridge-issues.txt"
copy_issues() {
  # v4.0.7: NEVER copy issues to clipboard. Store only; manual
  # copy is CORE Copy issues button / `core issues` in Termux.
  mkdir -p "$HOME/downloads" 2>/dev/null && cp "$ISSUES_FILE" "$HOME/downloads/issues.txt" 2>/dev/null \
    && echo "[ISSUES stored ~/downloads/issues.txt — clipboard untouched]" \
    || echo "[ISSUES stored $ISSUES_FILE — clipboard untouched]"
}
doctor() {
  out=$(doctor_body 2>&1); rc=$?
  printf '%s\n' "$out"
  { echo "ISSUES bridge v4.0.7 doctor rc=$rc"
    printf '%s\n' "$out" | grep -iE 'FAIL|PENDING|WARN' | awk '!seen[$0]++' | sed 's/^/- /' | head -n 5
  } > "$ISSUES_FILE"
  # v4.0.7: no automatic clipboard copying, failure or success
  copy_issues
  return $rc
}
doctor_body() {
  echo "SecMon Bridge v4.0.7 doctor — Samsung first/default 47821, verde/TV relay fallback; conceal/guard deferred"
  import_pairing >/dev/null 2>&1 || true
  [ -s "$TOKEN_FILE" ] && chmod 600 "$TOKEN_FILE" && echo "PASS token file mode 600" \
    || echo "FAIL token — tap Auto-connect in CORE (no typing), rerun core bridge doctor"
  echo "queue dir: $SHARED"
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "PASS helper watchdog running pid=$(cat "$LOCK") one owner"
  else echo "WARN helper watchdog not running — fix: core bridge repair"; fi
  [ -x "$HOME/.termux/boot/core-helper" ] && echo "PASS Boot autostart ~/.termux/boot/core-helper" \
    || echo "WARN Boot autostart missing — fix: core bridge install"
  grep -qs '^allow-external-apps=true' "$HOME/.termux/termux.properties" 2>/dev/null \
    && echo "PASS allow-external-apps=true (CORE auto-start)" \
    || echo "WARN allow-external-apps missing — fix: core bridge install"
  [ -f "$HOME/.core-helper-metrics.json" ] && echo "helper metrics: $(cat "$HOME/.core-helper-metrics.json")"
  m=$(send "shell metrics" 2>/dev/null); [ -n "$m" ] && [ "$m" != "UNKNOWN" ] && echo "pipeline: $m"
  r=$(send ping 2>/dev/null)
  if [ "$r" = "PONG" ]; then echo "Samsung A42 bridge CONNECTED 127.0.0.1:47821 (default route, heartbeat+auth)"; else
    echo "Samsung A42 bridge PENDING heartbeat: $r fix: core bridge repair"; return 2; fi
  for dev in verde tv; do
    if ssh -o BatchMode=yes -o ConnectTimeout=5 "$dev" 'echo ok' >/dev/null 2>&1; then
      echo "$dev bridge CONNECTED (relay fallback, ssh)"
    else echo "$dev bridge PENDING (relay fallback) fix: core repair"; fi
  done
}
install_helper() {
  mkdir -p "$HOME/bin" "$HOME/.termux" "$HOME/.termux/boot"
  src="$0"; [ -f "$src" ] || src="$HOME/downloads/secmon-clean/scripts/termux-bridge.sh"
  cp -f "$src" "$HOME/bin/core-helper" 2>/dev/null || \
    cp -f "$HOME/downloads/secmon-clean/scripts/termux-bridge.sh" "$HOME/bin/core-helper"
  chmod +x "$HOME/bin/core-helper"
  grep -qs '^allow-external-apps=true' "$HOME/.termux/termux.properties" 2>/dev/null || \
    echo 'allow-external-apps=true' >> "$HOME/.termux/termux.properties"
  printf '#!/data/data/com.termux/files/usr/bin/bash\ntermux-wake-lock\n"%s/bin/core-helper" --start\n' "$HOME" \
    > "$HOME/.termux/boot/core-helper"
  chmod +x "$HOME/.termux/boot/core-helper"
  echo "installed: ~/bin/core-helper + Boot autostart + allow-external-apps=true"
  [ "${1:-}" = "--no-doctor" ] || doctor
}
start_helper() {
  [ -x "$HOME/bin/core-helper" ] || install_helper --no-doctor >/dev/null 2>&1 || true
  termux-wake-lock 2>/dev/null || true
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "helper already running pid=$(cat "$LOCK") — one owner"; return 0; fi
  # never unlink flock file (two-owner race)
  [ -f "$LOG" ] && [ "$(wc -c < "$LOG" 2>/dev/null || echo 0)" -gt 1048576 ] && mv -f "$LOG" "$LOG.1" 2>/dev/null || true
  setsid nohup bash "$HOME/bin/core-helper" --watchdog >>"$LOG" 2>&1 < /dev/null &
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
    [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null && break; sleep 0.25; done
  if [ -f "$LOCK" ] && kill -0 "$(cat "$LOCK" 2>/dev/null)" 2>/dev/null; then
    echo "OK helper watchdog started pid=$(cat "$LOCK") log=$LOG"
  else echo "PENDING helper start — see $LOG; fix: core bridge doctor"; return 2; fi
}
case "${1:-}" in
  --install) install_helper "${2:-}"; exit 0 ;;
  --start) start_helper; exit $? ;;
  --doctor) doctor; exit $? ;;
  --issues) [ -f "$ISSUES_FILE" ] || echo "ISSUES bridge v4.0.7 — no previous run" > "$ISSUES_FILE"; copy_issues; exit 0 ;;
  --once) import_pairing >/dev/null 2>&1; send ping; exit $? ;;
  --setup) pkg install -y tmux termux-api python 2>/dev/null || true; install_helper; start_helper; exit 0 ;;
  --watchdog) ;;  # fall through to poll loop with restart wrapper below
  "") ;;
  *) echo "usage: core-helper [--install|--start|--doctor|--once]"; exit 2 ;;
esac
# One owner + pipeline v2 engine (embedded python, persistent process)
exec python3 - "$HOME" <<'PYEOF'
import fcntl, os, signal, socket, subprocess, sys, threading, time
# ---- Bridge helper engine v2 (longpoll + lanes + streaming) ----
# One persistent python process (no python spawn per poll, no 2s
# sleep): server holds `shell pollwait` until a job is enqueued, so
# dispatch is ~instant. 3 concurrent lanes, 3rd reserved for urgent
# (cam-share) so a long scan/repair never blocks Text link. Output
# streams back in chunks while the job runs (card shows live tail,
# cancel via CANCELLED chunk reply). Legacy CORE (no HELLO 2) falls
# back to fast 0.3s poll + cmd.txt/out.txt files. Metrics JSON at
# ~/.core-helper-metrics.json. Token never printed/logged.
import base64 as _b64
import json as _json
import queue as _queue
import random as _random
from concurrent.futures import ThreadPoolExecutor as _Pool

class HelperEngine:
    LANES = 3          # concurrent jobs
    RESERVE_AT = 2     # at >=2 running, only urgent jobs claim lane 3
    LONGPOLL_MS = 20000
    CHUNK_BYTES = 8192
    OUT_CAP = 524288

    def __init__(self, home, token_file, candidates, lock_path,
                 metrics_path, log=print):
        self.home = home; self.token_file = token_file
        self.candidates = candidates; self.lock_path = lock_path
        self.metrics_path = metrics_path; self.log = log
        self.protocol = 0; self.active = 0; self.state = "starting"
        self._state_logged = ""
        self._cond = threading.Condition()
        self._poll_sock = None; self._wake = False
        self._tok = ""; self._tok_mtime = 0; self._pair_check = 0
        self.m = {"polls": 0, "longpolls": 0, "reconnects": 0,
                  "jobs": 0, "done": 0, "failed": 0, "chunks": 0,
                  "bytes": 0, "job_ms_total": 0, "last_job_ms": 0,
                  "errors": 0, "done_retries": 0}
        self._started = time.time(); self._last_ok = 0
        self._metrics_at = 0

    # -- pairing / token (cached, mtime-checked) --
    def shared_dir(self):
        for d in self.candidates:
            try:
                os.makedirs(d, exist_ok=True)
                if os.access(d, os.W_OK):
                    return d
            except Exception:
                continue
        return self.candidates[-1]

    def import_pairing(self, force=False):
        now = time.time()
        if not force and now - self._pair_check < 2:
            return bool(self._tok)
        self._pair_check = now
        for d in self.candidates:
            f = os.path.join(d, "pairing.txt")
            if not os.path.isfile(f):
                continue
            try:
                tok = ""
                for line in open(f):
                    if line.startswith("token="):
                        tok = line.split("=", 1)[1].strip()
                if len(tok) >= 16:
                    fd = os.open(self.token_file,
                                 os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
                    os.write(fd, tok.encode()); os.close(fd)
                    os.chmod(self.token_file, 0o600); os.remove(f)
                    self._tok = tok
                    try: self._tok_mtime = os.path.getmtime(self.token_file)
                    except Exception: pass
                    return True
            except Exception:
                return False
        return bool(self.token())

    def token(self):
        try:
            mt = os.path.getmtime(self.token_file)
            if mt != self._tok_mtime or not self._tok:
                self._tok = open(self.token_file).read().strip()
                self._tok_mtime = mt
        except Exception:
            self._tok = ""
        return self._tok

    # -- one request, one line reply; socket registered so a lane
    #    freeing up can wake an urgent-only longpoll immediately --
    def send(self, cmd, timeout=5, register=False):
        tok = self.token()
        if not tok:
            return None
        s = None
        try:
            s = socket.create_connection(("127.0.0.1", 47821), timeout=timeout)
            s.settimeout(timeout)
            s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            if register:
                with self._cond:
                    self._poll_sock = s
            s.sendall((tok + " " + cmd + "\n").encode())
            data = b""
            while b"\n" not in data:
                chunk = s.recv(65536)
                if not chunk:
                    break
                data += chunk
            self._last_ok = time.time()
            return data.decode(errors="replace").splitlines()[0] if data else ""
        except Exception:
            return None
        finally:
            if register:
                with self._cond:
                    if self._poll_sock is s:
                        self._poll_sock = None
            try:
                if s: s.close()
            except Exception:
                pass

    def wake_poll(self):
        with self._cond:
            self._wake = True
            s = self._poll_sock
        if s is not None:
            try: s.shutdown(socket.SHUT_RDWR)
            except Exception: pass
            try: s.close()
            except Exception: pass

    def negotiate(self):
        r = self.send("shell hello 2", timeout=5)
        self.protocol = 2 if (r or "").startswith("HELLO 2") else 1
        return self.protocol

    def metrics_write(self, force=False):
        now = time.time()
        if not force and now - self._metrics_at < 2:
            return
        self._metrics_at = now
        jobs = max(1, self.m["jobs"])
        snap = dict(self.m)
        snap.update({"protocol": self.protocol, "lanes": self.LANES,
                     "state": self.state,
                     "active": self.active, "pid": os.getpid(),
                     "avg_job_ms": self.m["job_ms_total"] // jobs,
                     "uptime_s": int(now - self._started),
                     "last_ok_age_s": (int(now - self._last_ok)
                                       if self._last_ok else -1),
                     "updated": int(now)})
        try:
            tmp = self.metrics_path + ".tmp"
            with open(tmp, "w") as f:
                f.write(_json.dumps(snap))
            os.replace(tmp, self.metrics_path)
        except Exception:
            pass

    def report_done(self, jid, code, out_tail=b""):
        # v4.0.7/v1.4.7 done-report retries: a dropped socket at job
        # end must not strand the job RUNNING until timeout.
        for attempt in range(3):
            if self.protocol == 2:
                r = self.send(f"shell done2 {jid} {code}", timeout=5)
            else:
                try:
                    shared = self.shared_dir()
                    with open(os.path.join(shared, "out.txt"), "wb") as f:
                        f.write(bytes(out_tail[-self.OUT_CAP:]))
                except Exception:
                    pass
                r = self.send(f"shell done {jid} {code}", timeout=5)
            if r is not None:
                return True
            self.m["done_retries"] += 1
            time.sleep(0.5 * (attempt + 1))
        self.m["errors"] += 1
        return False

    def run_job_safe(self, job):
        # Lane release in finally: an exception anywhere in run_job
        # can never leak a lane and wedge the helper at lanes_full.
        try:
            self.run_job(job)
        except Exception as e:
            self.m["errors"] += 1
            self.log(f"job {job.get('id','?')} ERROR {type(e).__name__}: {e}")
            try: self.report_done(job.get("id", "?"), 1)
            except Exception: pass
        finally:
            if not job.get("_lane_released"):
                job["_lane_released"] = True
                with self._cond:
                    self.active = max(0, self.active - 1)
                    self._cond.notify_all()
                self.wake_poll()
            self.metrics_write(force=True)

    # -- job execution with streamed output --
    def run_job(self, job):
        jid, cmd = job["id"], job["cmd"]
        label = job.get("label") or "job"
        timeout = job.get("timeout") or 300
        started = time.time()
        self.log(f"[{time.strftime('%H:%M:%S')}] job {jid} RUNNING "
                 f"lane prio={job.get('prio', 2)} {label}")
        out_tail = bytearray(); code = 1; cancelled = False
        try:
            p = subprocess.Popen(["bash", "-lc", cmd], cwd=self.home,
                                 stdout=subprocess.PIPE,
                                 stderr=subprocess.STDOUT,
                                 start_new_session=True, bufsize=0)
        except Exception as e:
            p = None; out_tail += str(e).encode()
        if p is not None:
            q = _queue.Queue()
            def reader():
                try:
                    while True:
                        b = p.stdout.read(4096)
                        if not b: break
                        q.put(b)
                except Exception:
                    pass
                q.put(None)
            threading.Thread(target=reader, daemon=True).start()
            buf = bytearray(); last_flush = time.time()
            deadline = started + timeout + 5
            eof = False
            while not eof:
                try:
                    b = q.get(timeout=0.25)
                    if b is None:
                        eof = True
                    else:
                        buf += b; out_tail += b
                        if len(out_tail) > self.OUT_CAP:
                            del out_tail[:len(out_tail) - self.OUT_CAP]
                except _queue.Empty:
                    pass
                now = time.time()
                if self.protocol == 2 and (len(buf) >= self.CHUNK_BYTES
                        or (buf and now - last_flush >= 0.3)
                        or now - last_flush >= 2):
                    payload = _b64.b64encode(bytes(buf)).decode() if buf else "-"
                    r = self.send(f"shell chunk {jid} {payload}", timeout=5)
                    if buf:
                        self.m["chunks"] += 1; self.m["bytes"] += len(buf)
                    buf = bytearray(); last_flush = now
                    if r == "CANCELLED":
                        cancelled = True
                        self._kill(p); break
                if now > deadline and p.poll() is None:
                    self._kill(p); code = 124; break
                if eof and p.poll() is None:
                    try: p.wait(timeout=5)
                    except Exception: self._kill(p)
            # final partial chunk
            if self.protocol == 2 and buf:
                r = self.send("shell chunk %s %s" % (
                    jid, _b64.b64encode(bytes(buf)).decode()), timeout=5)
                self.m["chunks"] += 1; self.m["bytes"] += len(buf)
                if r == "CANCELLED":
                    cancelled = True
            try:
                code = p.wait(timeout=5)
            except Exception:
                self._kill(p); code = 124 if code != 124 else code
            if cancelled:
                code = 130
        ms = int((time.time() - started) * 1000)
        self.m["jobs"] += 1; self.m["job_ms_total"] += ms
        self.m["last_job_ms"] = ms
        self.m["done" if code == 0 else "failed"] += 1
        self.report_done(jid, code, bytes(out_tail))
        self.log(f"[{time.strftime('%H:%M:%S')}] job {jid} "
                 f"{'CANCELLED' if cancelled else 'DONE'} exit {code} {ms}ms")
        self.metrics_write(force=True)
        job["_lane_released"] = True
        with self._cond:
            self.active = max(0, self.active - 1)
            urgent_waiting = self.active < self.RESERVE_AT
            self._cond.notify_all()
        if urgent_waiting:
            self.wake_poll()  # general jobs may claim the freed lane now

    @staticmethod
    def _kill(p):
        try: os.killpg(p.pid, signal.SIGTERM)
        except Exception: pass
        try: p.wait(timeout=2)
        except Exception:
            try: os.killpg(p.pid, signal.SIGKILL)
            except Exception: pass

    # -- main loop: longpoll dispatch, lane-aware --
    def loop(self, max_jobs=None):
        lockf = open(self.lock_path, "w")
        try:
            fcntl.flock(lockf, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except Exception:
            self.log("helper already running — one owner, exiting")
            return 0
        lockf.write(str(os.getpid())); lockf.flush()
        self.import_pairing(force=True)
        self.negotiate()
        self.log(f"[{time.strftime('%H:%M:%S')}] CORE helper v2 "
                 f"protocol={self.protocol} lanes={self.LANES} "
                 f"longpoll={self.LONGPOLL_MS}ms queue={self.shared_dir()}")
        self.metrics_write(force=True)
        def _heartbeat():
            while True:
                time.sleep(10); self.metrics_write(force=True)
        threading.Thread(target=_heartbeat, daemon=True).start()
        pool = _Pool(max_workers=self.LANES)
        submitted = 0; backoff = 0.5
        try:
            while True:
                try:
                    with self._cond:
                        done_all = (max_jobs is not None
                                    and submitted >= max_jobs and self.active == 0)
                        lanes_full = self.active >= self.LANES
                        active = self.active
                    if done_all:
                        break
                    if lanes_full or (max_jobs is not None
                                      and submitted >= max_jobs):
                        with self._cond:
                            self._cond.wait(timeout=0.5)
                        continue
                    self.import_pairing()
                    if not self.token():
                        self.state = "no-token"
                        if self._state_logged != self.state:
                            self._state_logged = self.state
                            self.log("no token — tap Connect in CORE (pairing file)")
                        time.sleep(2); continue
                    if self.protocol == 0:
                        self.negotiate()
                    self.state = "polling" if self.protocol == 2 else "legacy-polling"
                    urgent = active >= self.RESERVE_AT
                    if self.protocol == 2:
                        self.m["longpolls"] += 1
                        reply = self.send(
                            f"shell pollwait {self.LONGPOLL_MS} "
                            f"{'urgent' if urgent else 'any'}",
                            timeout=self.LONGPOLL_MS / 1000 + 5, register=True)
                    else:
                        self.m["polls"] += 1
                        reply = self.send("shell poll", timeout=5)
                    with self._cond:
                        woke = self._wake; self._wake = False
                    if reply is None:
                        if woke:
                            continue  # lane freed; re-poll in any mode now
                        self.m["reconnects"] += 1; self.protocol = 0
                        self.state = "bridge-down"
                        self.log(f"[{time.strftime('%H:%M:%S')}] bridge "
                                 f"down/no token, retry {backoff:.1f}s")
                        time.sleep(backoff + _random.uniform(0, 0.25))
                        backoff = min(backoff * 2, 10); continue
                    backoff = 0.5
                    if reply.startswith("JOB2 "):
                        parts = reply.split(" ")
                        try:
                            job = {"id": parts[1], "prio": int(parts[2]),
                                   "timeout": int(parts[3]),
                                   "label": _b64.b64decode(parts[4]).decode(
                                       errors="replace"),
                                   "cmd": _b64.b64decode(parts[5]).decode()}
                        except Exception:
                            self.log("bad JOB2 line — skipped"); continue
                    elif reply.startswith("JOB "):
                        jid = reply.split()[1]
                        cmd = ""
                        for d in self.candidates:
                            cf = os.path.join(d, "cmd.txt")
                            if os.path.isfile(cf):
                                cmd = open(cf).read(); break
                        job = {"id": jid, "prio": 2, "timeout": 300,
                               "label": "legacy", "cmd": cmd}
                    elif reply == "NONE":
                        if self.protocol == 1:
                            time.sleep(0.3)  # fast-poll fallback, no 2s lag
                        continue
                    elif reply.startswith("DENIED"):
                        self.state = "denied-token-mismatch"
                        if self._state_logged != self.state:
                            self._state_logged = self.state
                            self.log("DENIED token mismatch — tap Connect in CORE")
                        self.import_pairing(force=True); time.sleep(5); continue
                    else:
                        # UNKNOWN on hello-era server: drop to legacy once
                        if self.protocol == 2:
                            self.protocol = 1; continue
                        time.sleep(0.5); continue
                    with self._cond:
                        self.active += 1
                    submitted += 1
                    pool.submit(self.run_job_safe, job)
                    self.metrics_write()
                except Exception as e:
                    self.m["errors"] += 1
                    self.log(f"helper loop ERROR {type(e).__name__}: {e} — continuing")
                    time.sleep(1)
        finally:
            pool.shutdown(wait=True)
            self.metrics_write(force=True)
        return 0

_home = sys.argv[1]
try: subprocess.run(["termux-wake-lock"], timeout=5, capture_output=True)
except Exception: pass
_eng = HelperEngine(_home, os.path.join(_home, ".secmon_token"),
    [os.path.join(_home, "storage/downloads/secmon-bridge"),
     os.path.join(_home, "downloads/secmon-bridge")],
    os.path.join(_home, ".core-helper.lock"),
    os.path.join(_home, ".core-helper-metrics.json"))
while True:
    try:
        sys.exit(_eng.loop())  # 0 = already-running one owner, exit clean
    except Exception as e:
        print(f"helper supervisor restart: {type(e).__name__}: {e}", flush=True)
        time.sleep(2)
        _eng = HelperEngine(_home, os.path.join(_home, ".secmon_token"),
            [os.path.join(_home, "storage/downloads/secmon-bridge"),
             os.path.join(_home, "downloads/secmon-bridge")],
            os.path.join(_home, ".core-helper.lock"),
            os.path.join(_home, ".core-helper-metrics.json"))
PYEOF
