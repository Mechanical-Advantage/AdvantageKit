// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;

import com.pathplanner.lib.auto.AutoBuilder; // COMMANDS_V2
import com.pathplanner.lib.config.PIDConstants; // COMMANDS_V2
import com.pathplanner.lib.controllers.PPHolonomicDriveController; // COMMANDS_V2
import com.pathplanner.lib.pathfinding.Pathfinding;
import com.pathplanner.lib.util.PathPlannerLogging;
import first.robot.Constants;
import first.robot.Constants.Mode;
import first.robot.util.LocalADStarAK;
import java.util.Optional; // COMMANDS_V2
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.littletonrobotics.junction.AutoLogOutput;
import org.littletonrobotics.junction.Logger;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.SubsystemBase; // COMMANDS_V2
import org.wpilib.command2.sysid.SysIdRoutine; // COMMANDS_V2
import org.wpilib.driverstation.Alliance; // COMMANDS_V2
import org.wpilib.driverstation.MatchState; // COMMANDS_V2
import org.wpilib.driverstation.RobotState;
import org.wpilib.math.estimator.SwerveDrivePoseEstimator;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Twist2d;
import org.wpilib.math.kinematics.ChassisVelocities;
import org.wpilib.math.kinematics.SwerveDriveKinematics;
import org.wpilib.math.kinematics.SwerveModulePosition;
import org.wpilib.math.kinematics.SwerveModuleVelocity;
import org.wpilib.math.linalg.Matrix;
import org.wpilib.math.numbers.N1;
import org.wpilib.math.numbers.N3;
import org.wpilib.units.Units;
import org.wpilib.util.Alert;
import org.wpilib.util.UsageReporting;

// COMMANDS_V3_START
// import org.wpilib.command3.Command;
// import org.wpilib.command3.Mechanism;
// import org.wpilib.command3.Scheduler;
// import org.wpilib.command3.sysid.SysIdRoutine;
// COMMANDS_END

// COMMANDS_V2_START
public class Drive extends SubsystemBase {
  // COMMANDS_V3_START
  // public class Drive implements Mechanism {
  // COMMANDS_END
  static final Lock odometryLock = new ReentrantLock();
  private final GyroIO gyroIO;
  private final GyroIOInputsAutoLogged gyroInputs = new GyroIOInputsAutoLogged();
  private final Module[] modules = new Module[4]; // FL, FR, BL, BR
  private final SysIdRoutine sysId;
  private final Alert gyroDisconnectedAlert =
      new Alert("Disconnected gyro, using kinematics as fallback.", Alert.Level.HIGH);

  private SwerveDriveKinematics kinematics = new SwerveDriveKinematics(moduleTranslations);
  private Rotation2d rawGyroRotation = Rotation2d.ZERO;
  private SwerveModulePosition[] lastModulePositions = // For delta tracking
      new SwerveModulePosition[] {
        new SwerveModulePosition(),
        new SwerveModulePosition(),
        new SwerveModulePosition(),
        new SwerveModulePosition()
      };
  private SwerveDrivePoseEstimator poseEstimator =
      new SwerveDrivePoseEstimator(kinematics, rawGyroRotation, lastModulePositions, Pose2d.ZERO);

  public Drive(
      GyroIO gyroIO,
      ModuleIO flModuleIO,
      ModuleIO frModuleIO,
      ModuleIO blModuleIO,
      ModuleIO brModuleIO) {
    this.gyroIO = gyroIO;
    modules[0] = new Module(flModuleIO, 0);
    modules[1] = new Module(frModuleIO, 1);
    modules[2] = new Module(blModuleIO, 2);
    modules[3] = new Module(brModuleIO, 3);

    // Usage reporting for swerve template
    UsageReporting.reportUsage("AdvantageKit/Template/SparkSwerve", "");

    // Start odometry thread
    SparkOdometryThread.getInstance().start();

    // Configure AutoBuilder for PathPlanner
    // COMMANDS_V2_START
    AutoBuilder.configure(
        this::getPose,
        this::setPose,
        this::getChassisVelocities,
        this::runVelocity,
        new PPHolonomicDriveController(
            new PIDConstants(5.0, 0.0, 0.0), new PIDConstants(5.0, 0.0, 0.0)),
        ppConfig,
        () -> MatchState.getAlliance().equals(Optional.of(Alliance.BLUE)),
        this);
    // COMMANDS_V3_START
    // // TODO: Enable PathPlanner AutoBuilder once PathPlannerLib supports Commands v3
    // COMMANDS_END
    Pathfinding.setPathfinder(new LocalADStarAK());
    PathPlannerLogging.setLogActivePathCallback(activePath -> {
      Logger.recordOutput("Odometry/Trajectory", activePath.toArray(new Pose2d[0]));
    });
    PathPlannerLogging.setLogTargetPoseCallback(targetPose -> {
      Logger.recordOutput("Odometry/TrajectorySetpoint", targetPose);
    });

    // Configure SysId
    // COMMANDS_V2_START
    sysId =
        new SysIdRoutine(
            new SysIdRoutine.Config(
                null,
                null,
                null,
                state -> Logger.recordOutput("Drive/SysIdState", state.toString())),
            new SysIdRoutine.Mechanism(
                voltage -> runCharacterization(voltage.in(Units.Volts)), null, this));
    // COMMANDS_V3_START
    // sysId =
    //     new SysIdRoutine(
    //         new SysIdRoutine.Config(
    //             SysIdRoutine.Config.DEFAULT_RAMP_RATE,
    //             SysIdRoutine.Config.DEFAULT_STEP_VOLTAGE,
    //             SysIdRoutine.Config.DEFAULT_TIMEOUT,
    //             (state) -> Logger.recordOutput("Drive/SysIdState", state.toString())),
    //         new SysIdRoutine.SysIdMechanism(
    //             (voltage) -> runCharacterization(voltage.in(Units.Volts)), null, this));
    //
    // // Register periodic method with scheduler
    // Scheduler.getDefault().addPeriodic(this::periodic);
    // COMMANDS_END
  }

