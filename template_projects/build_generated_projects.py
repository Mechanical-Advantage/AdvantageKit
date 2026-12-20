#!/usr/bin/env python3

# Copyright (c) 2021-2026 Littleton Robotics
# http://github.com/Mechanical-Advantage
#
# Use of this source code is governed by a BSD
# license that can be found in the LICENSE file
# at the root directory of this project.

import argparse
import os
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
GENERATED_DIR = SCRIPT_DIR / "generated"


def create_init_script(maven_repo: Path | None) -> str:
    if maven_repo is not None:
        repo_uri = maven_repo.resolve().as_uri()
        repo_block = f'maven {{ url = uri("{repo_uri}") }}'
    else:
        repo_block = "mavenLocal()"
    return f"allprojects {{\n    repositories {{\n        {repo_block}\n    }}\n}}\n"


def main() -> None:
    parser = argparse.ArgumentParser(description="Build generated AdvantageKit template projects.")
    parser.add_argument(
        "--maven-repo",
        type=Path,
        default=None,
        help="Optional local Maven repository directory to inject via a Gradle init script "
        "(defaults to mavenLocal()).",
    )
    parser.add_argument(
        "projects",
        nargs="*",
        help="Optional subset of generated project directory names to build.",
    )
    args = parser.parse_args()

    if not GENERATED_DIR.exists():
        print("No generated projects found. Run generate_projects.py first.")
        sys.exit(1)

    filters = set(args.projects)
    projects = sorted(p for p in GENERATED_DIR.iterdir() if p.is_dir())
    if filters:
        projects = [p for p in projects if p.name in filters]
        if not projects:
            print(f"No generated projects matched: {', '.join(sorted(filters))}")
            sys.exit(1)
    elif not projects:
        print("No generated projects to build.")
        return

    gradlew = "gradlew.bat" if os.name == "nt" else "./gradlew"
    failed: list[str] = []

    with tempfile.NamedTemporaryFile(
        mode="w", suffix=".gradle", encoding="utf-8", delete=False
    ) as init_file:
        init_file.write(create_init_script(args.maven_repo))
        init_script_path = init_file.name

    try:
        for project in projects:
            print(f"Building {project.name}...")
            result = subprocess.run(
                [gradlew, "--init-script", init_script_path, "build"],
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
    finally:
        if os.path.exists(init_script_path):
            os.remove(init_script_path)

    if failed:
        print(f"\nFailed projects: {', '.join(failed)}")
        sys.exit(1)


if __name__ == "__main__":
    main()
