---
sidebar_position: 3
---

# System Stats {#system-stats}

AdvantageKit automatically records detailed hardware, operating system, IMU, CAN bus, and network diagnostics from Systemcore under the `SystemStats` table. This page documents each group of fields and how to interpret them when diagnosing robot issues.

## Core & Power {#core-and-power}

<div className="narrow-col-1">

| Key                 | Description & Interpretation                                                                                                                                                     |
| :------------------ | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `BatteryVoltage`    | Main input voltage measured by Systemcore (volts).                                                                                                                               |
| `3v3Current`        | Current drawn from Systemcore's regulated 3.3 V user rail (amps).                                                                                                                |
| `SystemActive`      | Whether Systemcore's hardware outputs are currently enabled (true when the robot is enabled, not e-stopped, not browned out, and the safety watchdog is active).                 |
| `TeamNumber`        | Configured team number on Systemcore.                                                                                                                                            |
| `SerialNumber`      | Hardware serial number of the Systemcore (empty in simulation).                                                                                                                  |
| `RuntimeType`       | HAL runtime environment (`"Systemcore"` or `"Simulation"`).                                                                                                                      |
| `CommsDisableCount` | Cumulative number of times outputs were disabled due to Driver Station communication loss (persists across robot program restarts).                                              |
| `EpochTime`         | Wall-clock Unix timestamp reported by Systemcore (microseconds).                                                                                                                 |
| `EpochTimeValid`    | Whether `EpochTime` has been synchronized to a valid date/time (e.g., from the Driver Station). `WPILOGWriter` waits for valid time before renaming logs with a date/time stamp. |

</div>

