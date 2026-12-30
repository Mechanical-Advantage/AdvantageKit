---
sidebar_position: 2
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Spark Swerve Template {#spark-swerve-template}

:::danger
The 2027 version of this template project is not yet available. It will be published as soon as the necessary vendor libraries are released.
:::

AdvantageKit includes two swerve project templates with built-in support for advanced features:

- [High-frequency odometry](/theory/high-frequency-odometry.md)
- On-controller feedback loops
- Physics simulation (with a [preconfigured GUI layout](./index.md#simulation-layout))
- Automated characterization routines
- Dashboard alerts for disconnected devices
- Command scheduler telemetry
- Pose estimator integration
- Step-by-step setup and tuning instructions with a prebuilt AdvantageScope layout
- **Deterministic replay** with a **guarantee of accuracy**

By default, the Spark version of the swerve template is configured for robots with **MAXSwerve modules, four NEO Vortex drive motors, four NEO 550 turn motors, four duty cycle absolute encoders, and the Systemcore onboard IMU** (with included implementations for a Pigeon 2, Pigeon 3, NavX 3, or Canandgyro). See the [TalonFX(S) Swerve Template](talonfx-swerve-template.md) for swerve robots using Talon FX.

:::info
The AdvantageKit swerve templates are **open-source** and **fully customizable**:

- **No black boxes:** Users can view and adjust all layers of the swerve control stack.
- **Customizable:** IO implementations can be adjusted to support any hardware configuration (see the [customization](#customization) section).
- **Replayable:** Every aspect of the swerve control logic, pose estimator, etc. can be replayed and logged in simulation using AdvantageKit's deterministic replay features with _guaranteed accuracy_.

:::

## Setup {#setup}

:::tip
The swerve project folder includes a predefined AdvantageScope layout with tabs for each setup and tuning step described below. To open it, click `File` > `Import Layout...` in the tab bar of AdvantageScope and select the file `AdvantageScope Swerve Calibration.json` in the swerve project folder.
:::

1. Download the Spark swerve template project from the [AdvantageKit release](https://github.com/Mechanical-Advantage/AdvantageKit/releases) on GitHub and open it in VSCode. Both a Commands v2 version (`AdvantageKit_SparkSwerveTemplate.zip`) and a Commands v3 version (`AdvantageKit_SparkSwerveTemplate_CommandsV3.zip`) are provided. See [Commands v2 vs. Commands v3](./index.md#commands-v2-vs-commands-v3) for guidance on choosing between them.

2. Click the WPILib icon in the VSCode toolbar and find the task `WPILib: Set Team Number`. Enter your team number and press enter.

3. If not already available, download and install [Git](https://git-scm.com/downloads).

4. Navigate to `src/main/java/first/robot/subsystems/drive/DriveConstants.java` in the AdvantageKit project.

5. Update the values of `driveMotorReduction`, `turnMotorReduction`, and `turnEncoderReduction` based on the robot's module type and configuration. This information can typically be found on the product page for the swerve module. These values represent reductions and should generally be greater than or equal to one (`turnEncoderReduction` is `1.0` for a 1:1 absolute encoder).

6. Update the values of `trackWidth` and `wheelBase` based on the distance between the left-right and front-back modules (respectively).

7. Update the value of `wheelRadiusMeters` to the theoretical radius of each wheel. This value can be further refined as described in the "Tuning" section below.

8. Update the value of `maxSpeedMetersPerSec` to the theoretical max speed of the robot. This value can be further refined as described in the "Tuning" section below.

9. By default, the project uses the Systemcore onboard IMU (`GyroIOSystemcore`). Verify that the `MountOrientation` in `GyroIOSystemcore.java` matches how the Systemcore is mounted on your robot. **If using an external gyro (Pigeon 2, Pigeon 3, NavX 3, or Canandgyro), set `gyroCanBus` and `gyroCanId` in `DriveConstants.java` and see the [customization](#customization) section below.**

10. For each module, set the values of `...CanBus`, `...DriveCanId`, and `...TurnCanId` to the correct CAN bus and CAN IDs of the drive Spark Flex and turn Spark Max (as configured in the REV Hardware Client).

11. For each module, set the value of `...ZeroRotation` to `new Rotation2d(0.0)`.

12. Deploy the project to the robot and connect using AdvantageScope.

13. Check that there are no dashboard alerts or errors in the Driver Station console. If any errors appear, verify the CAN buses, CAN IDs, firmware versions, and configurations of all devices.

:::warning
The project is configured to save log files when running on a real robot. **A FAT32 formatted USB stick must be connected to one of the Systemcore USB ports to save log files.**
:::

14. Manually rotate the turning position of each module such that the position in AdvantageScope (`/Drive/Module.../TurnPosition`) is **increasing**. The module should be rotating **counter-clockwise** as viewed from above the robot. Verify that the units visible in AdvantageScope (radians) match the physical motion of the module. If necessary, change the value of `turnEncoderInverted` or `turnEncoderReduction` (and ensure `turnInverted` matches the motor direction).

15. Manually rotate each drive wheel and view the position in AdvantageScope (`/Drive/Module.../DrivePositionRad`). Verify that the units visible in AdvantageScope (radians) match the physical motion of the module. If necessary, change the value of `driveMotorReduction`.

16. Manually rotate each module to align it directly forward. **Verify using AdvantageScope that the drive position _increases_ when the wheel rotates such that the robot would be propelled forward.** We recommend pressing a straight object such as aluminum tubing against the pairs of left and right modules to ensure accurate alignment.

17. Record the value of `/Drive/Module.../TurnPosition` for each aligned module. Update the value of `...ZeroRotation` for each module to `new Rotation2d(<insert value>)`.

## Tuning {#tuning}

### Feedforward Characterization {#feedforward-characterization}

The project includes default [feedforward gains](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-feedforward.html#introduction-to-dc-motor-feedforward) for velocity control of the drive motors (`kS` and `kV`).

The project includes a simple feedforward routine that can be used to quickly measure the drive `kS` and `kV` values without requiring [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html):

1. Tune turning PID gains as described [here](#driveturn-pid-tuning).

2. Place the robot in an open space.

3. Select the "Drive Simple FF Characterization" auto routine.

4. Enable the robot in autonomous. The robot will slowly accelerate forward, similar to a SysId quasistatic test.

5. Disable the robot after at least ~5-10 seconds.

6. Check the console output for the measured `kS` and `kV` values, and copy them to the `driveKs` and `driveKv` constants in `DriveConstants.java`.

:::info
The feedforward model used in simulation can be characterized using the same method. **Simulation gains are stored in the `driveSimKs` and `driveSimKv` constants.**
:::

Users who wish to characterize acceleration gains (`kA`) can choose to use the full [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html) application. The project includes auto routines for each of the four required SysId tests. The AdvantageKit log file can be exported for use in SysId as described [here](/features/sysid-compatibility).

:::tip
The built-in SysId routines can be easily adapted to characterize the turn motor feedforward or the angular motion of the robot (for example, to estimate the robot's [moment of inertia](https://sleipnirgroup.github.io/Choreo/usage/estimating-moi/)). The code below shows how the `runCharacterization` method can be adapted for these use cases.

```java
/** Characterize turn motor feedforward. */
public void runCharacterization(double output) {
    io.setDriveOpenLoop(0.0);
    io.setTurnOpenLoop(output);
}

/** Characterize robot angular motion. */
public void runCharacterization(double output) {
    io.setDriveOpenLoop(output);
    io.setTurnPosition(
        Rotation2d.fromDegrees(
            switch (index) {
              case 0 -> 135.0;
              case 1 -> 45.0;
              case 2 -> -135.0;
              case 3 -> -45.0;
              default -> 0.0;
            }));
}
```

:::

### Wheel Radius Characterization {#wheel-radius-characterization}

The effective wheel radius of a robot tends to change over time as wheels are worn down, swapped, or compress into the carpet. This can have significant impacts on odometry accuracy. We recommend regularly recharacterizing wheel radius to combat these issues.

The project includes an automated wheel radius characterization routine, which only requires enough space for the robot to rotate in place.

1. Place the robot on carpet. Characterizing on a hard floor may produce errors in the measurement, as the robot's effective wheel radius is affected by carpet compression.

2. Select the "Drive Wheel Radius Characterization" auto routine.

3. Enable the robot in autonomous. The robot will slowly rotate in place.

4. Disable the robot after at least one full rotation.

5. Check the console output for the measured wheel radius, and copy the value to `wheelRadiusMeters` in `DriveConstants.java`.

### Drive/Turn PID Tuning {#driveturn-pid-tuning}

The project includes default gains for the drive velocity PID controllers and turn position PID controllers, which can be found in the "Drive PID configuration" and "Turn PID configuration" sections of `DriveConstants.java`. These gains should be tuned for each robot.

:::tip
More information about PID tuning can be found in the [WPILib documentation](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-pid.html#introduction-to-pid).
:::

We recommend using AdvantageScope to plot the measured and setpoint values while tuning. Measured values are published to the `/RealOutputs/SwerveModuleVelocities/Measured` field and setpoint values are published to the `/RealOutputs/SwerveModuleVelocities/SetpointsOptimized` field.

:::info
The PID gains used in simulation can be tuned using the same method. **Simulation gains are stored separately from "real" gains in `DriveConstants.java`.**
:::

### Max Speed Measurement {#max-speed-measurement}

The effective maximum speed of a robot is typically slightly less than the theoretical max speed based on motor free speed and gearing. To ensure that the robot remains controllable at high speeds, we recommend measuring the effective maximum speed of the robot.

1. Set `maxSpeedMetersPerSec` in `DriveConstants.java` to the theoretical max speed of the robot based on motor free speed and gearing. This value can typically be found on the product page for your chosen swerve modules.

2. Place the robot in an open space.

3. Plot the measured robot speed in AdvantageScope using the `/RealOutputs/SwerveChassisVelocities/Measured` field.

4. In teleop, drive forwards at full speed until the robot velocity is no longer increasing.

5. Record the maximum velocity achieved and update the value of `maxSpeedMetersPerSec`.

### Slip Current Measurement {#slip-current-measurement}

The value of `driveMotorCurrentLimit` can be tuned to avoid slipping the wheels.

1. Place the robot against the solid wall.

2. Using AdvantageScope, plot the current of a drive motor from the `/Drive/Module.../DriveCurrentAmps` key, and the velocity of the motor from the `/Drive/Module.../DriveVelocityRadPerSec` key.

3. Accelerate forward until the drive velocity increases (the wheel slips). Note the current at this time.

4. Update the value of `driveMotorCurrentLimit` to this value.

### PathPlanner Configuration {#pathplanner-configuration}

The project includes a built-in configuration for [PathPlanner](https://pathplanner.dev), located in the constructor of `Drive.java`. You may wish to manually adjust the following values:

- Robot mass, MOI, and wheel coefficient as configured at the bottom of `DriveConstants.java`
- Drive PID constants as configured in `AutoBuilder`.
- Turn PID constants as configured in `AutoBuilder`.

## Customization {#customization}

### Setting Odometry Frequency {#setting-odometry-frequency}

By default, the project runs at **200Hz**. This value is stored as `odometryFrequency` at the top of `DriveConstants.java` and can be changed. The project configures all devices to minimize CAN bus utilization, but we recommend placing the drive on its own dedicated CAN bus for redundancy and reduced utilization, and monitoring utilization carefully when increasing frequency.

### Switching Between Spark Max and Flex {#switching-between-spark-max-and-flex}

Switching between the Spark Max and Spark Flex for drive and turn motors is very simple. In the constructor of `ModuleIOSpark`, change the call instantiating the Spark object to use `SparkMax` or `SparkFlex`. The configuration object must also be changed to the corresponding `SparkMaxConfig` or `SparkFlexConfig` class.

When switching between motor types, the `driveGearbox` and `turnGearbox` constants in `DriveConstants` should be updated accordingly.

### Custom Gyro Implementations {#custom-gyro-implementations}

The project defaults to the Systemcore onboard IMU (`GyroIOSystemcore`), and includes ready-to-use implementations for the Pigeon 2 (`GyroIOPigeon2`), Pigeon 3 (`GyroIOPigeon3`), NavX 3 (`GyroIONavX`), and Boron Canandgyro (`GyroIORedux`). It can also be integrated with any other gyro.

To change the gyro implementation, switch `new GyroIOSystemcore()` in the `RobotContainer` constructor to another implementation (such as `new GyroIOPigeon2()`, `new GyroIOPigeon3()`, `new GyroIONavX()`, or `new GyroIORedux()`) and update `gyroCanBus` and `gyroCanId` in `DriveConstants.java`. See the page on [IO interfaces](/features/recording-inputs/io-interfaces) for more details on how hardware abstraction works.

The `SparkOdometryThread` class reads high-frequency gyro data for odometry alongside samples from drive encoders. This class supports both REV signals (`registerSparkSignal`) and generic signals (`registerSignal`). Note that the gyro should be configured to publish signals at the same frequency as odometry. Call `registerSignal` with a `Supplier<OptionalDouble>` (returning `OptionalDouble.empty()` when a sample is unavailable) to create a queue, as shown in `GyroIOSystemcore` and `GyroIONavX`:

```java
Queue<Double> yawPositionQueue =
    SparkOdometryThread.getInstance()
        .registerSignal(() -> OptionalDouble.of(imu.getYawRadians()));
```

:::info
Reference the full `GyroIOPigeon2`, `GyroIOPigeon3`, `GyroIONavX`, or `GyroIORedux` implementations for examples of creating a timestamp queue, handling signal validity, and updating the odometry inputs for a CAN gyro.
:::

### Custom Module Implementations {#custom-module-implementations}

The implementation of `ModuleIOSpark` can be freely customized to support alternative hardware configurations, such as using a TalonFX(S)-based drive motor. When integrating with TalonFX(S) devices, we recommend referencing the implementation found in the `ModuleIOTalonFX` or `ModuleIOTalonFXS` classes of the [TalonFX(S) Swerve Template](talonfx-swerve-template.md).

As described in the previous section, `SparkOdometryThread` supports non-Spark signals through `registerSignal(Supplier<OptionalDouble>)` and REV `Signal<Double>` sources (including detached encoders) through `registerSparkSignal(Supplier<Signal<Double>>)`. This allows devices from different vendors to be freely mixed.

By default, the project uses a duty cycle encoder connected to a turn Spark Max.

- If using a **REV CAN detached encoder** (such as a `SplineEncoder`), you can configure it directly as the turn controller's closed-loop feedback sensor via `turnConfig.closedLoop.feedbackSensor(FeedbackSensor.kDetachedAbsoluteEncoder, encoder)` and register its angle signal with `SparkOdometryThread.getInstance().registerSparkSignal(...)` without seeding the relative encoder.
- When using **another external absolute encoder** (such as a `CANcoder`, `Canandmag`, or analog encoder), we recommend resetting the motor's relative encoder based on the absolute encoder; the relative encoder can then be used for on-controller PID control. In this case, the following changes are required:

1. Create the encoder object in `ModuleIOSpark` and configure it appropriately.

2. Change the feedback sensor source of the turn controller:

```java
turnEncoder = turnSpark.getEncoder(); // Change the type of turnEncoder to RelativeEncoder
turnConfig.closedLoop.feedbackSensor(FeedbackSensor.kPrimaryEncoder); // Was: kAbsoluteEncoder
```

3. Remove the `turnConfig.absoluteEncoder...` configuration line.

4. In the signal config for the turn motor (`turnConfig.signals`), change `absoluteEncoderPositionAlwaysOn`, `absoluteEncoderPositionPeriodMs`, `absoluteEncoderVelocityAlwaysOn`, and `absoluteEncoderVelocityPeriodMs` to `primaryEncoderPositionAlwaysOn`, `primaryEncoderPositionPeriodMs`, `primaryEncoderVelocityAlwaysOn`, and `primaryEncoderVelocityPeriodMs`.

5. In `DriveConstants.java`, update `turnEncoderReduction` to match `turnMotorReduction` (and re-tune `turnKp` and `turnKd`, since closed-loop error is now in motor rotations rather than module rotations):

```java
public static final double turnEncoderReduction = turnMotorReduction;
```

6. Reset the relative encoder position at startup in motor rotations (incorporating `zeroRotation`):

```java
SparkUtil.tryUntilOk(
    5,
    () ->
        turnEncoder.setPosition(
            customEncoderRotation.minus(zeroRotation).getRotations() * turnEncoderReduction));
```

7. Because `zeroRotation` is now applied when seeding the relative encoder, remove `.minus(zeroRotation)` and `.plus(zeroRotation)` from `updateInputs(...)` and `setTurnPosition(...)` so the zero offset is not applied twice:

```java
// In updateInputs(...)
inputs.turnPosition = Rotation2d.fromRotations(turnPosition.get() / turnEncoderReduction);

inputs.odometryTurnPositions =
    turnPositionQueue.stream()
        .map((Double value) -> Rotation2d.fromRotations(value / turnEncoderReduction))
        .toArray(Rotation2d[]::new);

// In setTurnPosition(...)
double setpoint = MathUtil.inputModulus(rotation.getRotations(), 0.0, 1.0) * turnEncoderReduction;
```

### Vision Integration {#vision-integration}

The `Drive` subsystem uses WPILib's [`SwerveDrivePoseEstimator`](https://github.wpilib.org/allwpilib/docs/release/java/wpilib.math/org/wpilib/math/estimator/SwerveDrivePoseEstimator.html) class for odometry updates. The subsystem exposes the `addVisionMeasurement` method to enable vision systems to publish samples.

:::tip
This project is compatible with AdvantageKit's [vision template project](./vision-template.md), which provides a starting point for implementing a pose estimation algorithm based on Limelight or PhotonVision.
:::

### Swerve Setpoint Generator {#swerve-setpoint-generator}

The project already includes basic mechanisms to reduce skidding, such as drive current limits and cosine optimization. Users who prefer more control over module skidding may wish to utilize Team 254's swerve setpoint generator. Documentation for using the version of this algorithm bundled with PathPlanner can be found [here](https://pathplanner.dev/pplib-swerve-setpoint-generator.html). The `SwerveSetpointGenerator` should be instantiated in the `Drive` subsystem and used in the `runVelocity` method, as shown below:

```java
private final SwerveSetpointGenerator setpointGenerator;
private SwerveSetpoint previousSetpoint;

public Drive(...) {
    // ...

    setpointGenerator = new SwerveSetpointGenerator(...);
    previousSetpoint =
        new SwerveSetpoint(getChassisVelocities(), getModuleVelocities(), DriveFeedforwards.zeroes(4));

    // ...
}

public void runVelocity(ChassisVelocities velocities) {
    previousSetpoint =
        setpointGenerator.generateSetpoint(previousSetpoint, velocities, Constants.loopPeriodSecs);
    SwerveModuleVelocity[] setpointVelocities = previousSetpoint.moduleStates();

    // ...
}
```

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
