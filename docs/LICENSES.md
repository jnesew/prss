# Bundled library notices

The unsigned release resolves these Maven runtime components.

| Component | Version | License |
| --- | --- | --- |
| Kotlin Standard Library | 2.4.21 | Apache-2.0 |
| JetBrains Annotations | 13.0 | Apache-2.0 |

The inventory and full license text are in `app/src/main/assets/licenses/`.
The attributions come from the upstream versioned source artifacts, including
GWT-derived Kotlin collections and the annotation package's copyright headers.
The release APK carries the notices as assets and the Settings screen reads them
without a network connection. [Kotlin Standard Library sources](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.4.21/kotlin-stdlib-2.4.21-sources.jar),
[JetBrains Annotations sources](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/13.0/annotations-13.0-sources.jar),
[Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

`./gradlew :app:verifyReleaseNotices` compares the resolved release runtime graph
with `components.txt` and verifies each notice asset byte for byte in the APK.
`assembleRelease` runs this check automatically.

## Host tools

The release helper, signature comparison and signing utilities, and their tests
adapt work from [PAudioBooks](https://github.com/jnesew/PAudioBooks) under its
[MIT license](../scripts/PAudioBooks-LICENSE.txt). These tools run on the build
host and stay outside the APK.
