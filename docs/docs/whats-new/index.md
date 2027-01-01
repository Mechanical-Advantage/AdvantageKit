---
title: What's New in 2027?
sidebar_position: 1
---

import BannerLight from "../img/whats-new/banner-light.png";
import BannerDark from "../img/whats-new/banner-dark.png";

#

<img src={BannerLight} className="light-only" />
<img src={BannerDark} className="dark-only" />

The 2027 version of AdvantageKit is now available! Check the [installation docs](/getting-started/installation/), [migration guide](./migration-guide.md), and [full changelog](https://github.com/Mechanical-Advantage/AdvantageKit/releases) for details. In addition to adding support for WPILib 2027 and Systemcore, this release includes several major new features and enhancements. The most notable features in this release are documented below.

**We value your feedback! Feedback, feature requests, and bug reports are welcome on the [issues page](https://github.com/Mechanical-Advantage/AdvantageKit/issues).**

![AdvantageKit visualization](../img/whats-new/hero.png)

## 🍋‍🟩 Systemcore Compatibility {#systemcore-compatibility}

AdvantageKit 2027 adds full support for **WPILib 2027** and **Systemcore**, including updated Driver Station and HID APIs (`RobotState`, `MatchState`, `Gamepad`, etc.) and native struct logging for `Color` and `Color8Bit`.

The `SystemStats` table has also been rebuilt for Systemcore with built-in diagnostics for the onboard IMU, per-bus CAN status, network interfaces, CPU/memory/storage utilization, hardware faults, and software versions (OS, WPILib, and AdvantageKit). All built-in fields now include **unit and detail metadata** for unit-aware graphing and field descriptions in AdvantageScope. See [System Stats](/features/built-in-logging/system-stats) for a full reference.

:::tip
For a complete list of breaking API and log key changes from 2026, check the [Migration Guide](./migration-guide.md).
:::

## 🏠 2027 Template Projects {#updated-template-projects}

All [AdvantageKit template projects](/getting-started/template-projects) have been updated for WPILib 2027 and Systemcore with several new features:

- **Commands v2 & Commands v3:** All command-based templates (KitBot, Spark Swerve, TalonFX(S) Swerve, and Vision) are published in both [Commands v2 and Commands v3](/getting-started/template-projects#commands-v2-vs-commands-v3) variants.
- **Preconfigured Simulation GUI:** Every template includes a streamlined [Simulation GUI layout](/getting-started/template-projects#simulation-layout) with pre-mapped keyboard gamepad controls, making it easy to drive and test in physics simulation without a physical controller.
- **Command Scheduler Telemetry:** Built-in logging for active commands and subsystem requirements.
- **Built-In Limelight Driver:** The [Vision template](/getting-started/template-projects/vision-template) now uses WPILib's built-in Limelight driver instead of raw NetworkTables topics.

![Preconfigured Simulation GUI layout](../getting-started/template-projects/img/sim-layout.png)

## 🎚️ Automatic Tunables Replay {#tunables-replay}

Dashboard inputs and tuning values using **WPILib's Tunables API** (`Tunables`, `TunableDouble`, `Selectable`, `PIDController`, `Field2d`, `Command`, etc.) are now **automatically logged and replayed** under `TunableInputs`. This replaces `LoggedDashboardChooser` and `LoggedNetwork*` with zero extra boilerplate — your dashboard code is now identical to vanilla WPILib:

```java
private final Selectable<Command> autoChooser = new Selectable<>();
private final TunableDouble flywheelSetpoint = Tunables.addDouble("Flywheel/SetpointRPM", 3000.0);
private final PIDController flywheelPID = new PIDController(0.1, 0.0, 0.0);

public RobotContainer() {
  autoChooser.addDefault("Do Nothing", Commands.none());
  Tunables.publish("Auto Routine", autoChooser);
  Tunables.publish("Flywheel/PID", flywheelPID);
}
```

Check the [Tunables documentation](/features/built-in-logging/tunables) for more details and examples.

## 🕹️ OpMode Integration {#opmode-integration}

AdvantageKit now supports WPILib's new OpMode architecture via [`LoggedOpModeRobot`](/features/robot-base-classes#loggedopmoderobot), a drop-in equivalent to `OpModeRobot` with automatic discovery of `@Autonomous`, `@Teleop`, and `@Utility` classes.

Active OpMode selection is [automatically logged and replayed](/features/built-in-logging#opmodes), ensuring the exact same OpMode runs during deterministic replay. For teams using `LoggedRobot`, the AdvantageKit template projects also include an `OpModeChooser` helper for selecting autonomous routines directly from the Driver Station without NetworkTables.

## ✨ Annotation Processor Updates {#annotation-processor}

The annotation processor now includes **`@GenerateBlank`**, which automatically generates a blank no-op implementation (`<InterfaceName>Blank`) of an IO interface for log replay or stubbed simulation hardware. This lets you avoid adding `default` method bodies to the interface itself, preserving compile-time checks that real and simulated implementations implement every required method:

```java
@GenerateBlank
public interface MyIO {
  @AutoLog
  public static class MyIOInputs {
    public double positionRad = 0.0;
  }

  public void updateInputs(MyIOInputs inputs);
  public void setVoltage(double volts);
}
// Generates MyIOBlank (implementing MyIO) with no-op methods
```

In addition, `@AutoLog` and `LogTable.get` now safely handle `null` default values during replay. Check [Input Annotations](/features/recording-inputs/annotation-logging) for details.

The annotation processor now also checks user code and throws an error on the usage of WPILib classes that were re-implemented by AdvantageKit (e.g. `TimedRobot`, which is replaced by `LoggedRobot`). This prevents you from accidentally using the wrong classes when writing robot code.

If the usage of the original WPILib class was intended, this error can be suppressed using the `@SuppressWarnings("Akit.LoggedUsage")` annotation.

## 🪵 WPILOGXZ Compression {#wpilogxz-compression}

`WPILOGWriter` now saves compressed **`.wpilogxz`** files by default, dramatically reducing log file sizes on disk and speeding up downloads. Both **AdvantageScope** and `WPILOGReader` open `.wpilogxz` files natively with no manual decompression step.

`WPILOGWriter` also introduces a fluent builder API for configuring compression and AdvantageScope auto-open behavior:

```java
// Default: compressed .wpilogxz
Logger.addDataReceiver(new WPILOGWriter());

// Uncompressed .wpilog with custom open behavior (recommended for fast replay output)
Logger.addDataReceiver(
    new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim"))
        .withNoCompression()
        .withAdvantageScopeOpenBehavior(AdvantageScopeOpenBehavior.ALWAYS));
```

See [Log Receivers: WPILOGXZ](/features/log-receivers#wpilogxz) and [WPILOG Efficiency](/theory/wpilog-efficiency) for details.

## 🪐 Vendor Log Capture {#vendor-log-capture}

AdvantageKit can now capture third-party vendor log files and embed them directly inside the active `.wpilog` or `.wpilogxz` file via `Logger.setVendorLogDirectory(...)`.

Embedded vendor logs are compressed alongside robot telemetry when using WPILOGXZ. Check the [Vendor Log Capture docs](/features/built-in-logging/vendor-log-capture) and the [AdvantageScope Universal Logging documentation](https://docs.advantagescope.org/more-features/universal-logging) for setup and export instructions.

## 🚨 Built-In Logger Alerts {#built-in-logger-alerts}

AdvantageKit now automatically publishes **Driver Station alerts** if a logging issue occurs — including a missing USB drive or `WPILOGWriter` failure, a backed-up receiver queue, or a console capture failure.

Programmatic fault getters on `Logger` (`getReceiverQueueFault()`, `getConsoleFault()`) and `WPILOGWriter` (`getFailedFault()`, `getFileFault()`) also allow robot code to react directly to logging issues (for example, flashing a status LED in the pit if a USB drive is not connected). See [Performance & Diagnostics](/workflows/performance-and-diagnostics#driver-station-alerts) for details.

## 🎛️ Performance Management {#performance-management}

Several new tools make it easier to monitor and tune logging performance:

- **Improved Receiver Diagnostics:** Per-receiver cycle timing (`Logger/DataReceivers/<ReceiverName>MS`) is logged alongside `QueuedCycles` to help pinpoint slow receivers or failing USB drives.
- **Configurable Loop Overrun Warnings:** Customize the overrun warning threshold with `setLoopOverrunWarningTimeout(...)` on `LoggedRobot` and `LoggedOpModeRobot` (now defaulting to **4× the loop period** to reduce noise from brief spikes).
- **Reliable Replay Output:** Faster-than-real-time replay now waits for slow log receivers (such as compressed log writers) instead of dropping cycles.

See [Performance & Diagnostics](/workflows/performance-and-diagnostics) for details.

## 📚 Updated Documentation {#updated-documentation}

The AdvantageKit documentation has been reorganized and expanded for 2027:

- Reorganized into dedicated **Features** and **Workflows** sections for easier navigation.
- New guides covering [System Stats](/features/built-in-logging/system-stats), [Tunables](/features/built-in-logging/tunables), [Vendor Log Capture](/features/built-in-logging/vendor-log-capture), [Log Receivers & Data Sources](/features/log-receivers), [Robot Base Classes](/features/robot-base-classes), [Performance & Diagnostics](/workflows/performance-and-diagnostics), [Replay Configuration](/workflows/replay-configuration), [WPILOG Efficiency](/theory/wpilog-efficiency), and the 2027 [Migration Guide](./migration-guide.md).
- Commands v2 vs. Commands v3 guidance and code tabs integrated throughout the documentation.

## 🧱 Platform Compatibility {#platform-compatibility}

- Built with Java 25 to match WPILib 2027.
- Added native support for Windows ARM64.
- Native binaries are now code-signed on Windows and macOS.
