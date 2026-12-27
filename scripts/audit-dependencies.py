#!/usr/bin/env python3
"""Check a resolved Gradle inventory against the live GitHub Advisory Database."""

import argparse
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import sys
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from zipfile import BadZipFile, ZipFile


API = "https://api.github.com/advisories"


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        raise ValueError("Unexpected redirect from advisory API")


def bundled_components(gradle_home):
    """Inventory Gradle's bundled libraries as well as the project's Maven graph."""
    components = []
    unmapped = []
    families = {
        "ant": "org.apache.ant", "asm": "org.ow2.asm", "groovy": "org.apache.groovy",
        "kotlinx": "org.jetbrains.kotlinx", "kotlin": "org.jetbrains.kotlin",
        "bcpg": "org.bouncycastle", "bcprov": "org.bouncycastle", "bcutil": "org.bouncycastle",
        "jna": "net.java.dev.jna", "native-platform": "net.rubygrapefruit",
        "opencensus": "io.opencensus",
    }
    artifacts = {
        "annotations": "org.jetbrains", "javax.inject": "javax.inject", "fastutil": "it.unimi.dsi",
        "objenesis": "org.objenesis", "grpc-context": "io.grpc", "ivy": "org.apache.ivy",
        "jspecify": "org.jspecify", "tomlj": "org.tomlj",
    }
    jars = sorted((Path(gradle_home) / "lib").rglob("*.jar"))
    if not jars:
        raise ValueError("Gradle distribution libraries not found")
    for jar in jars:
        if jar.name.startswith("gradle-"):
            continue  # Checked as org.gradle:gradle-core, plus the upstream vendor review.
        if jar.name.startswith("configuration-cache-report-jvm-"):
            # First-party Gradle support code, not published in Maven Central.
            unmapped.append(jar.name)
            continue
        found = False
        with ZipFile(jar) as archive:
            for name in archive.namelist():
                if name.startswith("META-INF/maven/") and name.endswith("/pom.properties"):
                    props = dict(re.findall(r"^(groupId|artifactId|version)=(.+)$", archive.read(name).decode(), re.M))
                    if len(props) == 3:
                        components.append({"group": props["groupId"], "name": props["artifactId"],
                                           "version": props["version"], "scopes": ["gradle-distribution:" + jar.name]})
                        found = True
        # Several upstream jars omit Maven metadata. Use known artifact families and filenames.
        match = re.fullmatch(r"(.+?)-(\d.*?)(?:-min|-no-module-annotation)?\.jar", jar.name)
        if match:
            artifact, version = match.groups()
            group = artifacts.get(artifact)
            for prefix, candidate in families.items():
                if artifact == prefix or artifact.startswith(prefix + "-"):
                    group = candidate
                    break
            if group:
                components.append({"group": group, "name": artifact, "version": version,
                                   "scopes": ["gradle-distribution:" + jar.name]})
                found = True
        if not found:
            unmapped.append(jar.name)
    return components, unmapped


def fetch_advisories(packages):
    advisories = {}
    # Keep URLs comfortably below common proxy limits. GitHub performs version matching.
    for offset in range(0, len(packages), 20):
        url = API + "?" + urlencode({
            "ecosystem": "maven", "type": "reviewed", "is_withdrawn": "false",
            "affects": ",".join(packages[offset:offset + 20]), "per_page": 100,
        })
        visited = set()
        while url:
            parsed = urlsplit(url)
            if parsed.scheme != "https" or parsed.netloc != "api.github.com" or url in visited:
                raise ValueError("Invalid advisory pagination link")
            visited.add(url)
            headers = {"Accept": "application/vnd.github+json", "User-Agent": "PRSS-dependency-audit"}
            token = os.environ.get("GITHUB_TOKEN")
            if token:
                headers["Authorization"] = "Bearer " + token
            with build_opener(NoRedirects()).open(Request(url, headers=headers), timeout=45) as response:
                data = json.load(response)
                if not isinstance(data, list):
                    raise ValueError("GitHub did not return an advisory list")
                for advisory in data:
                    if not advisory.get("withdrawn_at"):
                        advisories[advisory["ghsa_id"]] = advisory
                next_link = re.search(r'<([^>]+)>;\s*rel="next"', response.headers.get("Link", ""))
                url = next_link.group(1) if next_link else None
    return sorted(advisories.values(), key=lambda advisory: advisory["ghsa_id"])


def audit(inventory_path, output_path):
    # Replace stale successful output before network access, so a failed run cannot look clean.
    output_path.parent.mkdir(parents=True, exist_ok=True)
    report = {"checkedAt": datetime.now(timezone.utc).isoformat(), "status": "incomplete"}
    output_path.write_text(json.dumps(report, indent=2) + "\n")
    inventory = json.loads(inventory_path.read_text())
    components = inventory["components"]
    if not components:
        raise ValueError("Empty dependency inventory")
    bundled, unmapped = bundled_components(inventory["gradleHome"])
    components = components + bundled
    packages = sorted({f"{c['group']}:{c['name']}@{c['version']}" for c in components})
    packages.append("org.gradle:gradle-core@" + inventory["gradleVersion"])
    advisories = fetch_advisories(packages)
    report.update({
        "source": "GitHub reviewed, non-withdrawn Maven advisories",
        "status": "findings" if advisories else ("incomplete" if unmapped else "no-known-advisories"),
        "inventory": inventory,
        "bundledComponents": bundled,
        "unmappedBundledJars": unmapped,
        "queriedPackages": packages,
        "advisories": advisories,
    })
    output_path.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n")
    for advisory in advisories:
        print(f"{advisory['severity']}: {advisory['ghsa_id']} {advisory['summary']}")
        print("  " + advisory["html_url"])
    print(f"Checked {len(packages)} coordinates: {len(advisories)} known advisories; report: {output_path}")
    if unmapped:
        print("Bundled jars without Maven mapping: " + ", ".join(unmapped))
    return 1 if advisories else (2 if unmapped else 0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--inventory", type=Path, default=Path("build/security/inventory.json"))
    parser.add_argument("--output", type=Path, default=Path("build/security/github-advisories.json"))
    args = parser.parse_args()
    try:
        return audit(args.inventory, args.output)
    except (OSError, ValueError, KeyError, TypeError, BadZipFile) as error:
        print(f"Advisory audit incomplete ({type(error).__name__}); no clean result was established.", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
