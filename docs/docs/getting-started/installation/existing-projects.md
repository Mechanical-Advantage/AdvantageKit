---
sidebar_position: 1
---

# Existing Projects {#existing-projects}

To install the AdvantageKit vendordep, follow the instructions in the WPILib documentation for [installing vendor libraries](https://docs.wpilib.org/en/stable/docs/software/vscode-overview/3rd-party-libraries.html#installing-libraries) and choose "AdvantageKit" from the list. Alternatively, go to "WPILib: Manage Vendor Libraries" > "Install new libraries (online)" in VSCode and paste the URL below.

```
https://github.com/Mechanical-Advantage/AdvantageKit/releases/latest/download/AdvantageKit.json
```

Next, add the following blocks to the `build.gradle` file. Note that the lines under `dependencies` should be combined with the existing `dependencies` block.

```groovy
task(replayWatch, type: JavaExec) {
    mainClass = "org.littletonrobotics.junction.ReplayWatch"
    classpath = sourceSets.main.runtimeClasspath
}

run {
    standardInput = System.in
}

dependencies {
    // ...
    def akitJson = new groovy.json.JsonSlurper().parseText(new File(projectDir.getAbsolutePath() + "/vendordeps/AdvantageKit.json").text)
    annotationProcessor "org.littletonrobotics.akit:akit-processor:$akitJson.version"
}
```

## Robot Configuration {#robot-configuration}

The main `Robot` class **must inherit from `LoggedRobot`** (or `LoggedOpModeRobot` for OpMode-based projects). See [Robot Base Classes](/features/robot-base-classes) for more details.

```java
public class Robot extends LoggedRobot {
    ...
}
```

The user program is responsible for configuring and initializing the logging framework. This setup should be placed in the constructor of `Robot` _before any other initialization_. More information on the importance of initializing the robot code in order can be found under [Uninitialized Inputs](/workflows/common-issues/uninitialized-inputs). An example configuration is provided below:

```java
Logger.recordMetadata("ProjectName", "MyProject"); // Set a metadata value

if (isReal()) {
    Logger.addDataReceiver(new WPILOGWriter()); // Log to a USB stick ("/U/logs")
    Logger.addDataReceiver(new NT4Publisher()); // Publish data to NetworkTables
    Logger.setVendorLogDirectory("/home/systemcore/logs/"); // Capture vendor logs
} else {
    setUseTiming(false); // Run as fast as possible
    String logPath = LogFileUtil.findReplayLog(); // Pull the replay log from AdvantageScope (or prompt the user)
    Logger.setReplaySource(new WPILOGReader(logPath)); // Read replay log
    Logger.addDataReceiver(new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim")).withNoCompression()); // Save outputs to a new log
}

Logger.start(); // Start logging! No more data receivers, replay sources, or metadata values may be added.
```

:::info
By default, `WPILOGWriter` writes to a USB stick (`"/U/logs"`) when running on Systemcore. **A FAT32-formatted USB stick must be connected to one of the Systemcore USB ports.** See [Log Receivers & Data Sources](/features/log-receivers) for details.
:::

This setup enters replay mode for all simulator runs. If you also want to run physics simulation, see [Replay Configuration](/workflows/replay-configuration) for different ways to switch between simulation and replay.
