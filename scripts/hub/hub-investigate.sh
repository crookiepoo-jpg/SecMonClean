#!/data/data/com.termux/files/usr/bin/bash
# hub-investigate.sh v1.0.0 - reusable target investigation query system for HUB.
# Pattern: START target -> case stays OPEN across sessions -> pentest checklist
# worked until EXHAUSTED (done/na/failed+reason) -> evidence/notes -> verdict -> CLOSE.
# Flagship Query Standard v1 (versioned template, see `template` command).
# State: ~/.hub-investigations/<case-id>/{case.json,evidence.log,notes.md}
# Own-network / authorized targets only. Read-only probing. No secrets stored.
# Install: bash ~/downloads/hub-investigate.sh --install   then: hub investigate ...
set -u
if [ "${1:-}" = "--install" ]; then
  mkdir -p ~/bin ~/.shortcuts
  cp "$0" ~/bin/hub-investigate && chmod +x ~/bin/hub-investigate || { echo "FAIL copy - run from ~/downloads/hub-investigate.sh"; exit 1; }
  printf '#!/data/data/com.termux/files/usr/bin/bash\nhub investigate status\n' > ~/.shortcuts/hub-investigate
  chmod +x ~/.shortcuts/hub-investigate
  echo "OK installed ~/bin/hub-investigate (widget: hub-investigate)"
  # Seed first case: eero .159/.161 (only if no case exists yet)
  if [ ! -f ~/.hub-investigations/CURRENT ]; then
    bash ~/bin/hub-investigate start 192.168.4.159 192.168.4.161 --title eero-159-161 \
      --question "Are 192.168.4.159 and 192.168.4.161 eero extenders?" \
      --known ".161 SSDP Roku/16.0.4 earlier; gateway .1 SSDP eeroOS; .159 DNS seen"
  else
    echo "Existing investigation kept open:"; bash ~/bin/hub-investigate list
  fi
  exit 0
fi
exec python3 - "$@" <<'PYEOF'
import json, os, re, shutil, subprocess, sys
from datetime import datetime

VERSION = "1.0.0"
TEMPLATE_VERSION = "flagship-query-v1"
BASE = os.path.expanduser(os.environ.get("HUB_INV_DIR", "~/.hub-investigations"))
CURRENT = os.path.join(BASE, "CURRENT")

# Flagship Query Standard v1: every search/target query fills this template.
TEMPLATE = {
  "template": TEMPLATE_VERSION,
  "fields": ["target(s)", "question", "scope (own LAN/tailnet, read-only)",
             "known facts", "sensors to use", "checklist (exhaust all)",
             "evidence (timestamped, source-tagged)", "notes",
             "verdict + confidence %", "way-in risks + fixes",
             "approve/unknown decision", "next query if unresolved"],
  "rules": ["One target/question per case; keep case OPEN until checklist exhausted.",
            "Every claim needs evidence; banner/OUI/hostname = strong, ports/DNS = supporting.",
            "Mark steps done/na/failed with reason - never silently skip.",
            "Close only with verdict+confidence, or force-close with reason.",
            "Reuse: new target = new case from same template version."],
}

# Pentest/identification checklist: (id, label, auto-command or None=manual)
CHECKLIST = [
  ("resolve",   "Resolve target form (IP/host/MAC/BLE/alias) + scope check", None),
  ("ping",      "Ping + TTL + latency", None),
  ("mac-oui",   "ARP/neighbour MAC + OUI vendor", None),
  ("hostname",  "DHCP/reverse hostname via gateway DNS", None),
  ("ssdp",      "SSDP/UPnP M-SEARCH banner + LOCATION + ST", None),
  ("mdns",      "mDNS services (avahi / SecMon)", None),
  ("ports",     "Open ports + services (deep probe own LAN)", None),
  ("http",      "HTTP banner/title + device APIs (e.g. Roku ECP :8060)", None),
  ("tls",       "TLS cert subject/issuer/SAN", None),
  ("dns",       "DNS-responder test UDP 53 (router/extender trait)", None),
  ("ble",       "BLE correlation (SecMon scan import)", "hub ble 8"),
  ("wifi",      "Wi-Fi/BSSID correlation (SecMon/hardcore)", "hub hardcore"),
  ("vantage",   "Cross-check vantage: verde node + TV listed ports", "hub sources"),
  ("fusion",    "Fusion: dashboard cards + confidence + auto-sort", "hub dashboard"),
  ("wayin",     "Way-in risks per open service + defensive fixes", None),
  ("decision",  "Decision: approve/mine vs unknown vs remove", None),
  ("rescan",    "Re-scan verify (evidence stable / changed)", None),
  ("verdict",   "Verdict + confidence % + report export", "hub report"),
]

