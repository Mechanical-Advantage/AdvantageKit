---
sidebar_position: 3.5
---

# ⚡ WPILOG Efficiency {#wpilog-efficiency}

A common concern for teams adopting AdvantageKit is log size: _"If AdvantageKit records thousands of fields every loop cycle, won't the log files become unmanageable?"_ AdvantageKit avoids the usual tradeoff between **file size** and **fidelity** through two complementary layers: **semantic compression** built into its synchronized loop architecture, and **WPILOGXZ** file compression.

## Semantic Compression via Loop-Cycle Synchronization {#semantic-compression}

In WPILOG and NetworkTables, every written record includes its own timestamp, and standard tools like NetworkTables and `DataLog` omit consecutive duplicate values by default to save space. With unsynchronized logging, however, records from different fields still carry slightly different timestamps within a loop, and there is no canonical record of when each loop cycle ran.

AdvantageKit turns its **synchronized loop cycles** into an advantage for both accuracy and storage efficiency:

1. **Canonical cycle timestamps:** Every loop cycle writes a `/Timestamp` record marking the start of that cycle, and every field updated during that cycle shares that exact timestamp.
2. **Change-only recording:** `WPILOGWriter` compares each field against the previous cycle and only writes a new record when the value actually changes. Static or slowly changing fields (booleans, states, setpoints, alerts, system metadata) take up zero extra space on subsequent cycles.
3. **Complete cycle reconstruction:** Because `/Timestamp` captures the exact set of loop cycles, **AdvantageScope** (and `WPILOGReader` during replay) automatically expands the change records across every cycle — reconstructing the complete, synchronized state of every field at every loop iteration.

This semantic compression is one reason AdvantageKit pairs especially well with **AdvantageScope**: generic WPILOG viewers only display the raw change events, whereas AdvantageScope automatically expands them into a complete cycle-by-cycle view of the robot's state.

### Example {#example}

Consider a robot logging three fields (`Setpoint`, `Position`, and `Active`) over four 20 ms loop cycles. Only `Position` changes every cycle, while `Setpoint` stays constant and `Active` toggles once:

**Stored in the WPILOG file** (only `/Timestamp` and changed values are written):

<div className="narrow-col-1-sm">

| Cycle Timestamp | Records Written to Disk                                                    |
| :-------------- | :------------------------------------------------------------------------- |
| `0.00 s`        | `/Timestamp = 0.00`, `Setpoint = 1.5`, `Position = 0.20`, `Active = false` |
| `0.02 s`        | `/Timestamp = 0.02`, `Position = 0.35`                                     |
| `0.04 s`        | `/Timestamp = 0.04`, `Position = 0.52`, `Active = true`                    |
| `0.06 s`        | `/Timestamp = 0.06`, `Position = 0.70`                                     |

</div>

**Reconstructed in AdvantageScope** (expanded using the known `/Timestamp` cycles):

| Cycle Timestamp | `Setpoint` | `Position` | `Active` |
| :-------------- | :--------- | :--------- | :------- |
| `0.00 s`        | `1.5`      | `0.20`     | `false`  |
| `0.02 s`        | `1.5`      | `0.35`     | `false`  |
| `0.04 s`        | `1.5`      | `0.52`     | `true`   |
| `0.06 s`        | `1.5`      | `0.70`     | `true`   |

Even though `Setpoint` was only written once and `Active` only twice, AdvantageScope presents a complete, aligned value for every field on every cycle — scaling effortlessly to thousands of fields without duplicating unchanged data.

## WPILOGXZ Compression {#wpilogxz-layer}

Starting in 2027, `WPILOGWriter` also defaults to **WPILOGXZ** (`.wpilogxz`), streaming the WPILOG data through XZ (LZMA2) compression on the background receiver thread:

- Structured binary telemetry, smoothly changing numeric signals, and repeated text (console output, alerts) compress well under LZMA2, often shrinking files several times over compared to uncompressed `.wpilog` files.
- Running at preset `0` (fast LZMA2) keeps CPU overhead low on Systemcore without affecting the main robot loop.
- Both **AdvantageScope** and `WPILOGReader` open `.wpilogxz` files directly with no manual decompression step.

See [Log Receivers & Data Sources: WPILOGXZ](/features/log-receivers#wpilogxz) for configuration options, or [Performance & Diagnostics](/workflows/performance-and-diagnostics#diagnosing-io) if you wish to adjust or disable compression.
