---
sidebar_position: 3
---

# 🚨 Logging Alerts & Faults {#logging-alerts-and-faults}

AdvantageKit automatically monitors its own logging pipeline for failures and publishes both Driver Station alerts and programmatic fault getters (for LEDs, custom telemetry, or pre-match checks).

:::info
This page covers alerts **created by AdvantageKit** to report the health of the logging system itself. AdvantageKit also automatically records **all Driver Station alerts**; see [Built-In Logging: Alerts](./index.md#alerts) for details on how alerts are logged.
:::

## Driver Station Alerts {#driver-station-alerts}

All built-in AdvantageKit alerts are published in the `AdvantageKit` alert group (logged under `RealOutputs/AlertGroups/AdvantageKit`).

<div className="narrow-col-1-sm">

| Alert                       | Message                                                                                                                                                                     | Trigger Condition                                                                                                                                                                  |
| :-------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | :--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **WPILOG Failure**          | ⚠️ "Failed to start WPILOG logging, no data will be saved."                                                                                                                 | `WPILOGWriter` failed to open or start writing the log file (for example, missing/unmounted USB drive after timeout or general I/O error). No data is being saved to disk.         |
| **Receiver Queue Warning**  | ℹ️ "Log data receivers are falling behind. If logging with compression, consider lowering the preset or disabling compression."                                             | The log receiver queue has been partially full for a sustained period, indicating that data receivers are falling behind. Remains active for at least 30 seconds once triggered.   |
| **Receiver Queue Overflow** | ⚠️ "Log data receivers are not keeping up, some AdvantageKit data will be lost. If logging with compression, consider lowering the preset or disabling compression."        | The log receiver queue reached full capacity and AdvantageKit had to drop log cycles to avoid blocking the main robot loop. Remains active for at least 30 seconds once triggered. |
| **Console Capture Failure** | ⚠️ "Failed to capture console data to AdvantageKit log."                                                                                                                    | Systemcore console capture failed to start or encountered an error, so console output is not being saved to the AdvantageKit log.                                                  |

</div>

:::tip
If you see receiver queue alerts on the real robot, check [Performance Debugging](/workflows/performance-debugging#improving-receiver-performance); lowering/disabling `WPILOGXZ` compression or switching to a different USB drive usually resolves the issue.
:::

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
