# Adapted from PAudioBooks. See scripts/PAudioBooks-LICENSE.txt.
"""Sign or verify PRSS APKs with Android hybrid signatures (v3.2)."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
PACKAGE = "io.github.jnesew.prss"


def status(message):
    print(message, file=sys.stderr, flush=True)


def run(*args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def policy_args(policy, code):
    names = ("base", "classical", "pqc")
    pins = [policy.get(name) for name in names]
    invalid = [name for name, pin in zip(names, pins)
               if not isinstance(pin, str) or not re.fullmatch("[0-9a-f]{64}", pin)]
    if invalid:
        raise ValueError("Set reviewed SHA-256 certificate pins in policy.json for " + ", ".join(invalid))
    if len(set(pins)) != 3:
        raise ValueError("Expected distinct certificate pins")
    cutoff = policy["remove_rollback_from_code"]
    if cutoff is not None and (type(cutoff) is not int or cutoff < 1):
        raise ValueError("Invalid rollback cutoff")
    return [*pins, str(cutoff is None or code < cutoff).lower()]


def inspect_apk(tools, apk, package):
    if not apk.is_file():
        raise ValueError("Expected an APK file")
    run(tools / "zipalign", "-c", "-P", "16", "4", apk)
    info = run(tools / "aapt2", "dump", "badging", apk, stdout=subprocess.PIPE, text=True)
    match = re.match(r"package: name='([^']+)' versionCode='([0-9]+)'", info.stdout)
    if not match or match[1] != package or int(match[2]) < 1:
        raise ValueError("Expected the intended application ID and version code >= 1")
    return int(match[2])


def compile_probe(tools, work):
    jar = tools / "lib/apksigner.jar"
    run("javac", "-proc:none", "--release", "17", "-cp", jar, "-d", work,
        HERE / "HybridSigningProbe.java")
    return ["java", "-cp", os.pathsep.join(map(str, (work, jar))), "HybridSigningProbe"]


def hybrid_alias(role):
    prefix = os.environ.get("HYBRID_ALIAS_PREFIX")
    return f"{prefix}-{role}" if prefix else ""


def sign(tools, probe, policy, source, output, directory, base, extra=(), package=PACKAGE):
    if output.exists():
        raise FileExistsError(f"Choose a new output file. {output} already exists.")
    status(f"Checking unsigned APK {source}")
    code = inspect_apk(tools, source, package)
    expected = policy_args(policy, code)
    status(f"Checking classical and post-quantum signing lineages for version code {code}")
    run(*probe, directory, *expected)
    options = ["--hybrid-min-sdk-version", "37", *base]
    for role in ("classical", "pqc"):
        alias = hybrid_alias(role)
        key_args = ["--ks-key-alias", alias] if alias else []
        options.extend(["--next-signer", "--ks", directory / (role + ".p12"),
                        *key_args, *extra,
                        "--hybrid-signer-role", role, "--signer-lineage", directory / (role + ".lineage")])
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        signed = Path(temp) / "signed.apk"
        status("Signing with apksigner. Match each password prompt to its key.\n"
               "  signer #1                 Original release keystore (base)\n"
               "  hybrid classical signer   RSA-4096 (classical.p12)\n"
               "  hybrid PQC signer         ML-DSA-65 (pqc.p12)\n"
               "A separate key password belongs to the same signer.")
        run(tools / "apksigner", "sign", "--out", signed, "--alignment-preserved", "true",
            "--debuggable-apk-permitted", "false", "--v4-signing-enabled", "false", *options, source)
        status("Checking signed APK alignment, signatures and certificate pins")
        if inspect_apk(tools, signed, package) != code:
            raise ValueError("Version changed during signing")
        run(*probe, signed, *expected)
        os.link(signed, output)  # Publish only verified bytes, never overwrite.
