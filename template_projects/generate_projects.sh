#!/bin/bash

# Copyright (c) 2021-2026 Littleton Robotics
# http://github.com/Mechanical-Advantage
#
# Use of this source code is governed by a BSD
# license that can be found in the LICENSE file
# at the root directory of this project.

# Constants
WPILIB_VERSION="2027.0.0-alpha-7"
PROJECTS=(kitbot_2026 spark_swerve talonfx_swerve vision skeleton)
VENDORDEPS=(
    "CommandsV2 PathplannerLib Phoenix5 Phoenix6 ReduxLib REVLib Studica" # kitbot_2026
    "CommandsV2 PathplannerLib Phoenix6 ReduxLib REVLib Studica" # spark_swerve
    "CommandsV2 PathplannerLib Phoenix6 ReduxLib Studica" # talonfx_swerve
    "CommandsV2 LimelightLib photonlib" # vision
    "" # skeleton
)

# Clear old projects
rm -r generated
mkdir generated

# Iterate over projects
I=-1
for project in "${PROJECTS[@]}"; do
    I=$(expr $I + 1)
    declare -a vendordeps=(${VENDORDEPS[I]})

    # Add template
    cp -r template generated/$project
    sed -i '' -e "s/WPILIB_VERSION/$WPILIB_VERSION/g" generated/$project/build.gradle

    # Add sources
    rsync -r sources/$project/ generated/$project/

    # Add AdvantageKit vendordep
    mkdir generated/$project/vendordeps
    cp ../akit/build/vendordep/AdvantageKit.json generated/$project/vendordeps/AdvantageKit.json

    # Copy additional vendordeps
    for name in "${vendordeps[@]}"; do
        cp vendordeps/$name.json generated/$project/vendordeps/$name.json
    done

    # Create zip
    cd generated/$project
    zip -r ../$project.zip . > /dev/null
    cd ../..

    # Print message
    echo "Generated $project"
done