:::tip
**What about uptime?** Uptime is not logged as a separate field under `SystemStats` because AdvantageKit timestamps on Systemcore (and in simulation) already use boot time as `0s`. In AdvantageScope, switching to **"Original" timestamps** shows time directly since Systemcore boot — see [AdvantageScope: Timestamps](https://docs.advantagescope.org/more-features/timestamps) for details.
:::

## Hardware Faults & Fault Counts {#faults}

Systemcore reports both active boolean fault flags (`SystemStats/Faults/*`) and cumulative occurrence counters since boot (`SystemStats/FaultCounts/*`) for the following subsystems:

<div className="narrow-col-1">

| Subkey          | Meaning                                                                          |
| :-------------- | :------------------------------------------------------------------------------- |
| `Brownout`      | Input voltage dropped below Systemcore's brownout threshold.                     |
| `CANBusDown`    | One or more CAN interfaces went down.                                            |
| `CANBusUnavail` | A CAN bus interface was unavailable.                                             |
| `Display`       | Fault on Systemcore's onboard status display.                                    |
| `IMU`           | Fault reading from Systemcore's onboard IMU.                                     |
| `IO`            | Fault in Systemcore's onboard IO subsystem (DIO/PWM/analog/etc.).                |
| `RSL`                | Fault driving the Robot Signal Light output.                                                                                     |
| `USB`                | Fault on Systemcore's USB controller or power (e.g., overcurrent on a USB port).                                                 |
| `Undervoltage`       | Systemcore SoC is currently experiencing undervoltage (`Faults/` only).                                                          |
| `UndervoltageSticky` | Systemcore SoC has experienced undervoltage at any point since boot (`Faults/` only).                                            |
| `eMMC`               | Fault reported by Systemcore's internal eMMC flash storage (`Faults/` only).                                                     |

</div>

Use `Faults/*` to see _when_ a fault was actively occurring during a match, and `FaultCounts/*` to verify whether any transient faults occurred even briefly.

## Compute Resources {#compute-resources}

<div className="narrow-col-1">

| Key                   | Description & Interpretation                                                                                                             |
| :-------------------- | :--------------------------------------------------------------------------------------------------------------------------------------- |
| `CPU/Utilization`     | Overall Systemcore CPU utilization across cores (percent). Sustained values near 100% can cause loop overruns or receiver queue buildup. |
| `CPU/Temperature`     | Systemcore processor temperature (°C).                                                                                                   |
| `Memory/Usage`        | RAM currently in use (MB).                                                                                                               |
| `Memory/Total`        | Total available RAM on Systemcore (MB).                                                                                                  |
| `Memory/Utilization`  | Percentage of total RAM currently used.                                                                                                  |
| `Storage/Usage`                 | Internal Systemcore storage currently used (MB). Watch this if writing vendor logs or local files to `/home/systemcore/logs/`.                                       |
| `Storage/Total`                 | Total internal storage capacity (MB).                                                                                                                                |
| `Storage/Utilization`           | Percentage of internal storage used.                                                                                                                                 |
| `Storage/eMMC/Status`           | Overall eMMC flash health status reported by Systemcore (e.g., `"good"`).                                                                                            |
| `Storage/eMMC/WearTypeA`        | Estimated write endurance used for the eMMC type A (boot / SLC) area (JEDEC band: `"0-10%"` through `"90-100%"`, `">100%"`, or `"Unknown"`).                        |
| `Storage/eMMC/WearTypeB`        | Estimated write endurance used for the eMMC type B (main storage) area (JEDEC band: `"0-10%"` through `"90-100%"`, `">100%"`, or `"Unknown"`).                      |
| `Storage/eMMC/SpareBlockHealth` | Reserved spare-block health (JEDEC pre-EOL status): `"Normal"` (`< 80%` used), `"Warning"` (`80%` used), `"Urgent"` (`90%` used), or `"Unknown"`.                    |

</div>

## Software Versions {#versions}

Logged once and retained in the log so you can always verify the exact software stack that produced a match log:

<div className="narrow-col-1">

| Key                     | Description                                                  |
| :---------------------- | :----------------------------------------------------------- |
| `Versions/OS/Version`   | Systemcore OS image version string.                          |
| `Versions/OS/Hash`      | Git/build hash of the Systemcore OS image.                   |
| `Versions/OS/Slot`      | Active A/B boot slot on Systemcore.                          |
| `Versions/WPILib`       | WPILib version string compiled into the robot program.       |
| `Versions/AdvantageKit` | AdvantageKit version string compiled into the robot program. |

</div>

## Onboard IMU {#imu}

Systemcore's built-in IMU data is logged automatically under `SystemStats/IMU/`:

<div className="narrow-col-1">

| Key                                               | Description & Interpretation                                                                                                           |
| :------------------------------------------------ | :------------------------------------------------------------------------------------------------------------------------------------- |
| `IMU/AccelRaw/{X,Y,Z}`                            | Raw linear acceleration vector from the accelerometer (m/s²).                                                                          |
| `IMU/GyroRates/{X,Y,Z}`                           | Angular velocity vector around each axis (rad/s).                                                                                      |
| `IMU/Gyro3d`                                      | Full 3D orientation (`Rotation3d`) from the onboard IMU.                                                                               |
| `IMU/GyroEuler/{Flat,Landscape,Portrait}/{X,Y,Z}` | Roll/pitch/yaw Euler angles (radians) computed for each standard Systemcore mounting orientation (`Flat`, `Landscape`, or `Portrait`). |
| `IMU/GyroYaw/{Flat,Landscape,Portrait}`           | Single-axis yaw heading (`Rotation2d`) for each mounting orientation.                                                                  |

</div>

:::info
These fields are recorded as **outputs** for diagnostics. If your robot code uses Systemcore's onboard IMU for odometry or control, read it through an [IO interface](../recording-inputs/io-interfaces.md) (see `GyroIOSystemcore` in the [template projects](/getting-started/template-projects)) so that it is properly replayed.
:::

## Network & CAN Buses (`SystemStats/Network`) {#network}

All network interfaces and CAN buses on Systemcore are grouped under `SystemStats/Network/`:

- **`Network/Ethernet`** — Wired Ethernet link (typically connected to the VH-109 robot radio).
- **`Network/WiFi`** — Onboard Wi-Fi interface (when active).
- **`Network/USBTether`** — USB-C tether connection to a laptop.
- **`Network/CAN0` through `Network/CAN4`** — Systemcore's 5 onboard CAN buses.

### Traffic Metrics (`RX` and `TX`) {#network-rx-tx}

Every interface under `Network/` (both IP interfaces and `CAN0`–`CAN4`) includes two subtables — **`RX`** (received by Systemcore) and **`TX`** (transmitted by Systemcore) — with the following fields:

<div className="narrow-col-1">

| Key         | Description & Interpretation                                                                                                                                                                               |
| :---------- | :--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Bandwidth` | Current throughput in this direction (Mbps). Useful for checking whether camera streams or NetworkTables traffic are approaching FMS bandwidth limits on `Ethernet`.                                       |
| `Kilobytes` | Cumulative data transferred since boot (KB).                                                                                                                                                               |
| `Packets`   | Cumulative packet/frame count since boot.                                                                                                                                                                  |
| `Errors`    | Cumulative transmit or receive errors since boot. Rising error counts on `CAN*` strongly indicate wiring, loose connectors, or termination issues; on `Ethernet` they indicate bad cables or switch ports. |
| `Dropped`   | Cumulative packets/frames dropped due to full buffers or driver congestion.                                                                                                                                |

</div>

### CAN Bus Status Fields (`Network/CAN0`–`CAN4`) {#can-bus-status}

In addition to `RX` and `TX`, each `Network/CAN<n>` subtable records CAN-specific status fields:

<div className="narrow-col-1">

| Key            | Description & Interpretation                                                                                                                                            |
| :------------- | :---------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Utilization`  | Estimated bus load (percent). High utilization (>70–80%) risks delayed status frames and dropped control commands.                                                      |
| `Framerate`    | Current CAN frame rate (frames per second) on this bus.                                                                                                                 |
| `MaxBandwidth` | Configured maximum bus bitrate (Mbps — e.g., 1 Mbps for CAN 2.0, higher for CAN FD).                                                                                    |
| `FD`           | Whether the bus is operating in CAN FD mode (`true`) or standard CAN 2.0 (`false`).                                                                                     |
| `Available`    | Whether this CAN hardware interface is available to the system.                                                                                                         |
| `InterfaceUp`  | Whether the CAN interface is currently up and active (`false` if the bus went bus-off or was brought down). Buses are expected to go down briefly when switching modes. |
| `Mode`         | Configured CAN bus mode (`"Classic"`, `"FD_5M"`, `"Other"`, or `"Unknown"`).                                                                                            |
| `Owner`        | Name of the device or vendor library currently owning the bus (empty string if unowned).                                                                                |

</div>

## NetworkTables Clients (`SystemStats/NTClients`) {#nt-clients}

AdvantageKit logs each connected NetworkTables client under `SystemStats/NTClients/<RemoteID>/`:

<div className="narrow-col-1">

| Key               | Description                                                                   |
| :---------------- | :---------------------------------------------------------------------------- |
| `Connected`       | `true` while the client is connected, updated to `false` when it disconnects. |
| `IPAddress`       | Client's IP address.                                                          |
| `RemotePort`      | Client's TCP port number.                                                     |
| `ProtocolVersion` | NetworkTables protocol version used by the client.                            |

</div>

This makes it easy to confirm whether a driver dashboard, coprocessor (Limelight/PhotonVision), or AdvantageScope session disconnected mid-match.
