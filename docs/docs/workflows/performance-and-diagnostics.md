---
sidebar_position: 4
---

# 📈 Performance & Diagnostics {#performance-and-diagnostics}

AdvantageKit automatically records detailed timing, garbage collection, and receiver metrics every loop cycle, and monitors its own logging pipeline for failures. This page explains how to inspect those metrics, diagnose bottlenecks, and detect logging faults on the robot.

:::info
AdvantageKit is designed to handle large logs efficiently (see [WPILOG Efficiency & Compression](/theory/wpilog-efficiency)). In AdvantageScope, the total number of logged fields is displayed at the top of the sidebar; seeing several thousand fields on a competition robot is typical and not a cause for concern by itself.
:::

## Checking Loop Cycle Times {#loop-cycle-times}

All core timing metrics are logged as outputs under `RealOutputs/LoggedRobot/` (or `RealOutputs/LoggedOpModeRobot/` when using `LoggedOpModeRobot`) and `RealOutputs/Logger/`.

### Robot Base Metrics {#robot-base-metrics}

<div className="narrow-col-1">

| Key                         | Description                                                                                                                                                                            |
| :-------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `LoggedRobot/FullCycleMS`   | Total execution time of the entire loop cycle (`UserCodeMS + LogPeriodicMS`). This should stay comfortably below your loop period (`20 ms` by default).                                |
| `LoggedRobot/UserCodeMS`    | Execution time of all user periodic code (subsystems, command scheduler, `robotPeriodic()`, mode periodic methods).                                                                    |
| `LoggedRobot/LogPeriodicMS` | Total execution time of AdvantageKit's own periodic work before and after user code. The timing for individual steps is captured under `RealOutputs/Logger`.                           |
| `LoggedRobot/GCTimeMS`      | Total time spent by the Java garbage collector during the last loop cycle. Note that some GC pauses may occur on background threads without affecting `UserCodeMS` or `LogPeriodicMS`. |
| `LoggedRobot/GCCounts`      | Number of Java garbage collection cycles that occurred during the last loop cycle.                                                                                                     |

</div>

### What Is a Typical Loop Cycle Time? {#typical-cycle-times}

On a typical competition robot running at 50 Hz (`20 ms` period) on Systemcore, `FullCycleMS` is typically **2–8 ms** under normal operation (well below the 20 ms budget), with occasional brief spikes during garbage collection or initialization. Individual loop cycles that exceed the loop cycle period are not a cause for concern unless they noticeably affect the operation of the robot (e.g. stuttering during auto routines). `LogPeriodicMS` is typically **under 1–2 ms**.