def now(): return datetime.now().isoformat(timespec="seconds")
def slug(s): return re.sub(r"[^a-z0-9]+", "-", s.lower()).strip("-")[:40] or "case"
def case_dir(cid): return os.path.join(BASE, cid)
def load(cid):
    with open(os.path.join(case_dir(cid), "case.json")) as f: return json.load(f)
def save(case):
    d = case_dir(case["id"]); os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, "case.json"), "w") as f: json.dump(case, f, indent=2)
def append(cid, fname, text):
    d = case_dir(cid); os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, fname), "a") as f: f.write(text.rstrip() + "\n")
def current_id():
    try: return open(CURRENT).read().strip()
    except Exception: return None
def resolve_case(arg=None):
    cid = arg or current_id()
    if not cid or not os.path.isfile(os.path.join(case_dir(cid), "case.json")):
        print("FAIL no open case. Start: hub investigate start <target> --question \"...\"")
        print("     or list: hub investigate list"); sys.exit(1)
    return load(cid)
def progress(case):
    steps = case["checklist"]
    done = sum(1 for s in steps if s["status"] in ("done","na","failed"))
    return done, len(steps)
def exhausted(case):
    d, t = progress(case); return d == t

def show(case, full=False):
    d, t = progress(case)
    print("=" * 72)
    print("CASE %s  [%s]  template=%s" % (case["id"], case["status"].upper(), case["template"]))
    print("Target(s): %s" % ", ".join(case["targets"]))
    print("Question : %s" % case["question"])
    print("Scope    : %s" % case["scope"])
    print("Known    : %s" % (case.get("known") or "-"))
    print("Checklist: %d/%d exhausted%s" % (d, t, "  *** EXHAUSTED ***" if d == t else ""))
    for i, s in enumerate(case["checklist"], 1):
        mark = {"pending":"[ ]","done":"[x]","na":"[-]","failed":"[!]"}[s["status"]]
        print("  %2d %s %-10s %s%s" % (i, mark, s["id"], s["label"],
              ("  <- " + s["note"]) if s.get("note") else ""))
    if case.get("verdict"):
        print("Verdict  : %s (confidence %s%%)" % (case["verdict"], case.get("confidence","?")))
    if full:
        for fname in ("evidence.log", "notes.md"):
            p = os.path.join(case_dir(case["id"]), fname)
            if os.path.isfile(p):
                print("-" * 72); print(fname + ":"); print(open(p).read().rstrip())
    nxt = next((s for s in case["checklist"] if s["status"] == "pending"), None)
    if case["status"] == "open" and nxt:
        print("NEXT: step %s - %s" % (nxt["id"], nxt["label"]))
        if nxt.get("auto"): print("      auto: %s   (or: hub investigate run)" % nxt["auto"])
    elif case["status"] == "open":
        print("NEXT: checklist exhausted - close with verdict:")
        print("      hub investigate close --verdict \"...\" --confidence 90")

def cmd_start(argv):
    targets, question, known, title = [], "", "", ""
    i = 0
    while i < len(argv):
        a = argv[i]
        if a == "--question" and i+1 < len(argv): question = argv[i+1]; i += 2
        elif a == "--known" and i+1 < len(argv): known = argv[i+1]; i += 2
        elif a == "--title" and i+1 < len(argv): title = argv[i+1]; i += 2
        else: targets.append(a); i += 1
    if not targets:
        print("usage: hub investigate start <target...> --question \"...\" [--known \"...\"]"); return 2
    cid = datetime.now().strftime("%Y%m%d-%H%M") + "-" + slug(title or "-".join(targets))
    case = {"id": cid, "template": TEMPLATE_VERSION, "status": "open",
            "targets": targets, "question": question or "Identify target(s): what is it, way-in risks?",
            "scope": "own LAN/tailnet only, read-only probing, no credentials",
            "known": known, "created": now(), "closed": None,
            "verdict": None, "confidence": None,
            "checklist": [{"id": s, "label": l, "auto": a, "status": "pending",
                           "note": "", "ts": None} for s, l, a in CHECKLIST]}
    save(case)
    os.makedirs(BASE, exist_ok=True)
    open(CURRENT, "w").write(cid)
    append(cid, "evidence.log", "[%s] CASE OPEN targets=%s question=%s known=%s"
           % (now(), ",".join(targets), case["question"], known or "-"))
    append(cid, "notes.md", "# %s\nQuestion: %s\nKnown: %s\n" % (cid, case["question"], known or "-"))
    print("OPEN case %s (stays open across sessions until closed)" % cid)
    show(case)
    print("Run automated evidence: hub investigate run")
    return 0

