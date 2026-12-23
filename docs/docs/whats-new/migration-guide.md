---
sidebar_position: 2
---

# 🚚 Migration Guide {#migration-guide}

This guide covers the key AdvantageKit breaking changes when migrating from AdvantageKit 2026 (roboRIO) to AdvantageKit 2027 (Systemcore). For general WPILib 2027 migration details, refer to the [WPILib documentation](https://docs.wpilib.org).

## Code Changes {#code-changes}

<div className="narrow-col-1-sm">

| Topic                          | 2026                                                                                              | 2027                                                                                                                                                                                                       |
| :----------------------------- | :------------------------------------------------------------------------------------------------ | :--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Dashboard / Network Inputs** | `LoggedDashboardChooser`, `LoggedNetworkNumber`, `LoggedNetworkBoolean`, `LoggedNetworkString`    | Removed; use WPILib's built-in [Tunables API](/features/built-in-logging/tunables) (`Tunables`, `Selectable`, `Tunable*`, etc.) directly, or native OpModes / `OpModeChooser` in templates                 |
| **Power Distribution Logging** | Auto-enabled if using default CAN IDs; `LoggedPowerDistribution.getInstance(id, ModuleType.kRev)` | **Opt-in** (disabled by default unless explicitly configured); `Logger.enablePowerDistributionLogging(new PowerDistribution(CANPort.CAN_S0, id, ModuleType.REV))`                                          |
| **Units & Measures**           | `MutableMeasure` supported;<br />`Logger.recordOutput(key, measure)`                              | `MutableMeasure` support removed;<br />`Logger.recordOutputMeasure(key, measure)`                                                                                                                          |
| **URCL Registration**          | `Logger.registerURCL(...)`                                                                        | Removed; use [Vendor Log Capture](/features/built-in-logging/vendor-log-capture) instead                                                                                                                   |
| **Logger Timestamps**          | `Logger.getTimestamp()` returned **microseconds**                                                 | `Logger.getTimestamp()` returns **nanoseconds** (matching WPILib)                                                                                                                                          |
| **Loop Overrun Warnings**      | Printed for every cycle exceeding the loop period                                                 | Configurable via `setLoopOverrunWarningTimeout(...)`, defaults to 4× loop period                                                                                                                           |
| **Colors**                     | `Color` logged as Hex Triplet `String`                                                            | `Color` and `Color8Bit` logged as WPILib structs                                                                                                                                                           |
| **`WPILOGWriter` Setup**       | `new WPILOGWriter(path, openBehavior)` / `new WPILOGWriter(openBehavior)`                         | Fluent builder methods: `.withAdvantageScopeOpenBehavior(...)`, `.withNoCompression()`, `.withXZCompressionPreset(int)`; saves compressed [`.wpilogxz`](/features/log-receivers#wpilogxz) files by default |

AdvantageKit 2027 also requires several changes to `build.gradle`. See the [installation docs](/getting-started/installation) for details.

</div>

## Log Key Changes {#log-keys}

The structure of several built-in tables (e.g. `SystemStats`, `DriverStation`) has changed in 2027.

### Logger & Output Keys {#logger-output-keys}

<div className="narrow-col-1-sm">

| Topic                   | 2026                                              | 2027                                                                                                |
| :---------------------- | :------------------------------------------------ | :-------------------------------------------------------------------------------------------------- |
| **Dashboard Inputs**    | `NetworkInputs/<key>`                             | `TunableInputs/<path>` (via WPILib's [Tunables API](/features/built-in-logging/tunables))           |
| **Custom Alert Groups** | `RealOutputs/<GroupName>/{errors,warnings,infos}` | `RealOutputs/AlertGroups/<GroupName>/{errors,warnings,infos}` (default stays `RealOutputs/Alerts/`) |
| **Queued Cycles**       | `Logger/QueuedCycles`                             | `Logger/DataReceivers/QueuedCycles`                                                                 |

</div>

### `DriverStation` Keys {#driver-station-keys}

<div className="narrow-col-1-sm">

| Topic            | 2026                                             | 2027                                                   |
| :--------------- | :----------------------------------------------- | :----------------------------------------------------- |
| **Game Data**    | `DriverStation/GameSpecificMessage`              | `DriverStation/GameData`                               |
| **Robot Mode**   | `DriverStation/Autonomous`, `DriverStation/Test` | `DriverStation/RobotMode`                              |
| **Gamepad Flag** | `DriverStation/Joystick<n>/Xbox`                 | `DriverStation/Joystick<n>/IsGamepad`                  |
| **Buttons**      | `DriverStation/Joystick<n>/ButtonCount`          | `DriverStation/Joystick<n>/ButtonsAvailable` (bitmask) |
| **POVs**         | `DriverStation/Joystick<n>/POVs`                 | `DriverStation/Joystick<n>/POVValues`, `POVsAvailable` |
| **Axis Types**   | `DriverStation/Joystick<n>/AxisTypes`            | _(Removed)_                                            |

</div>

### `SystemStats` Keys {#system-stats-keys}

See [System Stats](/features/built-in-logging/system-stats) for full descriptions of every field, including all entries under `SystemStats/Network`.

<div className="narrow-col-1-sm">

| Topic                     | 2026                                                                                                                                         | 2027                                                                           |
| :------------------------ | :------------------------------------------------------------------------------------------------------------------------------------------- | :----------------------------------------------------------------------------- |
| **CAN Utilization**       | `SystemStats/CANBus/Utilization`                                                                                                             | `SystemStats/Network/CAN<n>/Utilization` (`CAN0`–`CAN4`)                       |
| **CAN Receive Errors**    | `SystemStats/CANBus/ReceiveErrorCount`                                                                                                       | `SystemStats/Network/CAN<n>/RX/Errors`                                         |
| **CAN Transmit Errors**   | `SystemStats/CANBus/TransmitErrorCount`                                                                                                      | `SystemStats/Network/CAN<n>/TX/Errors`                                         |
| **CAN TX Full / Dropped** | `SystemStats/CANBus/TxFullCount`                                                                                                             | `SystemStats/Network/CAN<n>/TX/Dropped`                                        |
| **CAN Bus Off**           | `SystemStats/CANBus/OffCount`                                                                                                                | `SystemStats/FaultCounts/CANBusDown`, `SystemStats/Network/CAN<n>/InterfaceUp` |
| **CPU Temperature**       | `SystemStats/CPUTempCelsius`                                                                                                                 | `SystemStats/CPU/Temperature`                                                  |
| **Brownout**              | `SystemStats/BrownedOut`                                                                                                                     | `SystemStats/Faults/Brownout`, `SystemStats/FaultCounts/Brownout`              |
| **System Watchdog**       | `SystemStats/SystemActive`                                                                                                                   | `SystemStats/WatchdogActive`                                                   |
| **Epoch Time Valid**      | `SystemStats/SystemTimeValid`                                                                                                                | `SystemStats/EpochTimeValid`                                                   |
| **Epoch Time**            | `SystemStats/EpochTimeMicros`                                                                                                                | `SystemStats/EpochTime`                                                        |
| **3.3 V Rail Current**    | `SystemStats/3v3Rail/Current`                                                                                                                | `SystemStats/3v3Current` (other 3.3 V / 5 V / 6 V rail keys removed)           |
| **Other roboRIO Fields**  | `SystemStats/FPGAVersion`, `FPGARevision`,`RSLState`, `SerialNumber`, `FPGAButton`, `BatteryCurrent`, `BrownoutVoltage`, `CommsDisableCount` | _(Removed)_                                                                    |

</div>
