---
sidebar_position: 3
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# TalonFX(S) Swerve Template {#talonfxs-swerve-template}

:::danger
The 2027 version of this template project is not yet available. It will be published as soon as the necessary vendor libraries are released.
:::

AdvantageKit includes two swerve project templates with built-in support for advanced features:

- Easy setup with Tuner X swerve project generator
- [High-frequency odometry](/theory/high-frequency-odometry.md)
- CANivore time sync (for Phoenix Pro users)
- On-controller feedback loops
- Physics simulation (with a [preconfigured GUI layout](./index.md#simulation-layout))
- Automated characterization routines
- Dashboard alerts for disconnected devices
- Command scheduler telemetry
- Pose estimator integration
- Step-by-step setup and tuning instructions with a prebuilt AdvantageScope layout
- **Deterministic replay** with a **guarantee of accuracy**

By default, the TalonFX(S) version of the swerve template is configured for robots with **four TalonFX drive motors, four TalonFX turn motors, four CANcoders, and a Pigeon 2 or Pigeon 3 gyro** (with included implementations for the Systemcore onboard IMU, NavX 3, and Boron Canandgyro). An alternative IO implementation is provided for robots with **four TalonFXS drive motors, four TalonFXS turn motors, and four PWM encoders connected to CANdis**. These implementations can be freely mixed to support [alternative hardware configurations](#custom-module-implementations). Also see the [Spark Swerve Template](spark-swerve-template.md) for swerve robots using Spark Max/Flex.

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

<Tabs>
<TabItem value="tuner-x" label="Swerve Project Generator" default>

:::danger
CTRE only permits the swerve project generator to be used on swerve robots with **exclusively CTRE hardware** (including a Pigeon 2 or Pigeon 3). Otherwise, switch to the "Manual" tab for standard setup instructions.
:::

1. Download the TalonFX(S) swerve template project from the [AdvantageKit release](https://github.com/Mechanical-Advantage/AdvantageKit/releases) on GitHub and open it in VSCode. Both a Commands v2 version (`AdvantageKit_TalonFXSwerveTemplate.zip`) and a Commands v3 version (`AdvantageKit_TalonFXSwerveTemplate_CommandsV3.zip`) are provided. See [Commands v2 vs. Commands v3](./index.md#commands-v2-vs-commands-v3) for guidance on choosing between them.

2. Click the WPILib icon in the VSCode toolbar and find the task `WPILib: Set Team Number`. Enter your team number and press enter.

3. If not already available, download and install [Git](https://git-scm.com/downloads).

4. Follow the instructions in the Phoenix documentation for the [Tuner X Swerve Project Generator](https://v6.docs.ctr-electronics.com/en/latest/docs/tuner/tuner-swerve/index.html).

5. On the final screen in Tuner X, choose "Generate only TunerConstants" and overwrite the file located at `src/main/java/first/robot/generated/TunerConstants.java`.

6. In `TunerConstants.java`, remove or comment out the `CommandSwerveDrivetrain` import and the `createDrivetrain()` method. Before removing them, both will be marked as errors in VSCode.

7. In `TunerConstants.java`, change `kSteerInertia` to `0.004` and `kDriveInertia` to `0.025`.

8. If the robot does not use the default arrangement of 8 TalonFXs and 4 CANcoders, please see the section [here](#custom-module-implementations) on alternative module IO implementations.

:::warning
The project is configured to save log files when running on a real robot. **A FAT32 formatted USB stick must be connected to one of the Systemcore USB ports to save log files.**
:::

</TabItem>
<TabItem value="manual" label="Manual">

1. Download the TalonFX(S) swerve template project from the [AdvantageKit release](https://github.com/Mechanical-Advantage/AdvantageKit/releases) on GitHub and open it in VSCode. Both a Commands v2 version (`AdvantageKit_TalonFXSwerveTemplate.zip`) and a Commands v3 version (`AdvantageKit_TalonFXSwerveTemplate_CommandsV3.zip`) are provided. See [Commands v2 vs. Commands v3](./index.md#commands-v2-vs-commands-v3) for guidance on choosing between them.

2. Click the WPILib icon in the VSCode toolbar and find the task `WPILib: Set Team Number`. Enter your team number and press enter.

3. If not already available, download and install [Git](https://git-scm.com/downloads).

4. Navigate to `src/main/java/first/robot/generated/TunerConstants.java` in the AdvantageKit project.

5. Update the values of `kDriveGearRatio` and `kSteerGearRatio` based on the robot's module type and configuration. This information can typically be found on the product page for the swerve module. These values represent reductions and should generally be greater than one.

6. Update the value of `kWheelRadius` to the theoretical radius of each wheel. This value can be further refined as described in the "Tuning" section below.

7. Update the value of `kSpeedAt12Volts` to the theoretical max speed of the robot. This value can be further refined as described in the "Tuning" section below.

8. Update the value of `kCANBus` based on the CAN bus used by the drive devices. Use `new CANBus(CANPort.CAN_S2)` (or another `CANPort`) for native Systemcore CAN buses, or `new CANBus("<name>")` for a CANivore. Check the [`CANBus`](https://api.ctr-electronics.com/phoenix6/latest/java/com/ctre/phoenix6/CANBus.html) API documentation for details on possible values.

:::info
Native Systemcore CAN ports run as CAN 2.0 by default with Phoenix 6 devices. See [Systemcore CTRE CAN FD](#systemcore-ctre-can-fd) below to use CTRE's experimental CAN FD mode on `CAN_S2`.
:::

9. Set the value of `kPigeonId` to the correct CAN ID of the Pigeon 2 or Pigeon 3 (as configured using Tuner X), and update `DrivetrainConstants` (`PigeonType` and `pigeonConfigs`) if using a Pigeon 2 instead of a Pigeon 3. **If using the Systemcore onboard IMU, a NavX 3, or a Canandgyro instead of a Pigeon, see the [customization](#customization) section below.**

10. For each module, set the values of `k...DriveMotorId`, `k...SteerMotorId`, and `k...EncoderId` to the correct CAN IDs of the drive TalonFX(S), turn TalonFX(S), and CANcoder/CANdi (as configured in Tuner X).

11. For each module, set the values of `k...XPos` and `k...YPos` based on the distance from each module to the center of the robot. Positive X values are closer to the front of the robot and positive Y values are closer to the left side of the robot.

12. For each module, set the value of `k...EncoderOffset` to `Radians.of(0.0)`.

13. Deploy the project to the robot and connect using AdvantageScope.

14. Check that there are no dashboard alerts or errors in the Driver Station console. If any errors appear, verify the CAN bus, CAN IDs, firmware versions, and configurations of all devices.

:::warning
The project is configured to save log files when running on a real robot. **A FAT32 formatted USB stick must be connected to one of the Systemcore USB ports to save log files.**
:::

15. Manually rotate the turning position of each module such that the position in AdvantageScope (`/Drive/Module.../TurnPosition`) is **increasing**. The module should be rotating **counter-clockwise** as viewed from above the robot. Verify that the units visible in AdvantageScope (radians) match the physical motion of the module. If necessary, change the value of `k...SteerMotorInverted` or `kSteerGearRatio`.

16. Manually rotate each drive wheel and view the position in AdvantageScope (`/Drive/Module.../DrivePositionRad`). Verify that the units visible in AdvantageScope (radians) match the physical motion of the module. If necessary, change the value of `kDriveGearRatio`.

17. Manually rotate each module to align it directly forward. **Verify using AdvantageScope that the drive position _increases_ when the wheel rotates such that the robot would be propelled forward.** We recommend pressing a straight object such as aluminum tubing against the pairs of left and right modules to ensure accurate alignment.

18. Record the value of `/Drive/Module.../TurnPosition` for each aligned module. Update the value of `k...EncoderOffset` for each module to `Radians.of(<insert value>)`. **The value saved in `TunerConstants` must be the _negative_ of the value displayed in AdvantageScope (i.e. positive values become negative and vice versa).**

19. If the robot does not use the default arrangement of 8 TalonFXs and 4 CANcoders, please see the section [here](#custom-module-implementations) on alternative module IO implementations. If the robot does not use a Pigeon 2 or Pigeon 3, please see the section [here](#custom-gyro-implementations) on alternative gyro options.

</TabItem>
</Tabs>

## Tuning {#tuning}

### Torque-Current Control {#torque-current-control}

The project defaults to voltage control for both the drive and turn motors. Phoenix Pro subscribers can optionally switch to torque-current control, as described in the [Phoenix documentation](https://pro.docs.ctr-electronics.com/en/latest/docs/api-reference/device-specific/talonfx/talonfx-control-intro.html#torquecurrentfoc). This can be configured by changing the values of `kSteerClosedLoopOutput` and/or `kDriveClosedLoopOutput` in `TunerConstants.java` to `ClosedLoopOutputType.TorqueCurrentFOC`.

:::info
Torque-current control requires different gains than voltage control. We recommend following the steps below to tune feedforward and PID gains.
:::

:::warning
CTRE does not allow torque-current control on the TalonFXS.
:::

### Feedforward Characterization {#feedforward-characterization}

The project includes default [feedforward gains](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-feedforward.html#introduction-to-dc-motor-feedforward) for velocity control of the drive motors (`kS` and `kV`), acceleration control of the drive motors (`kA`), and velocity control of the turn motors (`kS` and `kV`).

:::info
The AdvantageKit template requires different feedforward gains than CTRE's default swerve code, because it applies the swerve gear ratio using the TalonFX(S) firmware and not on Systemcore.
:::

:::tip
The drive `kS` and `kV` gains should **always** be characterized (as described below). The drive/turn `kA` gains and turn `kS` and `kV` gains are unnecessary in most cases, but can be tuned by advanced users.
:::

The project includes a simple feedforward routine that can be used to quickly measure the drive `kS` and `kV` values without requiring [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html):

1. Tune turning PID gains as described [here](#driveturn-pid-tuning).

2. Place the robot in an open space.

3. Select the "Drive Simple FF Characterization" auto routine.

4. Enable the robot in autonomous. The robot will slowly accelerate forward, similar to a SysId quasistatic test.

5. Disable the robot after at least ~5-10 seconds.

6. Check the console output for the measured `kS` and `kV` values, and copy them to the `driveGains` config in `TunerConstants.java`.

:::info
The feedforward model used in simulation can be characterized using the same method. **Simulation gains are stored in `ModuleIOSim.java` instead of `TunerConstants.java`.**
:::

Users who wish to characterize acceleration gains (`kA`) or turn gains can choose to use the full [SysId](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/system-identification/index.html) application. The project includes auto routines for each of the four required SysId tests. The AdvantageKit log file can be exported for use in SysId as described [here](/features/sysid-compatibility). Note that AdvantageKit values are logged in radians while Phoenix requires rotations to be used, so gains must be converted appropriately.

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
    io.setTurnPosition(new Rotation2d(constants.LocationX, constants.LocationY).plus(Rotation2d.CCW_PI_2));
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

5. Check the console output for the measured wheel radius, and copy the value to `kWheelRadius` in `TunerConstants.java`.

### Drive/Turn PID Tuning {#driveturn-pid-tuning}

The project includes default gains for the drive velocity PID controllers and turn position PID controllers, which can be found in the `steerGains` and `driveGains` configs in `TunerConstants.java`. These gains should be tuned for each robot.

:::info
The AdvantageKit template requires different PID gains than CTRE's default swerve code, because it applies the swerve gear ratio using the TalonFX(S) firmware and not on Systemcore.
:::

:::tip
More information about PID tuning can be found in the [WPILib documentation](https://docs.wpilib.org/en/stable/docs/software/advanced-controls/introduction/introduction-to-pid.html#introduction-to-pid).
:::

We recommend using AdvantageScope to plot the measured and setpoint values while tuning. Measured values are published to the `/RealOutputs/SwerveModuleVelocities/Measured` field and setpoint values are published to the `/RealOutputs/SwerveModuleVelocities/SetpointsOptimized` field.

:::info
The PID gains used in simulation can be tuned using the same method. **Simulation gains are stored in `ModuleIOSim.java` instead of `TunerConstants.java`.**
:::

### Max Speed Measurement {#max-speed-measurement}

The effective maximum speed of a robot is typically slightly less than the theoretical max speed based on motor free speed and gearing. To ensure that the robot remains controllable at high speeds, we recommend measuring the effective maximum speed of the robot.

1. Set `kSpeedAt12Volts` in `TunerConstants.java` to the theoretical max speed of the robot based on motor free speed and gearing. This value can typically be found on the product page for your chosen swerve modules.

2. Place the robot in an open space.

3. Plot the measured robot speed in AdvantageScope using the `/RealOutputs/SwerveChassisVelocities/Measured` field.

4. In teleop, drive forwards at full speed until the robot velocity is no longer increasing.

5. Record the maximum velocity achieved and update the value of `kSpeedAt12Volts`.

### Slip Current Measurement {#slip-current-measurement}

The value of `kSlipCurrent` can be tuned to avoid slipping the wheels.

1. Place the robot against the solid wall.

2. Using AdvantageScope, plot the current of a drive motor from the `/Drive/Module.../DriveCurrentAmps` key, and the velocity of the motor from the `/Drive/Module.../DriveVelocityRadPerSec` key.

3. Accelerate forward until the drive velocity increases (the wheel slips). Note the current at this time.

4. Update the value of `kSlipCurrent` to this value.

### PathPlanner Configuration {#pathplanner-configuration}

The project includes a built-in configuration for [PathPlanner](https://pathplanner.dev), located in the constructor of `Drive.java`. You may wish to manually adjust the following values:

- Robot mass, MOI, and wheel coefficient as configured at the top of `Drive.java`
- Drive PID constants as configured in `AutoBuilder`.
- Turn PID constants as configured in `AutoBuilder`.

## Customization {#customization}

### Setting Odometry Frequency {#setting-odometry-frequency}

By default, the project runs at **200Hz**. This value is stored as `ODOMETRY_FREQUENCY` at the top of `Drive.java` and can be freely customized. The project configures all devices to minimize CAN bus utilization, but we recommend placing the drive on its own dedicated CAN bus for redundancy and reduced utilization, and monitoring utilization carefully when increasing frequency.

### Systemcore CTRE CAN FD {#systemcore-ctre-can-fd}

Phoenix 6 devices support native Systemcore CAN 2.0 buses and CTRE's custom CAN FD mode. To use CAN FD features on the native `CAN_S2` port without a CANivore, follow CTRE's [Experimental Systemcore CTRE FD Support](https://v6.docs.ctr-electronics.com/en/latest/docs/installation/installation-frc.html#experimental-native-systemcore-can-fd-support) instructions to install the `ctre-canfd` package and call `CANBus.setSystemcoreCANSpeed(CANPort.CAN_S2, CANSpeed.CANFD_CTRE)`.

In the template project, call `CANBus.setSystemcoreCANSpeed(...)` in `Robot.java` **before** `new RobotContainer()` (so it runs before any Phoenix devices are constructed):

```java
CANBus.setSystemcoreCANSpeed(CANPort.CAN_S2, CANSpeed.CANFD_CTRE);
robotContainer = new RobotContainer();
```

### Splitting Across Multiple CAN Buses {#splitting-across-multiple-can-buses}

On Systemcore, the swerve drive can be split across multiple native CAN 2.0 buses (for example, placing two modules on `CAN_S1` and two modules on `CAN_S2`).

:::warning
Each module's steer motor and its azimuth encoder (`CANcoder` or `CANdi`) **must remain on the same CAN bus** so device-to-device remote/fused/sync feedback continues to work. Different modules and the gyro can be placed on separate buses.
:::

Because `TunerConstants` only defines a single `kCANBus`, splitting the drive across buses requires a few small changes:

1. Add a `CANBus` parameter to the `ModuleIOTalonFX` (or `ModuleIOTalonFXS`) constructor and pass it to the `TalonFX`/`TalonFXS` and `CANcoder`/`CANdi` constructors instead of `TunerConstants.kCANBus`. Pass the appropriate `new CANBus(CANPort.CAN_S...)` for each module in `RobotContainer`.

2. If using a Pigeon 2 or Pigeon 3, update `GyroIOPigeon` to use the `CANBus` where the Pigeon is connected.

### Custom Gyro Implementations {#custom-gyro-implementations}

The project defaults to the Pigeon 2/3 gyro (`GyroIOPigeon`, which automatically selects between Pigeon 2 and Pigeon 3 based on `TunerConstants.DrivetrainConstants.PigeonType`), and includes ready-to-use implementations for the Systemcore onboard IMU (`GyroIOSystemcore`), NavX 3 (`GyroIONavX`), and Boron Canandgyro (`GyroIORedux`). It can also be integrated with any other gyro.

To change the gyro implementation, switch `new GyroIOPigeon()` in the `RobotContainer` constructor to another implementation (such as `new GyroIOSystemcore()`, `new GyroIONavX()`, or `new GyroIORedux()`) and update the CAN bus/ID constants in the corresponding gyro IO class if applicable. See the page on [IO interfaces](/features/recording-inputs/io-interfaces) for more details on how hardware abstraction works.

The `PhoenixOdometryThread` class reads high-frequency gyro data for odometry alongside samples from drive encoders. This class supports both Phoenix signals (`StatusSignal<Angle>`) and generic signals (`Supplier<OptionalDouble>`). Note that the gyro should be configured to publish signals at the same frequency as odometry. Call `registerSignal` with a `Supplier<OptionalDouble>` (returning `OptionalDouble.empty()` when a sample is unavailable) to create a queue, as shown in `GyroIOSystemcore` and `GyroIONavX`:

```java
Queue<Double> yawPositionQueue =
    PhoenixOdometryThread.getInstance()
        .registerSignal(() -> OptionalDouble.of(imu.getYawRadians()));
```

:::info
Reference the full `GyroIOSystemcore`, `GyroIONavX`, or `GyroIORedux` implementations for examples of creating a timestamp queue, handling signal validity, and updating the odometry inputs for a non-Phoenix gyro.
:::

### Custom Module Implementations {#custom-module-implementations}

The template project includes multiple IO implementations for different hardware arrangements, as listed below. The selected IO implementation can be changed in `RobotContainer`.

- **`ModuleIOTalonFX`**: TalonFX drive controllers, TalonFX turn controllers, and CANcoders (default)
- **`ModuleIOTalonFXS`**: TalonFXS drive controllers, TalonFXS turn controllers, and CANdis

The implementations of `ModuleIOTalonFX` and `ModuleIOTalonFXS` can be freely customized to support alternative hardware configurations, such as mixing and matching the TalonFX/TalonFXS, using an alternative encoder, or using a Spark Max/Flex instead of a CTRE controller. **We recommend copying any configuration for alternative devices directly from an existing IO implementation whenever possible** (e.g. copying the CANcoder configuration from `ModuleIOTalonFX` to `ModuleIOTalonFXS`). When integrating with Spark devices, please see the example IO implementation in the `ModuleIOSpark` class of the [Spark Swerve Template](spark-swerve-template.md).

As described in the previous section, the `PhoenixOdometryThread` supports non-Phoenix signals through the `registerSignal` method. This allows devices from different vendors to be freely mixed.

By default, the project uses a CANcoder/CANdi in remote/fused/sync mode. When using another absolute encoder (such as a duty cycle encoder or Canandmag), we recommend resetting the relative encoder based on the absolute encoder; the relative encoder can then be used for PID control. In this case, the following changes are required:

1. Create the encoder object in `ModuleIOTalonFX` and configure it appropriately.

2. Change the feedback sensor source of the turn controller:

```java
turnConfig.Feedback.FeedbackSensorSource = FeedbackSensorSourceValue.RotorSensor;
```

3. Replace `RotorToSensorRatio` with `SensorToMechanismRatio` as shown below:

```java
turnConfig.Feedback.SensorToMechanismRatio = constants.SteerMotorGearRatio;
```

4. Reset the relative encoder position at startup:

```java
tryUntilOk(5, () -> turnTalon.setPosition(customEncoder.getPositionRotations(), 0.25));
```

### Profiled Turning PID {#profiled-turning-pid}

By default, the project uses standard PID controllers for turn control. Users may choose to replace the standard control request with [Motion Magic](https://pro.docs.ctr-electronics.com/en/latest/docs/api-reference/device-specific/talonfx/motion-magic.html#motion-magic) or [Motion Magic Expo](https://pro.docs.ctr-electronics.com/en/latest/docs/api-reference/device-specific/talonfx/motion-magic.html#motion-magic-expo) control requests. To implement this, simply replace the position request in `ModuleIOTalonFX` with the new request type, as shown below. The Motion Magic constraints are already configured in the `ModuleIOTalonFX` constructor, but can be adjusted.

```java
private final MotionMagicVoltage positionVoltageRequest = new MotionMagicVoltage(0.0);
private final MotionMagicTorqueCurrentFOC positionTorqueCurrentRequest = new MotionMagicTorqueCurrentFOC(0.0);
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
