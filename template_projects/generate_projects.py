#!/usr/bin/env python3

# Copyright (c) 2021-2027 Littleton Robotics
# http://github.com/Mechanical-Advantage
#
# Use of this source code is governed by a BSD
# license that can be found in the LICENSE file
# at the root directory of this project.

import argparse
import json
import os
import re
import shutil
import stat
import subprocess
import zipfile
from pathlib import Path

def _read_wpilib_version() -> str:
    props_path = Path(__file__).resolve().parent.parent / "akit" / "gradle.properties"
    for line in props_path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith("wpilibVersion="):
            return line.split("=", 1)[1].strip()
    raise RuntimeError(f"Could not find wpilibVersion in {props_path}")

# Constants
WPILIB_VERSION = _read_wpilib_version()

PROJECTS = [
    {
        "name": "kitbot_2026",
        "vendordeps": [
            "CommandsV2",
            "PathplannerLib",
            "Phoenix5",
            "Phoenix6",
            "ReduxLib",
            "REVLib",
            "Studica",
        ],
        "commands_v3": True,
    },
    {
        "name": "spark_swerve",
        "vendordeps": [
            "CommandsV2",
            "PathplannerLib",
            "Phoenix6",
            "ReduxLib",
            "REVLib",
            "Studica",
        ],
        "commands_v3": True,
    },
    {
        "name": "talonfx_swerve",
        "vendordeps": [
            "CommandsV2",
            "PathplannerLib",
            "Phoenix6",
            "ReduxLib",
            "Studica",
        ],
        "commands_v3": True,
    },
    {
        "name": "vision",
        "vendordeps": [
            "CommandsV2",
            "photonlib",
            "CameraServer",
            "AprilTag"
        ],
        "commands_v3": True,
    },
    {
        "name": "skeleton",
        "vendordeps": [],
        "commands_v3": False,
    },
]

COMMANDS_V2_INLINE = "// COMMANDS_V2"
COMMANDS_V2_START = "// COMMANDS_V2_START"
COMMANDS_V3_START = "// COMMANDS_V3_START"
COMMANDS_END = "// COMMANDS_END"

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_DIR = SCRIPT_DIR.parent
TEMPLATE_DIR = SCRIPT_DIR / "template"
SOURCES_DIR = SCRIPT_DIR / "sources"
VENDORDEPS_DIR = SCRIPT_DIR / "vendordeps"
GENERATED_DIR = SCRIPT_DIR / "generated"
AKIT_VENDORDEP = REPO_DIR / "akit" / "build" / "vendordep" / "AdvantageKit.json"

# <year>.<imageBreaking>-<WPILibBreaking>[.<WPILibNonBreaking>][-<qualifier>]
WPILIB_VERSION_PATTERN = re.compile(
    r"^(\d+)\.(\d+)-(\d+)(?:\.\d+)?(?:-alpha|-beta|-rc)?$"
)


def parse_wpilib_version(version: object) -> tuple[int, int, int] | None:
    if not isinstance(version, str):
        return None
    match = WPILIB_VERSION_PATTERN.match(version)
    if not match:
        return None
    return (int(match.group(1)), int(match.group(2)), int(match.group(3)))


def read_expected_wpilib_version() -> tuple[int, int, int]:
    data = json.loads(AKIT_VENDORDEP.read_text(encoding="utf-8"))
    version = data.get("wpilibVersion")
    parsed = parse_wpilib_version(version)
    if parsed is None:
        raise RuntimeError(
            f"Invalid or missing wpilibVersion ({version!r}) in {AKIT_VENDORDEP}"
        )
    return parsed


