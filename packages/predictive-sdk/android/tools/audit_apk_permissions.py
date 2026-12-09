#!/usr/bin/env python3
"""Fail-closed audit of INTERNET permission in a final Android APK."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

# `aapt dump permissions` commonly prints "package: com.example.app";
# other tooling may print the badging-style "package: name='com.example.app'".
PACKAGE_HEADER = re.compile(
    r"^package:\\s+(?:name=['\"][^'\"]+['\"]|[A-Za-z0-9_][A-Za-z0-9_.]*)\\s*$",
    re.MULTILINE,
)
INTERNET_PERMISSION = re.compile(
    r"uses-permission(?:-sdk-\\d+)?:\\s*(?:name=)?['\"]?android\\.permission\\.INTERNET['\"]?(?![A-Za-z0-9_.])"
)


def audit(apk: Path, aapt: Path) -> dict[str, object]:
    if not apk.is_file():
        raise ValueError(f"APK does not exist: {apk}")
    if not aapt.is_file() or not aapt.stat().st_mode & 0o111:
        raise ValueError(f"aapt is missing or not executable: {aapt}")

    digest = hashlib.sha256()
    with apk.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)

    completed = subprocess.run(
        [str(aapt), "dump", "permissions", str(apk)],
        check=False,
        capture_output=True,
        text=True,
    )
    if completed.returncode != 0:
        detail = completed.stderr.strip() or f"exit status {completed.returncode}"
        raise RuntimeError(f"aapt permission inspection failed: {detail}")

    permissions = completed.stdout
    # Exit code zero alone is insufficient: require a recognizable package
    # identity before an empty permission list can be interpreted as clean.
    if not PACKAGE_HEADER.search(permissions):
        raise RuntimeError("aapt permission inspection returned no recognizable package header")
    if INTERNET_PERMISSION.search(permissions):
        raise PermissionError("FAIL: final APK requests android.permission.INTERNET")

    return {
        "schema": "woyengi.android.apk-permission-audit.v1",
        "apk_sha256": digest.hexdigest(),
        "aapt_exit_code": completed.returncode,
        "internet_permission_absent": True,
        "qualification": "PARTIAL_PERMISSION_CHECK_ONLY",
        "runtime_network_trace": "NOT_RUN",
        "permissions_output": permissions.splitlines(),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--aapt", required=True, type=Path)
    args = parser.parse_args()
    try:
        receipt = audit(args.apk, args.aapt)
    except (OSError, ValueError, RuntimeError, PermissionError) as exc:
        print(str(exc), file=sys.stderr)
        return 1
    print(json.dumps(receipt, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
