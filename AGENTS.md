# PRSS development instructions

## Repository purpose

PRSS (Plain RSS) is a focused Android RSS/Atom reader in the Plain family.
Its application ID is `io.github.jnesew.prss`. See [Building](docs/BUILDING.md)
and [Releasing](docs/RELEASING.md) for the commands and release checks.

## PlainApps handbook

Before editing, read the [PlainApps handbook](https://github.com/jnesew/plainapps_meta)
README and the relevant guide. Look for a sibling checkout at `../PApps_Meta/`
or `../plainapps_meta/` first, then use the public links in
[Contributing](CONTRIBUTING.md#plainapps-guidance). If neither source is
accessible, mention the gap and continue with this repository's instructions.

- UI and features — `docs/development.md`. Check for duplicate feedback during design, implementation and review.
- SDK, permissions and networking — `docs/android.md`.
- Version updates — `docs/releases.md`. Check release notes, changelog and listing consistency.
- Cross-app decisions — `docs/projects.md`.

These paths are relative to the handbook root. This repository's requirements
take precedence over shared defaults. Flag conflicts for review.

## Work isolation

- Before non-trivial implementation, create a descriptive branch from the latest verified
  `main`. A branch does not need to be pushed before editing.
- Name work branches `work/android-<plain-language-goal>`. Use concise lowercase words
  separated by hyphens, normally three to seven words after `work/`; include a release
  number when it materially helps identification. Examples:
  `work/android-paid-feed-auth`, `work/android-reader-typography`, and
  `work/android-v0.2-background-sync`.
- Do not add dates, session IDs, hashes, or random suffixes by default. If a descriptive
  name already belongs to unrelated active work, add a meaningful scope qualifier; use a
  numeric suffix only as a last-resort collision marker.
- Every concurrent work session must use its own branch and its own clone or Git worktree.
  Never switch branches inside a checkout shared with another active session.
- Inspect status and diffs before every commit. Stage only files belonging to the current
  task.
- Never rebase or force-push an active work branch.
- Do not modify `main` directly unless the user explicitly requests that exact change.

## Local workflow

- Commit coherent changes with clear messages. Push when sharing work or when requested;
  builds and other long operations do not require special checkpoint commits.
- For Codex-assisted commits, use the maintainer's Git identity as author and
  committer for their own work. End the message with a blank line followed by
  `Co-authored-by: Codex <codex@openai.com>`. Preserve the trailer when squashing
  assisted work and respect other contributors' authorship.
- Feature-branch commits do not need signatures; use `git -c commit.gpgsign=false commit`.
  After the user reviews the completed feature, integration uses a squash merge to `main`.
  The user then signs that commit by amending without changing its content. The signature
  marks developer review and verified functionality; do not sign or amend `main` for them.
- When continuing existing work, inspect the working tree and recent commits first.
- Use Kotlin for new application and test code. Keep Android platform tests separate
  from JVM tests as described in [Building](docs/BUILDING.md).
- Keep internal decisions, review notes and sanitized test records in ignored
  `.private/`. Keep public documentation focused on behavior and repeatable checks.
  Never put secrets, private feeds or personal data in the notes folder.

## Main and release discipline

- Keep `main` at the latest verified, usable source state.
- Complete implementation, relevant tests, and Android build verification on the work
  branch before proposing integration.
- Follow [Releasing](docs/RELEASING.md) for version selection, notes and signing.
  Keep development keys separate from release identities. Never publish from the helper.
- Preserve release APKs, source archives, signing keys, and checksums separately from Git.
- Do not create, merge, or publish a pull request unless explicitly authorized.

## Product invariants

- Use standard Android platform APIs so the app can run on Android-based operating systems
  meeting the minimum SDK, independently of Google Play Services, Firebase, analytics,
  accounts, advertisements, and proprietary runtime SDKs.
- The app reads content supplied by RSS or Atom. Do not add full-article website scraping or
  podcast-oriented features without explicit user approval.
- `Latest` remains the default destination. The all-source list stays dense and text-only;
  thumbnails belong only in source timelines.
- Saved articles persist until explicitly unsaved or deleted and remain exempt from normal
  age and count cleanup.
- Sepia remains a reader-only palette; the application theme defaults to the system setting.
- Keep labels concise and supporting explanations to one useful line.

## Security and privacy

- Never commit signing keystores, signing passwords, populated signing property files,
  credentials, tokenized private feed URLs, OPML exports containing private URLs, app
  databases, logs containing request headers, or personal reading data.
- Feed URLs and credentials stored by the app must remain protected by Android Keystore-backed
  encryption. Never log authorization headers or unredacted private URLs.
- Do not weaken HTTPS-only feed handling or credential-origin boundaries without explicit
  review and user approval.
- Check resolved dependencies against reviewed GitHub advisories when changing the stack.
  Keep known findings visible; follow `docs/SECURITY.md` for audit coverage and commands.
- Keep Gradle distribution and dependency checksum verification enabled. Review changed
  artifacts before accepting new checksums.
