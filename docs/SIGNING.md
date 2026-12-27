# Release signing

PRSS requires [Android hybrid signatures](https://source.android.com/docs/security/features/apksigning/v3-2)
from its first release. The base certificate signs for older Android versions.
For API 37 and later, PRSS also checks the classical and post-quantum signers
and their separate rotation histories. The [policy](../tools/signing/policy.json)
ships with unset fingerprints. Signed preparation stops until all three are
reviewed. Debug builds and unsigned [development bundles](RELEASING.md) work
without release keys.

## Test the host first

Use Build Tools 37.0.0, a JDK 17 with ML-DSA-65 support and the same JDK on
`PATH` and in `JAVA_HOME`. Install the [pinned comparison tools](../scripts/release-tools.requirements.txt)
in a Python environment outside the checkout. The fixture uses disposable keys
and a code-free APK with a different package name.

```sh
python3 -m pip install --require-hashes --only-binary=:all: -r scripts/release-tools.requirements.txt
python3 scripts/compare_apk_signatures.py --check
CHECK_SIGNATURE_COPY=1 python3 -B tools/signing/test_hybrid.py
```

## Provision once

Keep all keystores, passwords, lineage files and recovery copies outside the
repository, including its ignored directories. Use new PRSS identities and
back them up securely. Enter passwords only at interactive prompts.

1. Choose a new base release key and two distinct hybrid keys. Set
   `RELEASE_KEYSTORE` to the absolute path of the base store, `RELEASE_KEY_ALIAS`
   to its alias and `HYBRID_DIR` to an external directory.
2. Place the RSA-4096 and ML-DSA-65 private keys in separate PKCS12 stores
   named `classical.p12` and `pqc.p12` in that directory. Use one key per
   store, or export `HYBRID_ALIAS_PREFIX` to select `PREFIX-classical` and
   `PREFIX-pqc` on every run.
3. Use [apksigner rotate](https://developer.android.com/tools/apksigner) to
   create `classical.lineage` and `pqc.lineage`, each directly from the base
   to its respective signer. Grant installed-data access on both. The initial
   policy sets `remove_rollback_from_code` to 1, so use `--set-rollback false`
   for the old signer on both branches. Review this recovery choice before
   provisioning. It disallows reverting to base-only signing on devices
   that have accepted the hybrid identity.
4. Check each certificate's SHA-256 with `keytool -list -v` against independent
   provisioning records. Enter the three public fingerprints as lowercase hex
   without separators in the policy. Never derive trusted pins from a candidate.
5. Run `scripts/prepare-obtainium-release.sh --setup` in a terminal.
   Setup checks the lineages and key access and saves only paths and the
   base alias in ignored `signing/release.local.json`. Environment values
   override those settings. Commit only the reviewed public policy.

[Prepare a candidate](RELEASING.md#test-and-stage-the-first-release) to check
the actual signed APK against the pins and unsigned rebuild. Preserve all three
signing identities for updates.
