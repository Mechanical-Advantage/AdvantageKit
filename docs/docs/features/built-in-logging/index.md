---
sidebar_position: 1
---

# Built-In Logging {#built-in-logging}

AdvantageKit automatically logs many important fields as inputs or outputs. No configuration is required to use these features.

:::info
Built-in input values are available during replay with guaranteed accuracy and can be freely accessed in user code without manual logging. **All other inputs must be logged using an [IO interface](../recording-inputs/io-interfaces.md).**
:::

## Inputs Available in Replay {#inputs}

### Timestamps {#timestamp}

AdvantageKit logs and replays the value of `RobotController.getTime()`, `Timer.getTimestamp()`, and `LoggedRobot.getLoopStartTime()`. See [Deterministic Timestamps](/theory/deterministic-timestamps) for more details on how timestamps work in AdvantageKit.

:::warning
The methods `RobotController.getMonotonicTime()` and `Timer.getMonotonicTimestamp()` return the real (non-deterministic) clock and should only be used inside IO implementations or for performance profiling.
:::

### Driver Station & Match State {#driver-station}

WPILib 2027 splits Driver Station functionality across several dedicated classes. All values accessed through the following classes are automatically logged and replayed under the `DriverStation` table:

- **`RobotState`** — Enabled/disabled state, current `RobotMode` (autonomous, teleop, test), emergency stop, DS/FMS attachment, and active OpMode.
- **`MatchState`** — Alliance station (`Alliance`), event name, match type (`MatchType`), match number, replay number, match time, and game-specific data (`GameData`).
- **WPILib HID classes** — `GenericHID`, `Joystick`, `Gamepad`, `HIDDevice`, and command-based controller wrappers (`CommandJoystick`, `CommandGamepad`, etc.), including buttons, axes, POVs, and touchpads.
- **`DriverStation`** — Driver Station helpers backed by the same logged state.

:::danger
Blocking wait methods such as `DriverStation.waitForDsConnection(...)` are not compatible with AdvantageKit.
:::

### OpModes {#opmodes}

When using [`LoggedOpModeRobot`](../robot-base-classes.md#loggedopmoderobot) (or `RobotState.getOpMode`), the selected OpMode is automatically logged and replayed so the exact same OpMode runs during replay.

WPILib identifies each OpMode by a numeric ID (`DriverStation/OpModeId`) computed by hashing the OpMode's **robot mode** (`Autonomous`, `Teleop`, or `Utility`) and **name**.

:::warning
Because OpMode replay matches by this hashed ID, **renaming an OpMode or changing its robot mode** between the real run and replay will change its hash and prevent it from being selected during replay. Changing an OpMode's description, group, or display colors does not affect its hash.
:::

### Tunables {#tunables}

Dashboard inputs and tuning values published via **WPILib's Tunables API** (`Tunables`, `TunableDouble`, `Selectable`, `PIDController`, etc.) are automatically logged and replayed under the `TunableInputs` table. See [Tunables](./tunables.md) for details.

## Built-In Outputs {#outputs}

### Alerts {#alerts}

The states of all Driver Station alerts are automatically logged as outputs and can be visualized in AdvantageScope. Alerts in the default group are stored under `RealOutputs/Alerts` (or `ReplayOutputs/Alerts`), while alerts in custom groups are stored under `AlertGroups` (e.g. `RealOutputs/AlertGroups/MyGroup`).

AdvantageKit also publishes its own diagnostic alerts under the `AdvantageKit` group: see [Performance & Diagnostics](/workflows/performance-and-diagnostics#driver-station-alerts) for details.

![Alerts screenshot](../img/alerts-1.png)

### Console {#console}

Console output (`System.out` and `System.err`) is automatically logged to `RealOutputs/Console` (or `ReplayOutputs/Console`) and can be viewed using AdvantageScope's [Console](https://docs.advantagescope.org/tab-reference/console) tab.

:::info
Output from native code is not included when running in simulation.
:::

![Console screenshot](../img/console-1.png)

### Radio Status {#radio-status}

Status data from the VH-109 radio is automatically logged every ~5 seconds under the `RadioStatus` table, including connection status, bandwidth usage, and link quality.

![Radio data](../img/radio-1.png)

### Power Distribution Data {#power-distribution-data}

Per-channel current, bus voltage, temperature, total current/power/energy, and faults can be automatically logged under the `PowerDistribution` table. Power distribution logging is **opt-in** and is not enabled unless explicitly configured.

:::warning
This feature uses WPILib's `PowerDistribution` API and is only supported on the **REV PDH** (`PowerDistribution.ModuleType.REV`) and the **original CTRE PDP** (`PowerDistribution.ModuleType.CTRE`). Other power distribution boards are not supported.
:::

To enable power distribution logging, pass a WPILib `PowerDistribution` instance to `Logger.enablePowerDistributionLogging(...)` in your `Robot` constructor before `Logger.start()`:

```java
// Example: REV PDH on CAN bus S0, CAN ID 1
PowerDistribution powerDistribution =
    new PowerDistribution(CANPort.CAN_S0, 1, PowerDistribution.ModuleType.REV);
Logger.enablePowerDistributionLogging(powerDistribution);

// Example: Original CTRE PDP on CAN bus S0, CAN ID 0
PowerDistribution powerDistribution =
    new PowerDistribution(CANPort.CAN_S0, 0, PowerDistribution.ModuleType.CTRE);
Logger.enablePowerDistributionLogging(powerDistribution);
```

Because your code owns the `PowerDistribution` instance, you can still use it directly (for example, to control the REV PDH switchable channel or clear sticky faults).

### More Built-In Logging {#more-built-in-logging}

- **[Tunables](./tunables.md)** — Automatic replay integration with WPILib's Tunables API (`Tunables`, `Selectable`, `PIDController`, etc.).
- **[System Stats](./system-stats.md)** — Detailed breakdown of all Systemcore health, fault, IMU, CAN, and network fields under `SystemStats`.
- **[Vendor Log Capture](./vendor-log-capture.md)** — Embedding vendor logs (such as Phoenix `.hoot` files) directly into AdvantageKit logs.
- **[Performance & Diagnostics](/workflows/performance-and-diagnostics)** — Loop cycle timing, garbage collection, receiver queue metrics, diagnostic alerts, and programmatic fault getters.
