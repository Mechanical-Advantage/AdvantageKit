---
sidebar_position: 5
---

# 📡 Log Receivers & Data Sources {#log-receivers}

AdvantageKit separates logging logic from where log data is written or read using two interfaces:

- **`LogDataReceiver`** (`Logger.addDataReceiver(...)`): Receives every cycle's log table on a background thread (e.g., writing to a file or streaming over the network). You can add multiple receivers at once.
- **`LogReplaySource`** (`Logger.setReplaySource(...)`): Supplies recorded inputs from a log file when running in replay mode.

All data receivers and replay sources must be registered in the `Robot` constructor **before** calling `Logger.start()`.

## Built-In Data Receivers {#data-receivers}

### `WPILOGWriter` {#wpilogwriter}

`WPILOGWriter` saves log data to a `.wpilogxz` or `.wpilog` file on disk. It is the standard receiver for recording match logs on a real robot and saving replay outputs in simulation.

```java
// Real robot: writes compressed .wpilogxz logs to a USB drive ("/U/logs")
Logger.addDataReceiver(new WPILOGWriter());

// Custom folder or file path
Logger.addDataReceiver(new WPILOGWriter("/U/logs"));
Logger.addDataReceiver(new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim")).withNoCompression());
```

#### Storage & Auto-Renaming on Systemcore {#wpilogwriter-storage}

- When constructed with no arguments (`new WPILOGWriter()`), logs are saved to `/U/logs` on a real robot (Systemcore) and `logs/` in simulation.
- On Systemcore, **a FAT32-formatted USB drive** should be connected to one of the USB ports (mounted at `/U`). `WPILOGWriter` waits briefly for the USB drive to mount at boot if needed.
- If a specific filename is not provided, `WPILOGWriter` automatically generates a unique filename and renames it once valid system time and FMS match information become available (e.g., `akit_27-03-14_15-30-00_nhgrs_q12.wpilogxz`).

#### WPILOGXZ Compression {#wpilogxz}

By default, when writing to a folder (or a filename ending in `.wpilogxz`), `WPILOGWriter` uses **WPILOGXZ**. This is a standard WPILOG fils compressed on the fly with XZ (LZMA2) compression (equivalent to `.wpilog.xz`):

- **Why use `.wpilogxz`?** Compressed logs are dramatically smaller on disk and much faster to download over the network or share with teammates, while still being natively supported by AdvantageScope and `WPILOGReader`.
- **Controlling compression:**
  - `.withXZCompressionPreset(int preset)` — Sets the XZ compression level from `0` (fastest, default) to `9` (smallest file, highest CPU usage). For almost all real-robot use cases, the default preset (`0`) provides the best balance of compression ratio and CPU overhead.
  - `.withNoCompression()` — Disables XZ compression and writes an uncompressed `.wpilog` file. This is recommended **during log replay** (where replay runs much faster than real-time and CPU speed matters more than disk space) or if you see receiver queue buildup on the real robot (see [Performance & Diagnostics](/workflows/performance-and-diagnostics)).

```java
// Default: WPILOGXZ compression (preset 0)
Logger.addDataReceiver(new WPILOGWriter());

// Uncompressed .wpilog (recommended for fast replay output)
Logger.addDataReceiver(new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim")).withNoCompression());
```

#### AdvantageScope Open Behavior {#advantagescope-open-behavior}

When running in simulation or replay, `WPILOGWriter` can automatically tell AdvantageScope to open the newly generated log file as soon as the run finishes. You can control this with `AdvantageScopeOpenBehavior`:

- **`AUTO`** _(default)_: Automatically open the log file in AdvantageScope when running in replay mode.
- **`ALWAYS`**: Always open the log file in AdvantageScope when running in simulation (both physics sim and replay).
- **`NEVER`**: Never automatically open the log file in AdvantageScope (useful for automated scripts or CI).

```java
Logger.addDataReceiver(
    new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim"))
        .withAdvantageScopeOpenBehavior(AdvantageScopeOpenBehavior.NEVER));
```

### `NT4Publisher` {#nt4publisher}

`NT4Publisher` publishes all AdvantageKit log fields live to NetworkTables under the `/AdvantageKit` table. This is intended for live telemetry viewing on the real robot or in physics simulation, especially when connecting with AdvantageScope in [**NetworkTables (AdvantageKit)**](https://docs.advantagescope.org/overview/live-sources/) mode.

```java
Logger.addDataReceiver(new NT4Publisher());
```

### `RLOGServer` {#rlogserver}

`RLOGServer` streams log data over a dedicated TCP socket (port `5800` by default) using AdvantageKit's custom RLOG protocol instead of NetworkTables:

```java
Logger.addDataReceiver(new RLOGServer());
```

`RLOGServer` exists as a lower-CPU alternative to `NT4Publisher` because it avoids NetworkTables' pub/sub overhead. On Systemcore, `NT4Publisher` is generally preferred.

## Built-In Replay Sources {#replay-sources}

### `WPILOGReader` {#wpilogreader}

`WPILOGReader` reads a recorded `.wpilog` or `.wpilogxz` file and feeds its inputs back into AdvantageKit cycle-by-cycle during log replay:

```java
String logPath = LogFileUtil.findReplayLog();
Logger.setReplaySource(new WPILOGReader(logPath));
```

When robot code throws an exception, AdvantageKit closes the log before exiting, so **replay includes the cycle that crashed**. If the log was never closed (for example, because the robot lost power), `WPILOGReader` skips the last cycle because it may be incomplete.

:::note
`WPILOGReader` always skips the last cycle of `.wpilog` files from version 27.0.0-beta-1 or earlier, because those files don't show whether the log was closed. This doesn't affect `.wpilogxz` files.
:::
