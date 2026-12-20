#!/usr/bin/env python3
"""Download every crate pinned in module/Cargo.lock into module/vendor.

Only needed when Cargo cannot reach crates.io itself (for example when the
host TLS stack is unable to use the system credential store). The result is a
plain directory source, so the module still builds with `cargo build --offline`
and no network access.
"""

import io
import json
import os
import re
import sys
import tarfile
import urllib.request

MODULE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LOCK_PATH = os.path.join(MODULE_DIR, "module", "Cargo.lock")
VENDOR_DIR = os.path.join(MODULE_DIR, "module", "vendor")
DOWNLOAD = "https://static.crates.io/crates/{name}/{version}/download"


def packages(lock_text):
    for block in lock_text.split("[[package]]")[1:]:
        name = re.search(r'^name = "([^"]+)"', block, re.M)
        version = re.search(r'^version = "([^"]+)"', block, re.M)
        checksum = re.search(r'^checksum = "([^"]+)"', block, re.M)
        source = re.search(r'^source = "([^"]+)"', block, re.M)
        if name and version and checksum and source and "crates.io" in source.group(1):
            yield name.group(1), version.group(1), checksum.group(1)


def fetch(name, version):
    url = DOWNLOAD.format(name=name, version=version)
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def extract(name, version, payload):
    target = os.path.join(VENDOR_DIR, f"{name}-{version}")
    prefix = f"{name}-{version}/"
    with tarfile.open(fileobj=io.BytesIO(payload), mode="r:gz") as archive:
        for member in archive.getmembers():
            if not member.name.startswith(prefix):
                continue
            member.name = member.name[len(prefix):]
            if member.name:
                archive.extract(member, target)
    return target


def main():
    with open(LOCK_PATH, encoding="utf-8") as handle:
        entries = list(packages(handle.read()))
    os.makedirs(VENDOR_DIR, exist_ok=True)
    for name, version, checksum in entries:
        target = os.path.join(VENDOR_DIR, f"{name}-{version}")
        if os.path.isfile(os.path.join(target, ".cargo-checksum.json")):
            continue
        target = extract(name, version, fetch(name, version))
        with open(os.path.join(target, ".cargo-checksum.json"), "w", encoding="utf-8") as handle:
            json.dump({"files": {}, "package": checksum}, handle)
        print(f"vendored {name} {version}")


if __name__ == "__main__":
    sys.exit(main())