def check_vendordeps(
    vendordeps: list[str],
    expected_version: tuple[int, int, int],
    use_v3: bool = False,
) -> list[str]:
    incompatible: list[str] = []
    for dep in vendordeps:
        resolved_dep = "CommandsV3" if (use_v3 and dep == "CommandsV2") else dep
        dep_path = VENDORDEPS_DIR / f"{resolved_dep}.json"
        if not dep_path.exists():
            incompatible.append(resolved_dep)
            continue
        try:
            data = json.loads(dep_path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            incompatible.append(resolved_dep)
            continue
        if (
            not isinstance(data, dict)
            or "wpilibYear" in data
            or parse_wpilib_version(data.get("wpilibVersion")) != expected_version
        ):
            incompatible.append(resolved_dep)
    return incompatible


def ignore_junk(_directory: str, names: list[str]) -> set[str]:
    return {name for name in names if name == ".DS_Store"}


def uncomment_line(line: str) -> str:
    idx = line.find("//")
    if idx == -1:
        return line
    after = line[idx + 2 :]
    if after.startswith(" "):
        after = after[1:]
    return line[:idx] + after


def strip_inline_marker(line: str, marker: str) -> str:
    ending = "\r\n" if line.endswith("\r\n") else ("\n" if line.endswith("\n") else "")
    body = line[: -len(ending)] if ending else line
    idx = body.rfind(marker)
    if idx == -1:
        return line
    return body[:idx].rstrip() + ending


def process_java_file(file_path: Path, use_v3: bool) -> None:
    content = file_path.read_text(encoding="utf-8")
    if (
        COMMANDS_V2_INLINE not in content
        and COMMANDS_V2_START not in content
        and COMMANDS_V3_START not in content
        and COMMANDS_END not in content
    ):
        return

    lines = content.splitlines(keepends=True)
    processed_lines: list[str] = []
    state = "normal"  # "normal" | "v2" | "v3"

    for line_num, line in enumerate(lines, start=1):
        stripped = line.strip()
        if stripped == COMMANDS_V2_START:
            if state != "normal":
                raise ValueError(
                    f"Unexpected {COMMANDS_V2_START} at {file_path}:{line_num}"
                )
            state = "v2"
            continue
        if stripped == COMMANDS_V3_START:
            if state not in ("normal", "v2"):
                raise ValueError(
                    f"Unexpected {COMMANDS_V3_START} at {file_path}:{line_num}"
                )
            state = "v3"
            continue
        if stripped == COMMANDS_END:
            if state == "normal":
                raise ValueError(
                    f"Unexpected {COMMANDS_END} at {file_path}:{line_num}"
                )
            state = "normal"
            continue

        if state == "normal":
            if stripped.endswith(COMMANDS_V2_INLINE):
                if not use_v3:
                    processed_lines.append(strip_inline_marker(line, COMMANDS_V2_INLINE))
            else:
                processed_lines.append(line)
        elif state == "v2":
            if not use_v3:
                processed_lines.append(line)
        elif state == "v3":
            if use_v3:
                processed_lines.append(uncomment_line(line))

    if state != "normal":
        raise ValueError(f"Unclosed commands marker block in {file_path}")

    file_path.write_text("".join(processed_lines), encoding="utf-8")


def create_zip(source_dir: Path, zip_path: Path) -> None:
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for root, dirs, files in os.walk(source_dir):
            dirs.sort()
            files.sort()
            root_path = Path(root)
            for filename in files:
                if filename == ".DS_Store":
                    continue
                file_path = root_path / filename
                arcname = file_path.relative_to(source_dir).as_posix()
                info = zipfile.ZipInfo.from_file(file_path, arcname)
                info.compress_type = zipfile.ZIP_DEFLATED
                file_stat = file_path.stat()
                info.external_attr = (stat.S_IFREG | stat.S_IMODE(file_stat.st_mode)) << 16
                zf.writestr(info, file_path.read_bytes())


def generate_project_dir(
    project_name: str, vendordeps: list[str], use_v3: bool = False
) -> str:
    output_name = f"{project_name}_commandsv3" if use_v3 else project_name
    dest_dir = GENERATED_DIR / output_name

    # Copy base template
    shutil.copytree(TEMPLATE_DIR, dest_dir, ignore=ignore_junk)

    # Replace WPILib version in build.gradle
    build_gradle = dest_dir / "build.gradle"
    build_gradle.write_text(
        build_gradle.read_text(encoding="utf-8").replace(
            "WPILIB_VERSION", WPILIB_VERSION
        ),
        encoding="utf-8",
    )

    # Overlay project sources
    source_dir = SOURCES_DIR / project_name
    shutil.copytree(source_dir, dest_dir, dirs_exist_ok=True, ignore=ignore_junk)

    # Overlay Commands v3 specific files if present
    if use_v3:
        v3_overlay_dir = SOURCES_DIR / f"{project_name}_commandsv3"
        if v3_overlay_dir.exists():
            shutil.copytree(
                v3_overlay_dir, dest_dir, dirs_exist_ok=True, ignore=ignore_junk
            )

    # Process inline Commands v2 / v3 markers in Java files
    src_dir = dest_dir / "src"
    if src_dir.exists():
        for java_file in src_dir.rglob("*.java"):
            process_java_file(java_file, use_v3=use_v3)

    # Copy AdvantageKit and additional vendordeps
    dest_vendordeps = dest_dir / "vendordeps"
    dest_vendordeps.mkdir(exist_ok=True)
    shutil.copy2(AKIT_VENDORDEP, dest_vendordeps / "AdvantageKit.json")

    for dep in vendordeps:
        resolved_dep = "CommandsV3" if (use_v3 and dep == "CommandsV2") else dep
        shutil.copy2(
            VENDORDEPS_DIR / f"{resolved_dep}.json",
            dest_vendordeps / f"{resolved_dep}.json",
        )

    return output_name


def apply_spotless() -> None:
    gradlew = str(REPO_DIR / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    subprocess.run(
        [gradlew, ":template_projects:spotlessGeneratedJavaApply"],
        cwd=REPO_DIR,
        check=True,
    )


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate AdvantageKit template projects.")
    parser.add_argument(
        "--skip-spotless",
        action="store_true",
        help="Skip running Spotless on generated Java sources before zipping.",
    )
    args = parser.parse_args()

    if not AKIT_VENDORDEP.exists():
        raise FileNotFoundError(
            f"AdvantageKit vendordep not found at {AKIT_VENDORDEP}. "
            "Run './gradlew :akit:build' first."
        )

    if GENERATED_DIR.exists():
        shutil.rmtree(GENERATED_DIR)
    GENERATED_DIR.mkdir()

    expected_wpilib_version = read_expected_wpilib_version()

    generated_names: list[str] = []
    skipped_names: list[str] = []
    for project in PROJECTS:
        variants = [False, True] if project["commands_v3"] else [False]
        for use_v3 in variants:
            output_name = f"{project['name']}_commandsv3" if use_v3 else project["name"]
            incompatible = check_vendordeps(
                project["vendordeps"], expected_wpilib_version, use_v3=use_v3
            )
            if incompatible:
                print(
                    f"Skipping {output_name} (incompatible vendordeps: {', '.join(incompatible)})"
                )
                skipped_names.append(output_name)
                continue
            generated_names.append(
                generate_project_dir(
                    project["name"], project["vendordeps"], use_v3=use_v3
                )
            )

    if generated_names and not args.skip_spotless:
        apply_spotless()

    for output_name in generated_names:
        create_zip(GENERATED_DIR / output_name, GENERATED_DIR / f"{output_name}.zip")
        print(f"Generated {output_name}")

    if skipped_names:
        print(f"\nSkipped {len(skipped_names)} template(s): {', '.join(skipped_names)}")


if __name__ == "__main__":
    main()
