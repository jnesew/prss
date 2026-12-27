# Contributing to PRSS

Keep Latest text-only and show thumbnails only in individual feeds.
Saved articles must survive routine cleanup. Use the content supplied by
the feed. See [Privacy and permissions](PRIVACY.md) and [dependency checks](docs/SECURITY.md).

## PlainApps guidance

Start with the [PlainApps principles](https://github.com/jnesew/plainapps_meta#principles).
Follow this app's requirements where they differ from the shared defaults.

- [Development](https://github.com/jnesew/plainapps_meta/blob/main/docs/development.md) covers UI feedback, dependencies and testing.
- [Android support and access](https://github.com/jnesew/plainapps_meta/blob/main/docs/android.md) covers compatibility, permissions and networking.
- [Versioning and releases](https://github.com/jnesew/plainapps_meta/blob/main/docs/releases.md) covers version numbers, release notes and changelogs.
- [Project register](https://github.com/jnesew/plainapps_meta/blob/main/docs/projects.md) lists app-specific settings and planned changes.

## Before submitting

Follow [Build and test](docs/BUILDING.md). For retention changes, save an
article, run cleanup and reopen it offline. Use synthetic feeds and redact
private URLs, credentials and reading history from examples and reports.

Keep the change focused. Describe the effect on users, any new permissions
or dependencies, and what you tested. For documentation edits, check the
links and review the diff. Agent instructions are in [AGENTS.md](AGENTS.md).