  // COMMANDS_V2_START
  @Override
  // COMMANDS_END
  public void periodic() {
    odometryLock.lock(); // Prevents odometry updates while reading data
    try {
      gyroIO.updateInputs(gyroInputs);
      Logger.processInputs("Drive/Gyro", gyroInputs);
      for (var module : modules) {
        module.periodic();
      }
    } finally {
      odometryLock.unlock();
    }

    // Stop moving when disabled
    if (RobotState.isDisabled()) {
      for (var module : modules) {
        module.stop();
      }
    }

    // Log empty setpoint velocities when disabled
    if (RobotState.isDisabled()) {
      Logger.recordOutput("SwerveModuleVelocities/Setpoints", new SwerveModuleVelocity[] {});
      Logger.recordOutput(
          "SwerveModuleVelocities/SetpointsOptimized", new SwerveModuleVelocity[] {});
    }

    // Update odometry
    double[] sampleTimestamps =
        modules[0].getOdometryTimestamps(); // All signals are sampled together
    int sampleCount = sampleTimestamps.length;
    for (int i = 0; i < sampleCount; i++) {
      // Read wheel positions and deltas from each module
      SwerveModulePosition[] modulePositions = new SwerveModulePosition[4];
      SwerveModulePosition[] moduleDeltas = new SwerveModulePosition[4];
      for (int moduleIndex = 0; moduleIndex < 4; moduleIndex++) {
        modulePositions[moduleIndex] = modules[moduleIndex].getOdometryPositions()[i];
        moduleDeltas[moduleIndex] =
            new SwerveModulePosition(
                modulePositions[moduleIndex].distance - lastModulePositions[moduleIndex].distance,
                modulePositions[moduleIndex].angle);
        lastModulePositions[moduleIndex] = modulePositions[moduleIndex];
      }

      // Update gyro angle
      if (gyroInputs.connected && gyroInputs.odometryYawPositions.length == sampleCount) {
        // Use the real gyro angle
        rawGyroRotation = gyroInputs.odometryYawPositions[i];
      } else {
        // Use the angle delta from the kinematics and module deltas
        Twist2d twist = kinematics.toTwist2d(moduleDeltas);
        rawGyroRotation = rawGyroRotation.plus(new Rotation2d(twist.dtheta));
      }

      // Apply update
      poseEstimator.updateWithTime(sampleTimestamps[i], rawGyroRotation, modulePositions);
    }

    // Update gyro alert
    gyroDisconnectedAlert.set(!gyroInputs.connected && Constants.currentMode != Mode.SIM);
  }

  /**
   * Runs the drive at the desired velocity.
   *
   * @param velocities Velocities in meters/sec
   */
  public void runVelocity(ChassisVelocities velocities) {
    // Calculate module setpoints
    ChassisVelocities discreteChassisVelocities = velocities.discretize(Constants.loopPeriodSecs);
    SwerveModuleVelocity[] setpointVelocities =
        kinematics.toSwerveModuleVelocities(discreteChassisVelocities);
    setpointVelocities =
        SwerveDriveKinematics.desaturateWheelVelocities(
            setpointVelocities,
            velocities,
            maxSpeedMetersPerSec,
            maxSpeedMetersPerSec,
            maxAngularSpeedRadPerSec);

    // Log unoptimized setpoints
    Logger.recordOutput("SwerveModuleVelocities/Setpoints", setpointVelocities);
    Logger.recordOutput("SwerveChassisVelocities/Setpoints", discreteChassisVelocities);

    // Send setpoints to modules
    SwerveModuleVelocity[] optimizedSetpointVelocities = new SwerveModuleVelocity[4];
    for (int i = 0; i < 4; i++) {
      optimizedSetpointVelocities[i] = modules[i].runVelocity(setpointVelocities[i]);
    }

    // Log optimized setpoints
    Logger.recordOutput("SwerveModuleVelocities/SetpointsOptimized", optimizedSetpointVelocities);
  }

