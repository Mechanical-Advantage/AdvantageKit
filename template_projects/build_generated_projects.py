#!/usr/bin/env python3

# Copyright (c) 2021-2026 Littleton Robotics
# http://github.com/Mechanical-Advantage
#
# Use of this source code is governed by a BSD
# license that can be found in the LICENSE file
# at the root directory of this project.

import os
import subprocess
import sys
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
GENERATED_DIR = SCRIPT_DIR / "generated"


def main() -> None:
    if not GENERATED_DIR.exists():
        print("No generated projects found. Run generate_projects.py first.")
        sys.exit(1)

    filters = set(sys.argv[1:])
    projects = sorted(p for p in GENERATED_DIR.iterdir() if p.is_dir())
    if filters:
        projects = [p for p in projects if p.name in filters]
        if not projects:
            print(f"No generated projects matched: {', '.join(sorted(filters))}")
            sys.exit(1)

    gradlew = "gradlew.bat" if os.name == "nt" else "./gradlew"
    failed: list[str] = []

    for project in projects:
        print(f"Building {project.name}...")
        result = subprocess.run(
            [gradlew, "build"],
            cwd=project,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
        if result.returncode != 0:
            print(f"FAILED: {project.name}")
            print(result.stdout)
            failed.append(project.name)
        else:
            print(f"Succeeded: {project.name}")

    if failed:
        print(f"\nFailed projects: {', '.join(failed)}")
        sys.exit(1)


if __name__ == "__main__":
    main()