def run_capture(cmd, timeout=180):
    print("$ " + cmd)
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        out = (p.stdout or "") + (p.stderr or "")
        print(out.rstrip()[-4000:])
        return out, p.returncode
    except Exception as e:
        return "ERROR %s" % e, 1

def cmd_run(argv):
    case = resolve_case(argv[0] if argv and not argv[0].startswith("-") else None)
    if case["status"] != "open":
        print("Case closed. Reopen: hub investigate reopen"); return 1
    # 1) dedicated investigator if present (eero case / any IP targets)
    inv = next((p for p in [os.path.expanduser("~/downloads/eero-investigator.sh"),
                            os.path.expanduser("~/bin/eero-investigator")]
                if os.path.isfile(p)), None)
    ips = [t for t in case["targets"] if re.fullmatch(r"(?:\d{1,3}\.){3}\d{1,3}", t)]
    if inv and ips:
        out, rc = run_capture("bash %s %s" % (inv, " ".join(ips)))
        append(case["id"], "evidence.log", "[%s] eero-investigator rc=%d\n%s" % (now(), rc, out))
        auto_done = {"resolve","ping","mac-oui","hostname","ssdp","mdns","ports",
                     "http","tls","dns","wayin","fusion"}
        for s in case["checklist"]:
            if s["id"] in auto_done and s["status"] == "pending":
                s["status"] = "done" if rc == 0 else "failed"
                s["note"] = "eero-investigator evidence logged"; s["ts"] = now()
    # 2) remaining auto steps via hub (ble/wifi/vantage/verdict-report)
    for s in case["checklist"]:
        if s["status"] == "pending" and s.get("auto"):
            if not shutil.which("hub") and not os.path.isfile(os.path.expanduser("~/bin/hub")):
                s["note"] = "hub not installed yet: bash ~/downloads/xpipe-hub.sh --install"
                continue
            out, rc = run_capture(s["auto"])
            append(case["id"], "evidence.log", "[%s] step=%s cmd=%s rc=%d\n%s"
                   % (now(), s["id"], s["auto"], rc, out))
            s["status"] = "done" if rc == 0 else "failed"
            s["note"] = s["auto"]; s["ts"] = now()
    save(case); show(case)
    return 0

def cmd_step(argv):
    # step <id|n> done|na|fail [note...]
    if len(argv) < 2:
        print("usage: hub investigate step <id|n> done|na|fail [note]"); return 2
    case = resolve_case()
    key, status = argv[0], argv[1].lower()
    status = {"done":"done","na":"na","n/a":"na","fail":"failed","failed":"failed"}.get(status)
    if not status: print("status must be done|na|fail"); return 2
    for i, s in enumerate(case["checklist"], 1):
        if key == s["id"] or key == str(i):
            s["status"] = status; s["note"] = " ".join(argv[2:]); s["ts"] = now()
            append(case["id"], "evidence.log", "[%s] step %s -> %s %s" % (now(), s["id"], status, s["note"]))
            save(case); show(case); return 0
    print("FAIL no step '%s'. IDs: %s" % (key, ",".join(s["id"] for s in case["checklist"]))); return 1

def cmd_close(argv):
    verdict, conf, force = "", None, "--force" in argv
    i = 0
    while i < len(argv):
        if argv[i] == "--verdict" and i+1 < len(argv): verdict = argv[i+1]; i += 2
        elif argv[i] == "--confidence" and i+1 < len(argv): conf = argv[i+1]; i += 2
        else: i += 1
    case = resolve_case()
    if not exhausted(case) and not force:
        d, t = progress(case)
        print("REFUSED close: checklist %d/%d, not exhausted. Finish steps or --force --verdict \"reason\"" % (d, t))
        show(case); return 1
    if not verdict:
        print("REFUSED close: --verdict \"...\" required"); return 1
    case["status"] = "closed"; case["verdict"] = verdict
    case["confidence"] = conf; case["closed"] = now()
    save(case)
    append(case["id"], "evidence.log", "[%s] CASE CLOSED verdict=%s confidence=%s force=%s"
           % (now(), verdict, conf, force))
    show(case, full=True)
    return 0

