#!/usr/bin/env python3
"""
CleanTV AI — pendamping ADB untuk Android TV / Google TV.

Perintah:
  scan      Deteksi kandidat bloat/iklan dari nama paket.
  backup    Simpan daftar paket, status disabled, DNS, dan launcher.
  apply     Nonaktifkan kandidat (backup otomatis dulu).
  restore   Aktifkan kembali paket yang dinonaktifkan oleh apply.
  dns       Aktifkan/matikan Private DNS (AdGuard).
  grant     Beri izin WRITE_SECURE_SETTINGS ke CleanTV AI.
  launcher  Jadikan CleanTV AI sebagai home (API 26+).
  doctor    Cek koneksi, model, DNS, akses, dan home.
  install   Pasang APK.

Contoh:
  python3 tools/cleantv.py doctor --host 192.168.1.50
  python3 tools/cleantv.py scan --host 192.168.1.50
  python3 tools/cleantv.py apply --host 192.168.1.50 --yes
  python3 tools/cleantv.py restore --host 192.168.1.50

Tidak ada yang di-uninstall. Semua perubahan bersifat reversibel.
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
from dataclasses import asdict, dataclass
from datetime import datetime
from pathlib import Path

APP_ID = "com.cleantv.ai"
STATE_DIR = Path.home() / ".cleantv"
DNS_HOST_DEFAULT = "dns.adguard-dns.com"

PROTECTED_EXACT = {
    "android",
    "com.android.systemui",
    "com.android.settings",
    "com.android.tv.settings",
    "com.google.android.tv.settings",
    "com.android.packageinstaller",
    "com.google.android.packageinstaller",
    "com.android.permissioncontroller",
    "com.google.android.permissioncontroller",
    "com.android.shell",
    "com.android.bluetooth",
    "com.android.inputmethod.latin",
    "com.google.android.inputmethod.latin",
    "com.android.providers.tv",
    "com.android.tv",
    "com.google.android.tv",
    "com.android.vending",
    "com.google.android.gms",
    "com.google.android.gsf",
    "com.google.android.apps.tv.launcherx",
    "com.google.android.tvlauncher",
    "com.android.tv.launcher",
    "com.amazon.tv.launcher",
    "com.amazon.device.controllermanager",
    APP_ID,
}

PROTECTED_PREFIXES = (
    "com.android.",
    "com.google.android.gms",
    "com.google.android.gsf",
    "com.google.android.ext.",
    "android.ext.",
)

RULES = [
    (("patchwall",), "IKLAN", "PatchWall: baris iklan & rekomendasi", 3),
    (("adservice", "advert", "adtech", "adsdk", "ads"), "IKLAN", "Layanan iklan", 3),
    (("promo", "promotion", "sponsor"), "IKLAN", "Konten promosi", 3),
    (("recommend", "discover", "suggest"), "REKOMENDASI", "Baris rekomendasi/discover", 2),
    (("telemetry", "analytics", "tracking", "metrics", "statistic"), "PELACAK", "Telemetri/analitik", 2),
    (("shop", "store", "mall", "commerce"), "TOKO", "Toko/belanja bawaan", 2),
    (("gamecenter", "gamehub"), "PRELOAD", "Game bawaan", 1),
    (("news", "magazine"), "PRELOAD", "Konten berita bawaan", 1),
    (("upgrade", "ota"), "SISTEM", "Pembaru sistem — hati-hati", 1),
]


@dataclass
class Candidate:
    package: str
    category: str
    reason: str
    confidence: int


def find_adb() -> str:
    found = shutil.which("adb")
    if found:
        return found
    for env in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        base = os.environ.get(env)
        if base:
            candidate = Path(base) / "platform-tools" / "adb"
            if candidate.exists():
                return str(candidate)
    sys.exit("adb tidak ditemukan. Pasang Android platform-tools atau set ANDROID_HOME.")


class Adb:
    def __init__(self, host: str | None):
        self.adb = find_adb()
        self.host = host
        self.serial: str | None = None
        if host:
            target = host if ":" in host else f"{host}:5555"
            result = self.run("connect", target)
            if "connected" not in (result.stdout + result.stderr).lower():
                print(f"Peringatan: gagal connect ke {target}. Cek IP dan Network debugging.")
            self.serial = target

    def run(self, *args: str, timeout: int = 60) -> subprocess.CompletedProcess:
        cmd = [self.adb]
        if self.serial:
            cmd += ["-s", self.serial]
        cmd += list(args)
        return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)

    def shell(self, command: str, timeout: int = 60) -> str:
        result = self.run("shell", command, timeout=timeout)
        return (result.stdout or "").strip()

    def packages(self) -> list[str]:
        out = self.shell("pm list packages")
        pkgs = []
        for line in out.splitlines():
            line = line.strip()
            if line.startswith("package:"):
                pkgs.append(line.split(":", 1)[1].strip())
        return sorted(set(pkgs))

    def disabled_packages(self) -> list[str]:
        out = self.shell("pm list packages -d")
        return sorted(
            line.split(":", 1)[1].strip()
            for line in out.splitlines()
            if line.startswith("package:")
        )


def is_protected(pkg: str) -> bool:
    return pkg in PROTECTED_EXACT or any(pkg.startswith(p) for p in PROTECTED_PREFIXES)


def classify(pkg: str) -> Candidate | None:
    if is_protected(pkg):
        return None
    low = pkg.lower()
    for words, category, reason, confidence in RULES:
        if any(word in low for word in words):
            return Candidate(pkg, category, reason, confidence)
    return None


def candidates(pkgs: list[str]) -> list[Candidate]:
    found = [c for c in (classify(p) for p in pkgs) if c is not None]
    found.sort(key=lambda c: (-c.confidence, c.category, c.package))
    return found


def print_candidates(items: list[Candidate]) -> None:
    if not items:
        print("Tidak ada kandidat bloat yang terdeteksi.")
        return
    print(f"{'KEYAKINAN':<10} {'KATEGORI':<13} PAKET")
    print("-" * 78)
    for c in items:
        mark = {3: "tinggi", 2: "sedang", 1: "rendah"}[c.confidence]
        print(f"{mark:<10} {c.category:<13} {c.package}")
        print(f"{'':<24}{c.reason}")
    print("-" * 78)
    print(f"Total: {len(items)} kandidat. Paket sistem inti tidak pernah disarankan.")


def backup(adb: Adb, label: str = "manual") -> Path:
    STATE_DIR.mkdir(parents=True, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    data = {
        "created": datetime.now().isoformat(timespec="seconds"),
        "label": label,
        "host": adb.host,
        "model": adb.shell("getprop ro.product.model"),
        "android": adb.shell("getprop ro.build.version.release"),
        "packages": adb.packages(),
        "disabled": adb.disabled_packages(),
        "private_dns_mode": adb.shell("settings get global private_dns_mode"),
        "private_dns_host": adb.shell("settings get global private_dns_specifier"),
        "home": adb.shell(
            "cmd package resolve-activity --brief -c android.intent.category.HOME "
            "android.intent.action.MAIN"
        ),
    }
    path = STATE_DIR / f"backup-{stamp}-{label}.json"
    path.write_text(json.dumps(data, indent=2), encoding="utf-8")
    print(f"Backup disimpan: {path}")
    return path


def applied_path(adb: Adb) -> Path:
    safe = (adb.host or "usb").replace(":", "-").replace(".", "_")
    return STATE_DIR / f"applied-{safe}.json"


def load_applied(adb: Adb) -> list[str]:
    path = applied_path(adb)
    if not path.exists():
        return []
    try:
        return json.loads(path.read_text(encoding="utf-8")).get("packages", [])
    except Exception:
        return []


def save_applied(adb: Adb, packages: list[str]) -> None:
    STATE_DIR.mkdir(parents=True, exist_ok=True)
    path = applied_path(adb)
    merged = sorted(set(load_applied(adb)) | set(packages))
    path.write_text(
        json.dumps(
            {
                "updated": datetime.now().isoformat(timespec="seconds"),
                "host": adb.host,
                "packages": merged,
            },
            indent=2,
        ),
        encoding="utf-8",
    )


def cmd_scan(adb: Adb, args: argparse.Namespace) -> None:
    items = candidates(adb.packages())
    if args.min_confidence > 1:
        items = [c for c in items if c.confidence >= args.min_confidence]
    print_candidates(items)
    if args.json:
        print(json.dumps([asdict(c) for c in items], indent=2))


def cmd_backup(adb: Adb, args: argparse.Namespace) -> None:
    backup(adb, "manual")


def cmd_apply(adb: Adb, args: argparse.Namespace) -> None:
    all_pkgs = adb.packages()
    items = candidates(all_pkgs)
    if args.only:
        wanted = set(args.only)
        items = [c for c in items if c.package in wanted]
        missing = wanted - {c.package for c in items}
        for pkg in sorted(missing):
            print(f"Dilewati (tidak terdeteksi/protected): {pkg}")
    else:
        items = [c for c in items if c.confidence >= args.min_confidence]

    if args.exclude:
        excluded = set(args.exclude)
        items = [c for c in items if c.package not in excluded]

    if not items:
        print("Tidak ada paket yang akan dinonaktifkan.")
        return

    print_candidates(items)
    if args.dry_run:
        print("Dry-run: tidak ada perubahan.")
        return
    if not args.yes:
        answer = input(f"Nonaktifkan {len(items)} paket? Ketik 'ya' untuk lanjut: ").strip().lower()
        if answer not in ("ya", "y", "yes"):
            print("Dibatalkan.")
            return

    backup(adb, "sebelum-apply")

    ok: list[str] = []
    failed: list[str] = []
    for c in items:
        out = adb.shell(f"pm disable-user --user 0 {c.package}")
        if "disabled" in out.lower():
            ok.append(c.package)
            print(f"  nonaktif  {c.package}")
        else:
            failed.append(c.package)
            print(f"  GAGAL     {c.package}  ({out[:80]})")

    if ok:
        save_applied(adb, ok)
    print(f"\nSelesai: {len(ok)} nonaktif, {len(failed)} gagal.")
    print("Pulihkan dengan: python3 tools/cleantv.py restore" + (f" --host {adb.host}" if adb.host else ""))
    if failed:
        print("Paket gagal biasanya butuh root atau device owner.")


def cmd_restore(adb: Adb, args: argparse.Namespace) -> None:
    if args.file:
        packages = json.loads(Path(args.file).read_text(encoding="utf-8")).get("packages", [])
    else:
        packages = load_applied(adb)
    if not packages:
        print("Tidak ada catatan paket yang dinonaktifkan oleh script ini.")
        return

    print(f"Akan mengaktifkan kembali {len(packages)} paket:")
    for pkg in packages:
        print(f"  {pkg}")
    if not args.yes:
        answer = input("Lanjut? Ketik 'ya': ").strip().lower()
        if answer not in ("ya", "y", "yes"):
            print("Dibatalkan.")
            return

    for pkg in packages:
        out = adb.shell(f"pm enable {pkg}")
        status = "aktif" if "enabled" in out.lower() else "GAGAL"
        print(f"  {status:<6} {pkg}")

    if not args.file:
        applied_path(adb).unlink(missing_ok=True)
    print("Selesai. Reboot TV kalau ada app yang belum muncul.")


def cmd_dns(adb: Adb, args: argparse.Namespace) -> None:
    if args.action == "on":
        host = args.host_name or DNS_HOST_DEFAULT
        adb.shell(f"settings put global private_dns_specifier {host}")
        adb.shell("settings put global private_dns_mode hostname")
        print(f"Private DNS aktif: {host}")
    else:
        adb.shell("settings put global private_dns_mode opportunistic")
        print("Private DNS dimatikan (mode opportunistic).")
    mode = adb.shell("settings get global private_dns_mode")
    spec = adb.shell("settings get global private_dns_specifier")
    print(f"Status: mode={mode} host={spec or '-'}")


def cmd_grant(adb: Adb, args: argparse.Namespace) -> None:
    out = adb.shell(
        f"pm grant {APP_ID} android.permission.WRITE_SECURE_SETTINGS"
    )
    print(out or "Izin diberikan (tidak ada output = sukses).")
    check = adb.shell(f"dumpsys package {APP_ID} | grep WRITE_SECURE_SETTINGS")
    print(check or "App belum terpasang? Pasang APK dulu.")


def cmd_launcher(adb: Adb, args: argparse.Namespace) -> None:
    out = adb.shell(f"cmd package set-home-activity {APP_ID}/.MainActivity")
    if out:
        print(out)
    else:
        print("CleanTV AI dijadikan home. Tekan Home untuk melihat.")
    print("Kalau gagal, pilih manual: Settings → Apps → Default apps → Home.")


def cmd_doctor(adb: Adb, args: argparse.Namespace) -> None:
    print("== Perangkat ==")
    print("model   :", adb.shell("getprop ro.product.model"))
    print("android :", adb.shell("getprop ro.build.version.release"), f"(SDK {adb.shell('getprop ro.build.version.sdk')})")
    print("root    :", "ya" if adb.shell("su -c id 2>/dev/null").find("uid=0") >= 0 else "tidak")
    print("\n== CleanTV AI ==")
    installed = APP_ID in adb.packages()
    print("terpasang:", "ya" if installed else "tidak")
    if installed:
        perm = adb.shell(f"dumpsys package {APP_ID} | grep WRITE_SECURE_SETTINGS")
        print("izin DNS :", "ada" if "granted=true" in perm else "belum (jalankan: grant)")
    print("\n== Private DNS ==")
    print("mode:", adb.shell("settings get global private_dns_mode"))
    print("host:", adb.shell("settings get global private_dns_specifier") or "-")
    print("\n== Home ==")
    print(adb.shell(
        "cmd package resolve-activity --brief -c android.intent.category.HOME android.intent.action.MAIN"
    ) or "-")
    print("\n== Kandidat ==")
    items = candidates(adb.packages())
    print(f"{len(items)} kandidat (jalankan: scan untuk detail)")


def cmd_install(adb: Adb, args: argparse.Namespace) -> None:
    result = adb.run("install", "-r", args.apk, timeout=180)
    print(result.stdout.strip() or result.stderr.strip())


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="CleanTV AI — debloat Android TV yang aman dan reversibel.",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=__doc__,
    )
    parser.add_argument("--host", help="IP TV (opsional; tanpa ini memakai koneksi USB)")
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("scan", help="deteksi kandidat bloat")
    p.add_argument("--min-confidence", type=int, default=1, choices=[1, 2, 3])
    p.add_argument("--json", action="store_true")
    p.set_defaults(func=cmd_scan)

    p = sub.add_parser("backup", help="simpan cadangan")
    p.set_defaults(func=cmd_backup)

    p = sub.add_parser("apply", help="nonaktifkan kandidat")
    p.add_argument("--min-confidence", type=int, default=2, choices=[1, 2, 3])
    p.add_argument("--only", nargs="*", help="hanya paket tertentu")
    p.add_argument("--exclude", nargs="*", help="paket yang dilewati")
    p.add_argument("--dry-run", action="store_true")
    p.add_argument("--yes", action="store_true")
    p.set_defaults(func=cmd_apply)

    p = sub.add_parser("restore", help="aktifkan kembali")
    p.add_argument("--file", help="file backup JSON")
    p.add_argument("--yes", action="store_true")
    p.set_defaults(func=cmd_restore)

    p = sub.add_parser("dns", help="atur Private DNS")
    p.add_argument("action", choices=["on", "off"])
    p.add_argument("--host-name", default=DNS_HOST_DEFAULT)
    p.set_defaults(func=cmd_dns)

    p = sub.add_parser("grant", help="beri izin WRITE_SECURE_SETTINGS")
    p.set_defaults(func=cmd_grant)

    p = sub.add_parser("launcher", help="jadikan CleanTV AI home")
    p.set_defaults(func=cmd_launcher)

    p = sub.add_parser("doctor", help="diagnosa koneksi & status")
    p.set_defaults(func=cmd_doctor)

    p = sub.add_parser("install", help="pasang APK")
    p.add_argument("apk")
    p.set_defaults(func=cmd_install)

    return parser


def main() -> None:
    args = build_parser().parse_args()
    adb = Adb(args.host)
    args.func(adb, args)


if __name__ == "__main__":
    main()
