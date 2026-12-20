---
sidebar_position: 1
---

import Tabs from "@theme/Tabs";
import TabItem from "@theme/TabItem";

# 🤖 Robot Base Classes {#robot-base-classes}

To synchronize logging and replay with every loop cycle, the main `Robot` class must extend an AdvantageKit robot base class instead of WPILib's `TimedRobot` or `OpModeRobot`. AdvantageKit provides two robot base classes that mirror WPILib's two standard robot architectures:

- **`LoggedRobot`**: Equivalent to WPILib's `TimedRobot`. Uses a single periodic loop with mode callbacks (`robotPeriodic()`, `autonomousPeriodic()`, `teleopPeriodic()`, etc.). This is the default base class used in all AdvantageKit template projects.
- **`LoggedOpModeRobot`**: Equivalent to WPILib's `OpModeRobot`. Runs separate `OpMode` classes selected from the Driver Station (`@Autonomous`, `@Teleop`, and `@Utility`).

## `LoggedRobot` vs. `LoggedOpModeRobot` {#loggedrobot-vs-loggedopmoderobot}

### `LoggedRobot` {#loggedrobot}

`LoggedRobot` is the simpler choice for many command-based and iterative robot programs. `LoggedRobot` supports all standard `IterativeRobotBase` lifecycle methods, plus `setUseTiming(boolean)` (used to run replay faster than real-time) and `setLoopOverrunWarningTimeout(double)`.

### `LoggedOpModeRobot` {#loggedopmoderobot}

`LoggedOpModeRobot` is the AdvantageKit equivalent of WPILib's `OpModeRobot` for teams organizing robot code into distinct `OpMode` classes. See the [WPILib documentation](https://docs.wpilib.org/en/latest/docs/software/basic-programming/opmodes.html) for details on the OpMode framework.

Classes annotated with `@Autonomous`, `@Teleop`, and `@Utility` in the same package (or subpackages) as your `Robot` subclass are automatically discovered and registered, or you can register them manually with `addOpMode(...)`. Like `LoggedRobot`, `LoggedOpModeRobot` supports `setUseTiming(boolean)` and `setLoopOverrunWarningTimeout(double)`.

:::warning
In `LoggedOpModeRobot`, OpMode selection is replayed using a hash of each OpMode's **robot mode** and **name**. See [Built-In Logging: OpModes](./built-in-logging/index.md#opmodes) for details on what changes can break replay.
:::

## Alternatives to Custom Callbacks {#alternatives-to-custom-callbacks}

Unlike WPILib's robot base classes, **neither `LoggedRobot` nor `LoggedOpModeRobot` supports registering custom periodic callbacks**. This is an intentional architectural requirement of deterministic log replay:

1. **Full cycle overhead:** Every AdvantageKit loop cycle captures inputs, updates outputs, and records a complete log frame. Running multiple independent callback rates would either break log synchronization or multiply logging overhead.
2. **Deterministic execution order:** Log replay requires callbacks to execute in a strictly deterministic sequence every cycle. The order of periodic callbacks depends on the execution time of prior loop cycles, so independent callbacks could execute in a different order on the real robot than in replay.

### Recommended Alternatives {#callback-alternatives}

- **For slower periodic tasks** (e.g., polling a slow status update once per second): Run a simple check inside your normal periodic method using a WPILib `Timer` (which uses deterministic AdvantageKit timestamps) or a loop cycle counter (see [`Logger.runEveryN`](<pathname:///javadoc/org/littletonrobotics/junction/Logger.html#runEveryN(int,java.lang.Runnable)>)):

```java
private final Timer slowTimer = new Timer();

public void periodic() {
  if (slowTimer.advanceIfElapsed(1.0)) {
    // Runs once per second deterministically in both real and replay
  }
}
```

- **For faster periodic tasks** (e.g., 200+ Hz odometry sampling or fast closed-loop control): Isolate the high-frequency loop inside an [IO implementation](./recording-inputs/io-interfaces.md) using a dedicated thread that queues timestamped samples to be processed on each main loop cycle. A key advantage of using a separate thread over `addPeriodic(...)` is that the high-frequency loop is **not blocked by the execution time of other callbacks** on the main thread. For example, a 10 ms main loop cycle would otherwise make 200 Hz (5 ms) sampling impossible. See the [High-Frequency Odometry](/theory/high-frequency-odometry) theory page, the [swerve template projects](/getting-started/template-projects), and [Multithreading](/workflows/common-issues/multithreading) for details.
- **For running the entire robot loop faster** (e.g., 100 Hz instead of 50 Hz): Pass a shorter period to `super(periodSecs)` in your `Robot` constructor and verify your loop times using [Performance Debugging](/workflows/performance-debugging).

## Loop Overrun Warning Timeouts {#loop-overrun-timeouts}

Both `LoggedRobot` and `LoggedOpModeRobot` use a watchdog to print a loop overrun warning to the console whenever a cycle takes longer than the configured timeout. By default, AdvantageKit sets this timeout to **4× the loop period** (80 ms for a 20 ms / 50 Hz loop).

You can customize the timeout in your `Robot` constructor:

```java
public Robot() {
  super(0.02); // 20 ms loop period
  setLoopOverrunWarningTimeout(0.04); // Warn if a loop takes longer than 40 ms
  // ...
}
```

### Matching the Command Scheduler Timeout {#command-scheduler-timeout}

If you use the Command-Based framework, make sure its loop overrun watchdog matches your robot base class timeout so you don't get mismatched warnings:

<Tabs>
<TabItem value="v2" label="Commands v2" default>

Commands v2's `CommandScheduler` has its own internal watchdog that defaults to `0.02` seconds (20 ms). Call `setPeriod(...)` to match your desired warning timeout:

```java
CommandScheduler.getInstance().setPeriod(0.04); // Match setLoopOverrunWarningTimeout
```

</TabItem>
<TabItem value="v3" label="Commands v3">

Commands v3's `Scheduler` does not run a separate loop overrun watchdog, so configuring `setLoopOverrunWarningTimeout(...)` on `LoggedRobot` or `LoggedOpModeRobot` is all that is needed.

</TabItem>
</Tabs>

### Choosing an Appropriate Timeout {#choosing-a-timeout}

Why not always leave the timeout at the exact loop period (e.g., 20 ms)?

- Occasional brief spikes (such as Java garbage collection pauses or first-cycle initialization) can momentarily push a single cycle slightly past the nominal period without noticeably affecting robot behavior. Printing console warnings on every minor spike creates unnecessary noise that distracts from real issues.
- Conversely, setting the timeout too high (or ignoring warnings completely) can hide genuinely slow subsystems, blocking CAN calls, or runaway allocations.

**Rule of thumb:**

- Start with the default (**4× loop period**, e.g., 80 ms for a 50 Hz loop) for general competition use. This filters out brief jitter while still catching major faults.
- Lower it (for example, to **1.5×–2× the loop period**, such as 30–40 ms) for robot code that is highly performance-sensitive (e.g. heavily reliant on local control loops).
- Remember that loop overrun warnings are only a coarse alert; for accurate diagnosis, always inspect the logged cycle timing fields (`LoggedRobot/FullCycleMS`, `LoggedRobot/UserCodeMS`, etc.) as described in [Performance Debugging](/workflows/performance-debugging).
