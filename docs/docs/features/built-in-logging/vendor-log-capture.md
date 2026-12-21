---
sidebar_position: 4
---

# Vendor Log Capture {#vendor-log-capture}

AdvantageKit includes built-in support for capturing third-party vendor log files (such as CTRE Phoenix 6 and REV status logs) and embedding them directly inside the active `.wpilog` or `.wpilogxz` file.

For setup instructions, supported workflows, how capture works, and exporting original vendor log files, see the **[AdvantageScope Universal Logging documentation](https://docs.advantagescope.org/more-features/universal-logging)**.

- **Real robot only:** Vendor log capture (`Logger.setVendorLogDirectory(...)`) is automatically disabled in simulation and replay.
- **Diagnostics only (not replayed):** Captured vendor logs are saved alongside your telemetry for post-match inspection and are **not** replayed into robot code. Any hardware data used by your robot logic must still be read through an [IO interface](/features/recording-inputs/io-interfaces).
- **Receiver queue protection:** If AdvantageKit's receiver queue starts backing up or a file write fault occurs, vendor log capture automatically pauses draining new data so core robot logging is not starved.
- **WPILOGXZ compression:** When using `WPILOGWriter`'s default [WPILOGXZ compression](/features/log-receivers#wpilogxz), embedded vendor logs are compressed alongside the rest of the log file. If vendor logs are very large and cause receiver queue buildup, see [Performance & Diagnostics](/workflows/performance-and-diagnostics#diagnosing-io).
