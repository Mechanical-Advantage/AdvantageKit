---
sidebar_class_name: hidden
displayed_sidebar: null
hide_table_of_contents: true
---

# Welcome to AdvantageKit {#welcome-to-advantagekit}

AdvantageKit is a logging, telemetry, and replay framework developed by Team 6328. AdvantageKit enables log replay, where the full state of the robot code can be replayed in simulation based on a log file ([What is AdvantageKit?](/getting-started/what-is-advantagekit/)).

:::danger
**_AdvantageKit is not a general-purpose logging framework._** Before continuing, check the documentation for:

- [AdvantageScope](https://docs.advantagescope.org), our robot telemetry application which _does not require AdvantageKit to use_.
- [WPILib Telemetry API](https://docs.wpilib.org/en/stable/docs/software/telemetry/index.html), a simpler built-in telemetry and logging system included in WPILib (does not support log replay in simulation, but covers the needs of many teams).

:::

## REQUIRED {#required}

**The steps below are required to complete a valid installation of AdvantageKit.**

:::tip
Instead of installing AdvantageKit in an existing project, consider using one of AdvantageKit's [template projects](/getting-started/template-projects) to get started more quickly. These projects can be downloaded from the [latest release](https://github.com/Mechanical-Advantage/AdvantageKit/releases/latest) and include prebuilt subsystems for **swerve drives**, **vision systems**, the ***FIRST*® KitBot**, and more!
:::

1. Add the following blocks to the `build.gradle` file. Note that the lines under `dependencies` should be combined with the existing `dependencies` block.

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

2. Configure the main `Robot` class to inherit from `LoggedRobot` (or `LoggedOpModeRobot`) as shown below. See [Robot Base Classes](/features/robot-base-classes) for details.

```java
public class Robot extends LoggedRobot {
    ...
}
```

3. Initialize the logging framework in the constructor of `Robot` _before any other initialization_. An example configuration is provided below:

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
By default, the `WPILOGWriter` class writes to a USB stick (`"/U/logs"`) when running on Systemcore. **A FAT32-formatted USB stick must be connected to one of the Systemcore USB ports**.
:::

This setup enters replay mode for all simulator runs. If you also need to run physics simulation, see [Replay Configuration](/workflows/replay-configuration) for options to switch between simulation and replay.

:::note
For all support requests, please email software@team6328.org.
:::
