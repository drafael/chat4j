"""Report exact npm advisory matches and the Chromium version selected by JCEF."""

import json
import re
import sys
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "target"
OSV = "https://api.osv.dev/v1/querybatch"
CHROME_STABLE = "https://googlechromelabs.github.io/chrome-for-testing/last-known-good-versions.json"


def read_json(request):
    with urlopen(request, timeout=30) as response:
        return json.load(response)


def write_report(name, report):
    TARGET.mkdir(exist_ok=True)
    (TARGET / name).write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


def audit_npm():
    notices = (ROOT / "THIRD_PARTY_NOTICES.md").read_text(encoding="utf-8")
    packages = re.findall(r"^- npm: `pkg:npm/([^\s`]+)@([^\s`]+)`$", notices, re.MULTILINE)
    if not packages:
        raise ValueError("No vendored npm packages found in THIRD_PARTY_NOTICES.md")

    queries = [
        {"package": {"name": name, "ecosystem": "npm"}, "version": version}
        for name, version in packages
    ]
    request = Request(OSV, json.dumps({"queries": queries}).encode(), {"Content-Type": "application/json"})
    results = read_json(request)["results"]
    if len(results) != len(queries):
        raise ValueError("OSV did not return one result per npm package")
    while any("next_page_token" in result for result in results):
        indices = [index for index, result in enumerate(results) if "next_page_token" in result]
        page = [dict(queries[index], page_token=results[index].pop("next_page_token")) for index in indices]
        request = Request(OSV, json.dumps({"queries": page}).encode(), {"Content-Type": "application/json"})
        for index, result in zip(indices, read_json(request)["results"], strict=True):
            results[index].setdefault("vulns", []).extend(result.get("vulns", []))
            if "next_page_token" in result:
                results[index]["next_page_token"] = result["next_page_token"]

    report = []
    for (name, version), result in zip(packages, results, strict=True):
        ids = sorted({entry["id"] for entry in result.get("vulns", [])})
        report.append({"package": name, "version": version, "advisories": ids})
        print(f"{name}@{version}: {', '.join(ids) if ids else 'no OSV matches'}")
    write_report("vendored-npm-osv.json", report)
    return int(any(entry["advisories"] for entry in report))


def audit_chromium():
    dependencies = (TARGET / "jcef-dependency.txt").read_text(encoding="utf-8")
    versions = re.findall(r"me\.friwi:jcef-api:jar:([^:\s]+)\+chromium-([\d.]+):", dependencies)
    if len(versions) != 1:
        raise ValueError("Could not identify the Chromium version in the resolved JCEF dependency")
    jcef, embedded = versions[0]
    stable = read_json(CHROME_STABLE)["channels"]["Stable"]["version"]
    behind_stable = tuple(map(int, embedded.split("."))) < tuple(map(int, stable.split(".")))
    write_report("embedded-chromium.json", {
        "jcefApiVersion": f"{jcef}+chromium-{embedded}",
        "embeddedChromiumVersion": embedded,
        "chromeForTestingStableVersion": stable,
        "behindStable": behind_stable,
    })
    prefix = "::warning::" if behind_stable else ""
    print(f"{prefix}JCEF selects Chromium {embedded}; Chrome for Testing Stable is {stable}.")
    print("This compares build versions; it does not inspect a running native installation or determine CVE reachability.")
    return 0


if __name__ == "__main__":
    if sys.argv[1:] == ["npm"]:
        sys.exit(audit_npm())
    if sys.argv[1:] == ["chromium"]:
        sys.exit(audit_chromium())
    sys.exit("Usage: python3 scripts/audit-packaged-assets.py {npm|chromium}")
