# Preparing a PRSS release

[Build and test](BUILDING.md) · [Signing](SIGNING.md) · [Security checks](SECURITY.md)

Run [the helper](../scripts/prepare-obtainium-release.sh) from a clean Git
checkout. It stages local files. The maintainer reviews, commits, tags, pushes
and publishes separately. Only an explicit `--bump` edits tracked files.

## Try the current development build

Use Bash, Git, tar, Python 3.11+ and the [Android build tools](BUILDING.md).
Run the documented Gradle checks first to populate the wrapper and dependency
caches. Development mode needs neither signing keys nor GitHub.

```sh
scripts/prepare-obtainium-release.sh --development --check
scripts/prepare-obtainium-release.sh --development
```

`--check` runs preflight without building or signing. A full run archives
the commit and builds it twice offline in separate directories with strict
dependency verification and the build cache disabled. It compares the unsigned
APKs byte for byte, runs JVM and Python tests, release lint and notice checks,
and verifies the APK's ID, version, permissions, alignment and unsigned state.

| Mode | Directory under `dist/` | APK |
| --- | --- | --- |
| `--development` | `development-vVERSION-COMMIT/` | Unsigned, for inspection |
| `--candidate` | `candidate-vVERSION/` | Signed, for device testing |
| `--prerelease` (default) or `--stable` | `obtainium-vVERSION/` | Signed, for manual publication |

Each bundle has one APK, its `.sha256` file, the committed source archive,
`release-notes.md` and `release.json`. The manifest identifies the commit,
tree, tools, checks and hashes. Verify the checksum inside the bundle with
`sha256sum -c *.apk.sha256`. Back up approved bundles separately. Conflicting
outputs stop preparation. Inspect and archive them before retrying. If a run
was interrupted, confirm it ended before removing its empty lock directory.

## Select the version

[app/build.gradle.kts](../app/build.gradle.kts) holds the visible version and
Android update code. Keep `0.1.0-dev` and code 1 during initial development.
When deliberately preparing the first prototype, run
`scripts/prepare-obtainium-release.sh --bump first`. This removes the suffix
and keeps the reserved code. It does not publish or check GitHub.

For subsequent cycles use `--bump patch` for compatible fixes, `--bump minor`
for compatible features or `--bump major` for breaking changes such as a higher
minimum Android version. The helper uses the higher local or published version,
increments the highest code and drafts both notes. Choose once per cycle.
Check privately distributed builds separately. Every changed APK distributed
to testers or users needs a higher code, including previews.

Review the whole cycle. Write short user-facing notes in
`docs/RELEASE-NOTES-X.Y.Z.md` headed `# PRSS X.Y.Z`. Record notable technical
changes in the [changelog](../CHANGELOG.md). Replace `(unreleased)` with
`— YYYY-MM-DD` before building a candidate you intend to promote. Commit the
reviewed files and [public certificate fingerprints](SIGNING.md).

## Test and stage the first release

Set the intended GitHub repository as `origin` and authenticate GitHub CLI
with read access. Signed modes inspect published releases, including previews,
and skip drafts. They verify each APK's GitHub digest, package, tag, update
code and pinned signers. Use `--first-release` **only** for an empty publication
history. Omit it on subsequent releases.

```sh
scripts/prepare-obtainium-release.sh --candidate --first-release --check
scripts/prepare-obtainium-release.sh --candidate --first-release
```

Run the [device checks](BUILDING.md#device-checks) on the candidate and the
[live audit](SECURITY.md). Record the APK digest, devices, results and unresolved
findings locally. A prepared bundle does not establish device acceptance or a
clean audit. Review the source archive and confirm it is suitable for sharing.

After approval, the reviewed commit must match remote `main` and both copies
of the `vX.Y.Z` tag. The helper can reuse a candidate across a commit signature
change when the source tree is identical. It verifies the signatures against
the rebuilt APK and requires byte-identical reconstruction.

```sh
scripts/prepare-obtainium-release.sh --prerelease --first-release --check
scripts/prepare-obtainium-release.sh --prerelease --first-release
```

Review the printed GitHub command before publishing manually. Use `--stable`
instead for a new stable release. Verify the downloadable APK against the
accepted checksum and record the actual publication date. Promote an existing
preview by changing its prerelease status while preserving the exact APK, code
and tag. For changed bytes, allocate a new version, code and tag.
