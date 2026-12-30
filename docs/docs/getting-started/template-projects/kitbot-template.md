---
sidebar_position: 1
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# 2026 KitBot Template {#2026-kitbot-template}

:::danger
The 2027 version of this template project is not yet available. It will be published as soon as the necessary vendor libraries are released.
:::

The 2026 KitBot template is designed for robots based on the 2026 [*FIRST*® KitBot](https://www.firstinspires.org/resource-library/frc/kitbot) as well as other differential drive (tank) robots. It includes a full differential drive subsystem, year-specific KitBot superstructure, and a simple autonomous routine. Some of the key features of the template include:

- On-controller feedback loops
- Physics simulation (with a [preconfigured GUI layout](./index.md#simulation-layout))
- Automated characterization routines
- Dashboard alerts for disconnected devices
- Command scheduler telemetry
- Pose estimator integration (not including vision)
- **Deterministic replay** with a **guarantee of accuracy**

By default, the template is configured for **Spark Max controllers and the Systemcore onboard IMU**, with included implementations for **Spark Flex, Talon FX, and Talon SRX** controllers along with the **Pigeon 2, Pigeon 3, NavX 3, and Boron Canandgyro**. Teams using a custom differential drive robot without the KitBot superstructure can simply remove the `superstructure` subsystem.

:::info
The AdvantageKit 2026 KitBot template is **open-source** and **fully customizable**:

- **No black boxes:** Users can view and adjust all layers of the drive and superstructure control stack.
- **Customizable:** IO implementations can be adjusted to support any hardware configuration (see the [customization](#customization) section).
- **Replayable:** Every aspect of the drive control logic, pose estimator, superstructure control, etc. can be replayed and logged in simulation using AdvantageKit's deterministic replay features with _guaranteed accuracy_.

:::

## Setup {#setup}

1. Download the 2026 KitBot template project from the [AdvantageKit release](https://github.com/Mechanical-Advantage/AdvantageKit/releases) on GitHub and open it in VSCode. Both a Commands v2 version (`AdvantageKit_KitBot2026Template.zip`) and a Commands v3 version (`AdvantageKit_KitBot2026Template_CommandsV3.zip`) are provided. See [Commands v2 vs. Commands v3](./index.md#commands-v2-vs-commands-v3) for guidance on choosing between them.

2. Click the WPILib icon in the VSCode toolbar and find the task `WPILib: Set Team Number`. Enter your team number and press enter.

3. If not already available, download and install [Git](https://git-scm.com/downloads).

4. Navigate to `src/main/java/first/robot/subsystems/drive/DriveConstants.java` in the AdvantageKit project.

5. Update the value of `motorReduction` based on the robot's gearing. This value represents a reduction and should generally be greater than one.

6. Update the value of `trackWidth` based on the distance between the left and right sets of wheels.

7. Update the value of `wheelRadiusMeters` to the theoretical radius of each wheel. This value can be further refined as described in the "Tuning" section below.

8. Update the value of `maxSpeedMetersPerSec` to the theoretical max speed of the robot. This value can be further refined as described in the "Tuning" section below.

9. By default, the project uses the Systemcore onboard IMU (`GyroIOSystemcore`). Verify that the `MountOrientation` in `GyroIOSystemcore.java` matches how the Systemcore is mounted on your robot. **If using an external gyro (Pigeon 2, Pigeon 3, NavX 3, or Canandgyro), set `gyroCanBus` and `gyroCanId` in `DriveConstants.java` and see the [customization](#customization) section below.**

10. Set `driveCanBus` and the left and right leader and follower CAN IDs to the correct CAN bus and CAN IDs of the drive motor controllers (as configured in the REV Hardware Client or Phoenix Tuner X).

11. In `src/main/java/first/robot/subsystems/superstructure/SuperstructureConstants.java`, update `canBus`, `feederCanId`, and `intakeLauncherCanId` to match your superstructure motor controllers (or remove the `superstructure` subsystem if you are using this template for a custom differential drive robot).

12. In the constructor of `RobotContainer`, switch the IO implementations instantiated for the drive and superstructure based on your chosen hardware. The default is `DriveIOSpark`, `GyroIOSystemcore`, and `SuperstructureIOSpark`.

13. Deploy the project to the robot and connect using AdvantageScope.

14. Check that there are no dashboard alerts or errors in the Driver Station console. If any errors appear, verify the CAN buses, CAN IDs, firmware versions, and configurations of all devices.

:::warning
The project is configured to save log files when running on a real robot. **A FAT32 formatted USB stick must be connected to one of the Systemcore USB ports to save log files.**
:::

15. Manually rotate each side of the drive and view the position in AdvantageScope (`/Drive/LeftPositionRad` and `/Drive/RightPositionRad`). Verify that the units visible in AdvantageScope (radians) match the physical motion of the wheels, and that positive motion corresponds to forward movement of the robot. If necessary, change the value of `motorReduction`, `leftInverted`, or `rightInverted`.

## Tuning {#tuning}

### Feedforward Characterization {#feedforward-characterization}

The project includes default [feedforward gains](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-feedforward.html#introduction-to-dc-motor-feedforward) for velocity control (`kS` and `kV`).

The project includes a simple feedforward routine that can be used to quickly measure the drive `kS` and `kV` values without requiring [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html):

1. Place the robot in an open space.

2. Select the "Drive Simple FF Characterization" auto routine.

3. Enable the robot in autonomous. The robot will slowly accelerate forward, similar to a SysId quasistatic test.

4. Disable the robot after at least ~5-10 seconds.

5. Check the console output for the measured `kS` and `kV` values, and copy them to the `realKs` and `realKv` constants in `DriveConstants.java`.

:::info
The feedforward model used in simulation can be characterized using the same method. **Simulation gains are stored in the `simKs` and `simKv` constants.**
:::

Users who wish to characterize acceleration gains (`kA`) can choose to use the full [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html) application. The project includes auto routines for each of the four required SysId tests. The AdvantageKit log file can be exported for use in SysId as described [here](/features/sysid-compatibility).

### Wheel Radius Characterization {#wheel-radius-characterization}

The effective wheel radius of a robot tends to change over time as wheels are worn down, swapped, or compress into the carpet. This can have significant impacts on odometry accuracy. We recommend regularly recharacterizing wheel radius to combat these issues.

We recommend the following process to measure wheel radius:

1. Place the robot on carpet. Characterizing on a hard floor may produce errors in the measurement, as the robot's effective wheel radius is affected by carpet compression.

2. Using AdvantageScope, record the values of `/Drive/LeftPositionRad` and `/Drive/RightPositionRad`.

3. Manually push the robot directly forward as far as possible (at least 10 feet).

4. Using a tape measure, record the linear distance traveled by the robot.

5. Record the new values of `/Drive/LeftPositionRad` and `/Drive/RightPositionRad`.

6. The wheel radius is equal to `linear distance / wheel delta in radians`. The units of radius will match the units of the linear measurement.

### Velocity PID Tuning {#velocity-pid-tuning}

The project includes default gains for the velocity PID controller, which can be found in the "Velocity PID configuration" section of `DriveConstants.java`. These gains should be tuned for each robot.

:::tip
More information about PID tuning can be found in the [WPILib documentation](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-pid.html#introduction-to-pid).
:::

We recommend using AdvantageScope to plot the measured and setpoint values while tuning. Measured values are published to the `/Drive/LeftVelocityRadPerSec` and `/Drive/RightVelocityRadPerSec` fields and setpoint values are published to the `/RealOutputs/Drive/LeftSetpointRadPerSec` and `/RealOutputs/Drive/RightSetpointRadPerSec` fields.

:::info
The PID gains used in simulation can be tuned using the same method. **Simulation gains are stored separately from "real" gains in `DriveConstants.java`.**
:::

### Max Speed Measurement {#max-speed-measurement}

The effective maximum speed of a robot is typically slightly less than the theoretical max speed based on motor free speed and gearing. To ensure that the robot remains controllable at high speeds, we recommend measuring the effective maximum speed of the robot.

1. Set `maxSpeedMetersPerSec` in `DriveConstants.java` to the theoretical max speed of the robot based on motor free speed and gearing.

2. Place the robot in an open space.

3. Plot the measured robot speed in AdvantageScope using the `/RealOutputs/Drive/LeftVelocityMetersPerSec` and `/RealOutputs/Drive/RightVelocityMetersPerSec` fields.

4. In teleop, drive forward at full speed until the robot's velocity is no longer increasing.

5. Record the maximum velocity achieved and update the value of `maxSpeedMetersPerSec`.

### PathPlanner Configuration {#pathplanner-configuration}

The project includes a built-in configuration for [PathPlanner](https://pathplanner.dev), located in the constructor of `Drive.java`. You may wish to manually adjust the robot mass, MOI, and wheel coefficient as configured at the bottom of `DriveConstants.java`.

## Customization {#customization}

### Custom Gyro Implementations {#custom-gyro-implementations}

The project defaults to the Systemcore onboard IMU (`GyroIOSystemcore`), and includes ready-to-use implementations for the Pigeon 2 (`GyroIOPigeon2`), Pigeon 3 (`GyroIOPigeon3`), NavX 3 (`GyroIONavX`), and Boron Canandgyro (`GyroIORedux`). It can also be integrated with any other gyro.

To change the gyro implementation, switch `new GyroIOSystemcore()` in the `RobotContainer` constructor to another implementation (such as `new GyroIOPigeon2()`, `new GyroIOPigeon3()`, `new GyroIONavX()`, or `new GyroIORedux()`) and update `gyroCanBus` and `gyroCanId` in `DriveConstants.java`. See the page on [IO interfaces](/features/recording-inputs/io-interfaces) for more details on how hardware abstraction works.

### Custom Motor Implementations {#custom-motor-implementations}

The implementations of `DriveIO` and `SuperstructureIO` can be freely customized to support alternative hardware configurations, including brushed motors or robots without encoders. For example, `DriveIOSpark` can be customized for brushed motors by changing `MotorType.kBrushless` to `MotorType.kBrushed` and configuring the encoder counts per revolution by calling `config.encoder.countsPerRevolution(...)`. Spark Flex controllers can be used by replacing `SparkMax` and `SparkMaxConfig` with `SparkFlex` and `SparkFlexConfig`.

### Vision Integration {#vision-integration}

The `Drive` subsystem uses WPILib's [`DifferentialDrivePoseEstimator`](https://github.wpilib.org/allwpilib/docs/release/java/wpilib.math/org/wpilib/math/estimator/DifferentialDrivePoseEstimator.html) class for odometry updates. The subsystem exposes the `addVisionMeasurement` method to enable vision systems to publish samples.

:::tip
This project is compatible with AdvantageKit's [vision template project](./vision-template.md), which provides a starting point for implementing a pose estimation algorithm based on Limelight or PhotonVision.
:::

### Higher Loop Cycle Rates {#higher-loop-cycle-rates}

To run the main robot loop faster than the default 50 Hz (`0.02` s), update `Constants.loopPeriodSecs`, adjust the loop overrun warning timeout if needed, and verify your cycle times on Systemcore. See [Robot Base Classes](/features/robot-base-classes) and [Performance & Diagnostics](/workflows/performance-and-diagnostics).

### Using `LoggedOpModeRobot` {#using-loggedopmoderobot}

By default, this template extends `LoggedRobot` and uses `OpModeChooser` to publish autonomous routines directly to the Driver Station. If you prefer organizing your robot code into separate `OpMode` classes using [`LoggedOpModeRobot`](/features/robot-base-classes#loggedopmoderobot), you must also remove `OpModeChooser` (which registers directly with `RobotState` and conflicts with `LoggedOpModeRobot`) and remove the `LoggedRobot`-only lifecycle overrides.

To switch this template to `LoggedOpModeRobot`:

1. Delete `util/OpModeChooser.java`.

2. Update `Robot.java`:
   - Change the superclass from `LoggedRobot` to `LoggedOpModeRobot`:

   ```java
   public class Robot extends LoggedOpModeRobot { // Was: LoggedRobot
   ```

   - Remove the `autonomousCommand` field and the `LoggedRobot`-only mode overrides (`autonomousStart()`, `autonomousPeriodic()`, `teleopStart()`, `teleopPeriodic()`, `utilityStart()`, and `utilityPeriodic()`). Keep `robotPeriodic()`, `disabledStart()`, `disabledPeriodic()`, `simulationStart()`, and `simulationPeriodic()`.
   - Optionally register a stop listener in the `Robot()` constructor to cancel running commands whenever an OpMode ends:

   <Tabs groupId="commands">
   <TabItem value="v2" label="Commands v2" default>

   ```java
   addOpModeStopListener((name, opMode) -> CommandScheduler.getInstance().cancelAll());
   ```

   </TabItem>
   <TabItem value="v3" label="Commands v3">

   ```java
   addOpModeStopListener((name, opMode) -> Scheduler.getDefault().cancelAll());
   ```

   </TabItem>
   </Tabs>
   - Expose `robotContainer` via a getter (or move your subsystems onto `Robot`) so your `OpMode` classes can access them through a `public MyOpMode(Robot robot)` constructor.

3. Update `RobotContainer.java`:
   - Remove the `autoChooser` field, its setup in the constructor, and `getAutonomousCommand()`.
   - Move any autonomous, characterization, or SysId routines you want to keep into your own `OpMode` classes.
   - Move any teleop button bindings or default commands into one or more `OpMode` classes.

4. Create your `OpMode` classes, as described in the [WPILib docs](https://docs.wpilib.org/en/stable/docs/software/basic-programming/opmodes.html).