:::tip
See [here](/features/robot-base-classes#loop-overrun-timeouts) for details on configuring loop overrun warnings with `LoggedRobot` and `LoggedOpModeRobot`. By default, a warning is printed to the console when an individual loop cycle exceeds 4× the loop period (80 ms for a 20 ms / 50 Hz loop).
:::

## Diagnosing IO Bottlenecks {#diagnosing-io}

AdvantageKit writes log data (to USB storage, NetworkTables, etc.) on a background thread so disk or network IO does not block your main robot loop. Data from each cycle is placed into a bounded queue with a capacity of 500 cycles.

Inspect these fields under `RealOutputs/Logger/DataReceivers/` to monitor background IO health:

<div className="narrow-col-1">

| Key                                     | Description                                                                                                                                                                                                               |
| :-------------------------------------- | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `Logger/DataReceivers/QueuedCycles`     | Number of loop cycles currently waiting in the receiver queue. On a healthy robot, this should stay **under ~50**. A steadily climbing value means one or more receivers cannot keep up with your logging rate.           |
| `Logger/DataReceivers/<ReceiverName>MS` | Time (ms) spent processing each cycle in a specific receiver (for example, `WPILOGWriterMS` or `NT4PublisherMS`). If a receiver's average time exceeds your loop period, the queue will eventually fill up and drop data. |

</div>

:::info
`WPILOGWriter` compresses and writes binary data to storage at an interval of 250 ms, resulting in periodic spikes of >5 ms in `Logger/DataReceivers/WPILOGWriterMS`. This is normal behavior as long as `QueuedCycles` remains relatively small.
:::

AdvantageKit also publishes [Driver Station alerts](#driver-station-alerts) if `QueuedCycles` climbs too high or overflows. If `QueuedCycles` is climbing consistently, take the steps below:

1. **Check which receiver is slow:** Compare `WPILOGWriterMS` vs. `NT4PublisherMS`.
2. **Check your USB drive:** A slow or failing USB flash drive can stall disk flushes and back up `WPILOGWriter`. Try a high-quality USB drive formatted as FAT32.
3. **Adjust `WPILOGXZ` compression:** `WPILOGWriter` enables XZ compression (preset `0`) by default. If `WPILOGWriterMS` is consistently high:
   - Ensure you are not using a high compression preset (`withXZCompressionPreset(...)`). Preset `0` is the fastest compressed option.
   - Disable compression with `new WPILOGWriter().withNoCompression()` to eliminate compression CPU overhead entirely (at the cost of larger `.wpilog` files).

## Driver Station Alerts {#driver-station-alerts}

AdvantageKit automatically monitors its own logging pipeline and publishes diagnostic alerts under the `AdvantageKit` alert group (logged under `RealOutputs/AlertGroups/AdvantageKit`). For details on how all Driver Station alerts are logged, see [Built-In Logging: Alerts](/features/built-in-logging#alerts).

<div className="narrow-col-1-sm">

| Alert                       | Message                                                                                                                                                           | Trigger Condition                                                                                                                                                                  |
| :-------------------------- | :---------------------------------------------------------------------------------------------------------------------------------------------------------------- | :--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **WPILOG Failure**          | "Failed to start WPILOG logging, no data will be saved."                                                                                                          | `WPILOGWriter` failed to open or start writing the log file (for example, missing/unmounted USB drive after timeout or general I/O error). No data is being saved to disk.         |
| **Receiver Queue Warning**  | "Log data receivers are falling behind. If logging with compression, consider lowering the preset or disabling compression."                                      | The log receiver queue has been partially full for a sustained period, indicating that data receivers are falling behind. Remains active for at least 30 seconds once triggered.   |
| **Receiver Queue Overflow** | "Log data receivers are not keeping up, some AdvantageKit data will be lost. If logging with compression, consider lowering the preset or disabling compression." | The log receiver queue reached full capacity and AdvantageKit had to drop log cycles to avoid blocking the main robot loop. Remains active for at least 30 seconds once triggered. |
| **Console Capture Failure** | "Failed to capture console data to AdvantageKit log."                                                                                                             | Systemcore console capture failed to start or encountered an error, so console output is not being saved to the AdvantageKit log.                                                  |
| **Null Value**              | "Skipped logging '...' because ... is null." | Robot code tried to log an array with a `null` element or a record with a `null` component. Remains active until the robot code restarts, even if later values are valid. |

</div>

## Programmatic Fault Getters {#fault-getters}

If you want your robot code to react directly to logging faults (such as flashing a status LED in the pit before a match if a USB stick wasn't plugged in), you can poll the built-in fault getters:

<div className="narrow-col-1">

| Method                           | Returns `true` When...                                                                                                       |
| :------------------------------- | :--------------------------------------------------------------------------------------------------------------------------- |
| `Logger.getReceiverQueueFault()` | The receiver queue is currently full and dropping log data.                                                                  |
| `Logger.getConsoleFault()`       | Console log capture has failed.                                                                                              |
| `wpilogWriter.getFailedFault()`  | `WPILOGWriter` failed to open the log file (e.g., USB mount timeout or I/O error).                                           |
| `wpilogWriter.getFileFault()`    | `WPILOGWriter` is either not currently open (including while waiting for a USB drive to mount) or has encountered a failure. |

</div>

### Example: Checking `WPILOGWriter` Status {#example}

Keep a reference to your `WPILOGWriter` instance when configuring the logger so you can check its fault status later:

```java
private WPILOGWriter wpilogWriter;

public Robot() {
  if (isReal()) {
    wpilogWriter = new WPILOGWriter();
    Logger.addDataReceiver(wpilogWriter);
    Logger.addDataReceiver(new NT4Publisher());
  }
  Logger.start();
}

public boolean hasLoggingFault() {
  return Logger.getReceiverQueueFault()
      || Logger.getConsoleFault()
      || (wpilogWriter != null && wpilogWriter.getFailedFault());
}
```