def cmd_list():
    if not os.path.isdir(BASE): print("No investigations yet."); return 0
    cur = current_id()
    for cid in sorted(os.listdir(BASE)):
        p = os.path.join(BASE, cid, "case.json")
        if not os.path.isfile(p): continue
        c = load(cid); d, t = progress(c)
        print("%s %-28s [%s] %d/%d  %s  %s" % ("*" if cid == cur else " ", cid,
              c["status"].upper(), d, t, ",".join(c["targets"]), c.get("verdict") or c["question"][:60]))
    return 0

def cmd_report(argv):
    case = resolve_case(argv[0] if argv else None)
    outdir = os.path.expanduser("~/downloads")
    if not os.path.isdir(outdir): outdir = os.getcwd()
    path = os.path.join(outdir, "investigation-%s.txt" % case["id"])
    import io, contextlib
    buf = io.StringIO()
    with contextlib.redirect_stdout(buf): show(case, full=True)
    open(path, "w").write(buf.getvalue())
    print("REPORT SAVED: " + path); print(buf.getvalue())
    return 0

def selftest():
    import tempfile
    global BASE, CURRENT
    BASE = tempfile.mkdtemp(prefix="hub-inv-test-"); CURRENT = os.path.join(BASE, "CURRENT")
    assert cmd_start(["192.168.4.159","192.168.4.161","--title","eero-159-161",
                      "--question","Are .159/.161 eero extenders?",
                      "--known",".161 SSDP Roku/16.0.4 earlier"]) == 0
    case = resolve_case(); assert case["status"] == "open" and len(case["checklist"]) == 18
    assert cmd_close(["--verdict","x"]) == 1, "close must refuse before exhausted"
    for s in list(case["checklist"]):
        assert cmd_step([s["id"], "done", "mock evidence"]) == 0
    case = resolve_case(); assert exhausted(case)
    assert cmd_close(["--verdict",".159 eero, .161 Roku","--confidence","90"]) == 0
    case = resolve_case(); assert case["status"] == "closed" and case["confidence"] == "90"
    assert cmd_list() == 0
    print("SELFTEST PASS start/open/checklist-exhaust/close-refusal/close/list")
    return 0

def main(argv):
    if not argv or argv[0] in ("status","show"):
        show(resolve_case(argv[1] if len(argv) > 1 else None), full="--full" in argv); return 0
    cmd, rest = argv[0], argv[1:]
    if cmd == "start": return cmd_start(rest)
    if cmd == "run": return cmd_run(rest)
    if cmd == "step": return cmd_step(rest)
    if cmd == "next":
        case = resolve_case(); show(case); return 0
    if cmd == "note":
        case = resolve_case(); append(case["id"], "notes.md", "[%s] %s" % (now(), " ".join(rest)))
        print("Note added to %s" % case["id"]); return 0
    if cmd == "evidence":
        case = resolve_case(); append(case["id"], "evidence.log", "[%s] %s" % (now(), " ".join(rest)))
        print("Evidence added to %s" % case["id"]); return 0
    if cmd == "close": return cmd_close(rest)
    if cmd == "reopen":
        case = resolve_case(); case["status"] = "open"; case["closed"] = None; save(case)
        open(CURRENT, "w").write(case["id"]); show(case); return 0
    if cmd == "list": return cmd_list()
    if cmd == "report": return cmd_report(rest)
    if cmd == "template":
        print(json.dumps(TEMPLATE, indent=2)); return 0
    if cmd == "--selftest": return selftest()
    if cmd == "--install":
        src = os.environ.get("HUB_INV_SRC", "")
        print("Install via shell wrapper (see --install handling)."); return 0
    print("hub investigate [start <target...> --question ..|run|status [--full]|next|"
          "step <id> done|na|fail [note]|note ..|evidence ..|close --verdict .. "
          "--confidence N|reopen|list|report|template]")
    return 2

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
PYEOF
