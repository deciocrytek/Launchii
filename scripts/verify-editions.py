#!/usr/bin/env python3
"""Check both packaged release APKs and the Play bundle for distribution leaks."""
from pathlib import Path
from zipfile import ZipFile
import re

root = Path(__file__).resolve().parents[1]
outputs = root / "app/build/outputs"
github_code = (
    "com/oneuiclone/home/leftpage/", "com.skipii.homefeed",
    "com.android.launcher3.WINDOW_OVERLAY", "LaunchiiDiscover.apk", "Skipii.apk",
    "Google Discover", "Left page", "api.github.com/repos/", "android.settings.MANAGE_UNKNOWN_APP_SOURCES",
    "Launchii-widget-", "suggestqueries.google.com", "play.google.com/store/apps/details?id=",
    "play.google.com/store/search?c=apps&hl=", "Web suggestions",
    "android/content/pm/PackageInstaller", "androidx/swiperefreshlayout/",
)
github_manifest = (
    "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
    "app.launchii.discover", "app.lawnchair.lawnfeed", "amirz.aidlbridge", "com.skipii",
    "com.android.launcher3.WINDOW_OVERLAY", "com.oneuiclone.home.UpdateReceiver",
)

play_code = (
    "Search Google", "Search Play Store", "Allow notification access?", "Allow usage access?",
    "Continue to Settings", "Turn on app bubbles?", "Search your contacts?",
    "Launchii uses the list of installed apps",
)

def check(path, flavor):
    prefix = "base/" if path.suffix == ".aab" else ""
    with ZipFile(path) as archive:
        dex = b"".join(archive.read(n) for n in archive.namelist() if re.search(r"(^|/)classes\d*\.dex$", n))
        manifest = archive.read(prefix + ("manifest/" if prefix else "") + "AndroidManifest.xml")
        policy = archive.read(prefix + "assets/privacy-policy.html")
    if not dex or policy != (root / f"app/src/{flavor}/assets/privacy-policy.html").read_bytes():
        raise SystemExit(f"{path.name}: missing code or mismatched privacy policy")
    for marker in ("android.permission.QUERY_ALL_PACKAGES", "android.permission.READ_CONTACTS", "android.permission.POST_NOTIFICATIONS"):
        if marker.encode() not in manifest and marker.encode("utf-16le") not in manifest:
            raise SystemExit(f"{path.name}: missing declared feature permission {marker}")
    for marker in (b"One UI", b"OneUIHome-widget-"):
        if marker in dex or marker in policy:
            raise SystemExit(f"{path.name}: obsolete branding {marker!r}")
    for section, markers, edition in (
        (dex, github_code, "github"), (manifest, github_manifest, "github"), (dex, play_code, "play"),
    ):
        for marker in markers:
            found = marker.encode() in section or marker.encode("utf-16le") in section
            if found != (flavor == edition):
                raise SystemExit(f"{path.name}: unexpected presence or absence of {marker}")
    print(f"Verified {flavor} contents and policy in {path.name}")

for edition in ("github", "play"):
    check(outputs / f"apk/{edition}/release/app-{edition}-release.apk", edition)
check(outputs / "bundle/playRelease/app-play-release.aab", "play")