  /** Runs the drive in a straight line with the specified drive output. */
  public void runCharacterization(double output) {
    for (int i = 0; i < 4; i++) {
      modules[i].runCharacterization(output);
    }
  }

  /** Stops the drive. */
  public void stop() {
    runVelocity(new ChassisVelocities());
  }

  /**
   * Stops the drive and turns the modules to an X arrangement to resist movement. The modules will
   * return to their normal orientations the next time a nonzero velocity is requested.
   */
  public void stopWithX() {
    Rotation2d[] headings = new Rotation2d[4];
    for (int i = 0; i < 4; i++) {
      headings[i] = moduleTranslations[i].getAngle().orElse(Rotation2d.ZERO);
    }
    kinematics.resetHeadings(headings);
    stop();
  }

  /** Returns a command to run a quasistatic test in the specified direction. */
  public Command sysIdQuasistatic(SysIdRoutine.Direction direction) {
    // COMMANDS_V2_START
    return run(() -> runCharacterization(0.0))
        .withTimeout(1.0)
        .andThen(sysId.quasistatic(direction))
        .withName(
            "SysIdQuasistatic"
                + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_V3_START
    // return run(
    //         coroutine -> {
    //           runCharacterization(0.0);
    //           coroutine.wait(Units.Seconds.of(1.0));
    //           coroutine.await(sysId.quasistatic(direction));
    //         })
    //     .named(
    //         "SysIdQuasistatic"
    //             + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_END
  }

  /** Returns a command to run a dynamic test in the specified direction. */
  public Command sysIdDynamic(SysIdRoutine.Direction direction) {
    // COMMANDS_V2_START
    return run(() -> runCharacterization(0.0))
        .withTimeout(1.0)
        .andThen(sysId.dynamic(direction))
        .withName(
            "SysIdDynamic" + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_V3_START
    // return run(
    //         coroutine -> {
    //           runCharacterization(0.0);
    //           coroutine.wait(Units.Seconds.of(1.0));
    //           coroutine.await(sysId.dynamic(direction));
    //         })
    //     .named(
    //         "SysIdDynamic"
    //             + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_END
  }

  /** Returns the module velocities (turn angles and drive velocities) for all of the modules. */
  @AutoLogOutput(key = "SwerveModuleVelocities/Measured")
  private SwerveModuleVelocity[] getModuleVelocities() {
    SwerveModuleVelocity[] velocities = new SwerveModuleVelocity[4];
    for (int i = 0; i < 4; i++) {
      velocities[i] = modules[i].getVelocity();
    }
    return velocities;
  }

  /** Returns the module positions (turn angles and drive positions) for all of the modules. */
  private SwerveModulePosition[] getModulePositions() {
    SwerveModulePosition[] positions = new SwerveModulePosition[4];
    for (int i = 0; i < 4; i++) {
      positions[i] = modules[i].getPosition();
    }
    return positions;
  }

  /** Returns the measured chassis speeds of the robot. */
  @AutoLogOutput(key = "SwerveChassisVelocities/Measured")
  private ChassisVelocities getChassisVelocities() {
    return kinematics.toChassisVelocities(getModuleVelocities());
  }

  /** Returns the position of each module in radians. */
  public double[] getWheelRadiusCharacterizationPositions() {
    double[] values = new double[4];
    for (int i = 0; i < 4; i++) {
      values[i] = modules[i].getWheelRadiusCharacterizationPosition();
    }
    return values;
  }

  /** Returns the average velocity of the modules in rad/sec. */
  public double getFFCharacterizationVelocity() {
    double output = 0.0;
    for (int i = 0; i < 4; i++) {
      output += modules[i].getFFCharacterizationVelocity() / 4.0;
    }
    return output;
  }

  /** Returns the current odometry pose. */
  @AutoLogOutput(key = "Odometry/Robot")
  public Pose2d getPose() {
    return poseEstimator.getEstimatedPosition();
  }

  /** Returns the current odometry rotation. */
  public Rotation2d getRotation() {
    return getPose().getRotation();
  }

  /** Resets the current odometry pose. */
  public void setPose(Pose2d pose) {
    poseEstimator.resetPosition(rawGyroRotation, getModulePositions(), pose);
  }

  /** Adds a new timestamped vision measurement. */
  public void addVisionMeasurement(
      Pose2d visionRobotPoseMeters,
      double timestampSeconds,
      Matrix<N3, N1> visionMeasurementStdDevs) {
    poseEstimator.addVisionMeasurement(
        visionRobotPoseMeters, timestampSeconds, visionMeasurementStdDevs);
  }

  /** Returns the maximum linear speed in meters per sec. */
  public double getMaxLinearSpeedMetersPerSec() {
    return maxSpeedMetersPerSec;
  }

  /** Returns the maximum angular speed in radians per sec. */
  public double getMaxAngularSpeedRadPerSec() {
    return maxAngularSpeedRadPerSec;
  }
}
