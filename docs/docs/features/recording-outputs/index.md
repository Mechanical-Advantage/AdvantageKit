# 🔼 Output Logging {#output-logging}

Output data consists of any calculated values which could be recreated in the simulator, including...

- Odometry pose
- Motor voltages
- Pneumatics commands
- Status data for drivers
- Internal object state

The logging framework supports recording this output data on the real robot and during replay. Essential data like the odometry pose are recorded on the real robot for convenience; even if it can be recreated in a simulator, that's often not a viable option in the rush to fix a problem between matches. During replay, recording extra output data is the primary method of debugging the code - logging calls can be added anywhere as they don't interfere with the replayed control logic. Any loggable data type ([see here](/features/supported-types)) can be saved as an output like so:

```java
Logger.recordOutput("Flywheel/Setpoint", setpointSpeed);
Logger.recordOutput("Drive/Pose", odometryPose);
Logger.recordOutput("FeederState", FeederState.RUNNING);
```

:::info
This data is automatically saved to the `RealOutputs` or `ReplayOutputs` table, and it can be divided further into subtables using slashes (as seen above).
:::

## Structured Types {#structured-types}

Logging geometry objects like `Pose2d`, `Trajectory`, etc. is common in robot code. Many WPILib classes can be serialized to binary data using [structs](https://github.com/wpilibsuite/allwpilib/blob/main/wpiutil/doc/struct.adoc) or [protobufs](https://protobuf.dev). These objects can be logged as single values or arrays:

```java
// Pose2d
Pose2d poseA, poseB, poseC;
Logger.recordOutput("MyPose2d", poseA);
Logger.recordOutput("MyPose2dArray", poseA, poseB);
Logger.recordOutput("MyPose2dArray", new Pose2d[] { poseA, poseB });

// Pose3d
Pose3d poseA, poseB, poseC;
Logger.recordOutput("MyPose3d", poseA);
Logger.recordOutput("MyPose3dArray", poseA, poseB);
Logger.recordOutput("MyPose3dArray", new Pose3d[] { poseA, poseB });

// Trajectory
Trajectory trajectory;
Logger.recordOutput("MyTrajectory", trajectory);

// SwerveModuleState
SwerveModuleState stateA, stateB, stateC, stateD;
Logger.recordOutput("MySwerveModuleStates", stateA, stateB, stateC, stateD);
Logger.recordOutput("MySwerveModuleStates", new SwerveModuleState[] { stateA, stateB, stateC, stateD });
```

## Units {#units}

Double or float fields can be logged with unit metadata in multiple ways. This ensures that AdvantageScope will correctly [visualize unit data](https://docs.advantagescope.org/tab-reference/line-graph/units).

```java
// The unit can be specified as a string (stored as metadata)
Logger.recordOutput("MyDistance", 3.14, "meters");

// A unit object from the WPILib units library can be used in place of a string
Logger.recordOutput("MyDistance", 3.14, Meters);

// Measure values will also be saved with unit metadata
// (The raw value will use the user-specified unit, not the base unit)
Logger.recordOutputMeasure("MyDistance", Meters.of(3.14));

// This works too, but requires adding the unit to the field name
// (See the AdvantageScope docs linked above for details)
Logger.recordOutput("MyDistanceMeters", 3.14);
```

## Interaction with the WPILib Telemetry API {#telemetry-api}

WPILib 2027 introduces a new Telemetry API for publishing structured robot data to dashboards. AdvantageKit intentionally **does not directly integrate with the WPILib Telemetry API**, which aligns with our recommended philosophy for robot data flow:

- **Dashboard data** (displayed to drivers during a match — e.g., match readiness indicators, auto selector, simple status booleans) is distinct from **diagnostic data** (high-volume, detailed signals used by programmers to debug and replay code).
- The **WPILib Telemetry API** is a great choice for driver-facing dashboard data, while **AdvantageKit** (`Logger.recordOutput` and `@AutoLogOutput`) handles all diagnostic logging and replay outputs.

Keeping these two streams separate keeps your driver dashboard clean and focused while letting you log thousands of diagnostic fields in AdvantageKit.
