#!/usr/bin/env python3
"""Resolve the single GitHub release page for a Gatehouse mod version."""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path

import validate_support_matrix


VERSION = re.compile(r"^\d+\.\d+\.\d+(?:[-.][0-9A-Za-z.-]+)?$")
TAG = re.compile(r"^v(?P<version>\d+\.\d+\.\d+(?:[-.][0-9A-Za-z.-]+)?)$")
RELEASE_TARGETS = (
    "fabric-26.3",
    "neoforge-26.3",
    "fabric-26.1.2",
    "neoforge-26.1.2",
    "fabric-1.21.1",
    "neoforge-1.21.1",
    "fabric-1.20.1",
    "forge-1.20.1",
)


def fail(message: str) -> None:
    raise SystemExit(f"release resolution failed: {message}")


def resolve(data: dict, tag: str, mod_version: str) -> dict:
    match = TAG.fullmatch(tag)
    if match is None:
        raise ValueError("release tag must use v<mod-version>")

    version = match.group("version")
    if version != mod_version:
        raise ValueError(f"tag version {version} does not match mod_version {mod_version}")
    if data.get("release_version") != version:
        raise ValueError(
            f"tag version {version} does not match matrix release {data.get('release_version')}"
        )

    targets = [
        target
        for target in data.get("targets", [])
        if target.get("ready")
        and target.get("status") in validate_support_matrix.READY_STATES
        and all(
            target.get("gates", {}).get(name)
            for name in ("build", "artifact_validation", "server_e2e", "publishable")
        )
    ]
    by_id = {target["id"]: target for target in targets}
    missing = [target_id for target_id in RELEASE_TARGETS if target_id not in by_id]
    if missing:
        raise ValueError(f"release has no ready target for: {', '.join(missing)}")
    # The workflow publishes each target in its own step, so an unlisted one would be dropped silently.
    unexpected = [target["id"] for target in targets if target["id"] not in RELEASE_TARGETS]
    if unexpected:
        raise ValueError(f"release workflow does not publish ready targets: {', '.join(unexpected)}")

    ordered_targets = []
    for target_id in RELEASE_TARGETS:
        target = by_id[target_id]
        ordered_targets.append(
            {
                "id": target["id"],
                "loader": target["loader"],
                "minecraft": target["minecraft"],
                "java": str(target["java"]),
                "gradle": target["gradle"],
                "artifact": target["build"]["artifact"],
                "artifact_name": target["build"]["release_name"],
                "dependencies": "fabric-api(required)" if target["loader"] == "fabric" else "",
            }
        )

    return {"tag": tag, "version": version, "targets": ordered_targets}


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--matrix", type=Path, default=Path(".github/support-matrix.json"))
    parser.add_argument("--tag", required=True)
    parser.add_argument("--mod-version", required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()

    try:
        data = json.loads(args.matrix.read_text(encoding="utf-8"))
        validate_support_matrix.validate_data(data)
        manifest = resolve(data, args.tag, args.mod_version)
        args.output.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    except (OSError, json.JSONDecodeError, ValueError) as error:
        fail(str(error))
    print(f"resolved {manifest['tag']} with {len(manifest['targets'])} release targets")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
