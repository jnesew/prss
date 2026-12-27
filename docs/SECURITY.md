# Dependency and release checks

[Build and test](BUILDING.md) · [Privacy and permissions](../PRIVACY.md)

## Known build-tool finding

The pinned Gradle 9.9.1 distribution includes Guava 33.4.6-jre, covered by
[GHSA-xxph-c9ww-hj94 / CVE-2026-102554](https://github.com/advisories/GHSA-xxph-c9ww-hj94).
The project override for build dependencies leaves Gradle's bundled library
unchanged. This finding concerns the build environment. The APK runtime
inventory is documented in [Library notices](LICENSES.md). Keep the finding
open until the distribution is updated and checked. A successful build alone
does not establish a clean audit.

## Repeat the audit

Run after changing the stack and before distribution.

```sh
./scripts/audit-stack.sh
python3 -B -m unittest discover -s scripts -p 'test_*.py'
```

The script resolves project and buildscript configurations, inventories bundled
Gradle libraries and sends Maven package names and versions to the
[GitHub advisory API](https://docs.github.com/en/rest/security-advisories/global-advisories).
Authentication via `GITHUB_TOKEN` is optional. Review `build/security/inventory.json`
and `build/security/github-advisories.json` locally. Exit 0 means no matches
in the mapped coverage, 1 means findings and 2 means incomplete coverage or
a query failure. A failed Gradle invocation can also stop the script early.

Check Gradle vendor advisories separately. Shaded code and unmapped libraries,
including the configuration cache report, may need manual review. This scan
does not cover the JDK, SDK, host tools, operating system or application logic.
The optional legacy emulator helper requires a separately reviewed Python
`adb-shell` environment. Use the platform checks in [Building](BUILDING.md)
for release review.

## Updating dependencies

The wrapper pins the Gradle distribution SHA-256. Review wrapper changes
and verify the wrapper JAR against upstream. Review the resolved graph,
source and hashes of changed artifacts before updating
[verification metadata](../gradle/verification-metadata.xml). Run a strict
build and repeat the audit. Retire a buildscript or isolated tooling override
only after checking the upstream replacement. Review changes in packaged
permissions, exported components and [runtime notices](LICENSES.md) too.
