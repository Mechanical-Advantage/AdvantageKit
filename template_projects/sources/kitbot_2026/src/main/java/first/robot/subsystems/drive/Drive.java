// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;
import static org.wpilib.units.Units.*;

import com.pathplanner.lib.auto.AutoBuilder; // COMMANDS_V2
import com.pathplanner.lib.controllers.PPLTVController; // COMMANDS_V2
import com.pathplanner.lib.pathfinding.Pathfinding;
import com.pathplanner.lib.util.PathPlannerLogging;
import first.robot.Constants;
import first.robot.Constants.Mode;
import first.robot.util.LocalADStarAK;
import java.util.Optional; // COMMANDS_V2
import org.littletonrobotics.junction.AutoLogOutput;
import org.littletonrobotics.junction.Logger;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.SubsystemBase; // COMMANDS_V2
import org.wpilib.command2.sysid.SysIdRoutine; // COMMANDS_V2
import org.wpilib.driverstation.Alliance; // COMMANDS_V2
import org.wpilib.driverstation.MatchState; // COMMANDS_V2
import org.wpilib.driverstation.RobotState;
import org.wpilib.math.estimator.DifferentialDrivePoseEstimator;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Twist2d;
import org.wpilib.math.kinematics.ChassisVelocities;
import org.wpilib.math.kinematics.DifferentialDriveKinematics;
import org.wpilib.math.kinematics.DifferentialDriveWheelVelocities; // COMMANDS_V2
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
  private final DriveIO io;
  private final DriveIOInputsAutoLogged inputs = new DriveIOInputsAutoLogged();
  private final GyroIO gyroIO;
  private final GyroIOInputsAutoLogged gyroInputs = new GyroIOInputsAutoLogged();
  private final Alert gyroDisconnectedAlert =
      new Alert("Disconnected gyro, using kinematics as fallback.", Alert.Level.HIGH);

  private final DifferentialDriveKinematics kinematics =
      new DifferentialDriveKinematics(trackWidth);
  private final double kS = Constants.currentMode == Mode.SIM ? simKs : realKs;
  private final double kV = Constants.currentMode == Mode.SIM ? simKv : realKv;
  private final DifferentialDrivePoseEstimator poseEstimator =
      new DifferentialDrivePoseEstimator(Rotation2d.ZERO, 0.0, 0.0, Pose2d.ZERO);
  private final SysIdRoutine sysId;
  private Rotation2d rawGyroRotation = Rotation2d.ZERO;
  private double lastLeftPositionMeters = 0.0;
  private double lastRightPositionMeters = 0.0;

  public Drive(DriveIO io, GyroIO gyroIO) {
    this.io = io;
    this.gyroIO = gyroIO;

    // Usage reporting for KitBot template
    UsageReporting.reportUsage("AdvantageKit/Template/KitBot2026", "");

    // Configure AutoBuilder for PathPlanner
    // COMMANDS_V2_START
    AutoBuilder.configure(
        this::getPose,
        this::setPose,
        () ->
            kinematics.toChassisVelocities(
                new DifferentialDriveWheelVelocities(
                    getLeftVelocityMetersPerSec(), getRightVelocityMetersPerSec())),
        (ChassisVelocities speeds) -> runClosedLoop(speeds),
        new PPLTVController(Constants.loopPeriodSecs),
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
                voltage -> runOpenLoop(voltage.in(Volts), voltage.in(Volts)), null, this));
    // COMMANDS_V3_START
    // sysId =
    //     new SysIdRoutine(
    //         new SysIdRoutine.Config(
    //             SysIdRoutine.Config.DEFAULT_RAMP_RATE,
    //             SysIdRoutine.Config.DEFAULT_STEP_VOLTAGE,
    //             SysIdRoutine.Config.DEFAULT_TIMEOUT,
    //             (state) -> Logger.recordOutput("Drive/SysIdState", state.toString())),
    //         new SysIdRoutine.SysIdMechanism(
    //             (voltage) -> runOpenLoop(voltage.in(Volts), voltage.in(Volts)), null, this));
    //
    // // Register periodic method with scheduler
    // Scheduler.getDefault().addPeriodic(this::periodic);
    // COMMANDS_END
  }

  // COMMANDS_V2_START
  @Override
  // COMMANDS_END
  public void periodic() {
    io.updateInputs(inputs);
    gyroIO.updateInputs(gyroInputs);
    Logger.processInputs("Drive", inputs);
    Logger.processInputs("Drive/Gyro", gyroInputs);

    // Stop moving when disabled
    if (RobotState.isDisabled()) {
      stop();
    }

    // Update gyro angle
    if (gyroInputs.connected) {
      // Use the real gyro angle
      rawGyroRotation = gyroInputs.yawPosition;
    } else {
      // Use the angle delta from the kinematics and module deltas
      Twist2d twist =
          kinematics.toTwist2d(
              getLeftPositionMeters() - lastLeftPositionMeters,
              getRightPositionMeters() - lastRightPositionMeters);
      rawGyroRotation = rawGyroRotation.plus(new Rotation2d(twist.dtheta));
      lastLeftPositionMeters = getLeftPositionMeters();
      lastRightPositionMeters = getRightPositionMeters();
    }

    // Update odometry
    poseEstimator.update(rawGyroRotation, getLeftPositionMeters(), getRightPositionMeters());

    // Update gyro alert
    gyroDisconnectedAlert.set(!gyroInputs.connected && Constants.currentMode != Mode.SIM);
  }

  /** Runs the drive at the desired velocity. */
  public void runClosedLoop(ChassisVelocities speeds) {
    var wheelSpeeds = kinematics.toWheelVelocities(speeds);
    runClosedLoop(wheelSpeeds.left, wheelSpeeds.right);
  }

  /** Runs the drive at the desired left and right velocities. */
  public void runClosedLoop(double leftMetersPerSec, double rightMetersPerSec) {
    double leftRadPerSec = leftMetersPerSec / wheelRadiusMeters;
    double rightRadPerSec = rightMetersPerSec / wheelRadiusMeters;
    Logger.recordOutput("Drive/LeftSetpointRadPerSec", leftRadPerSec);
    Logger.recordOutput("Drive/RightSetpointRadPerSec", rightRadPerSec);

    double leftFFVolts = kS * Math.signum(leftRadPerSec) + kV * leftRadPerSec;
    double rightFFVolts = kS * Math.signum(rightRadPerSec) + kV * rightRadPerSec;
    io.setVelocity(leftRadPerSec, rightRadPerSec, leftFFVolts, rightFFVolts);
  }

  /** Runs the drive in open loop. */
  public void runOpenLoop(double leftVolts, double rightVolts) {
    io.setVoltage(leftVolts, rightVolts);
  }

  /** Stops the drive. */
  public void stop() {
    runOpenLoop(0.0, 0.0);
  }

  /** Returns a command to run a quasistatic test in the specified direction. */
  public Command sysIdQuasistatic(SysIdRoutine.Direction direction) {
    // COMMANDS_V2_START
    return sysId
        .quasistatic(direction)
        .withName(
            "SysIdQuasistatic"
                + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_V3_START
    // return sysId.quasistatic(direction);
    // COMMANDS_END
  }

  /** Returns a command to run a dynamic test in the specified direction. */
  public Command sysIdDynamic(SysIdRoutine.Direction direction) {
    // COMMANDS_V2_START
    return sysId
        .dynamic(direction)
        .withName(
            "SysIdDynamic" + (direction == SysIdRoutine.Direction.FORWARD ? "Forward" : "Reverse"));
    // COMMANDS_V3_START
    // return sysId.dynamic(direction);
    // COMMANDS_END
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
    poseEstimator.resetPosition(
        rawGyroRotation, getLeftPositionMeters(), getRightPositionMeters(), pose);
  }

  /**
   * Adds a vision measurement to the pose estimator.
   *
   * @param visionPose The pose of the robot as measured by the vision camera.
   * @param timestamp The timestamp of the vision measurement in seconds.
   */
  public void addVisionMeasurement(Pose2d visionPose, double timestamp) {
    poseEstimator.addVisionMeasurement(visionPose, timestamp);
  }

  /** Returns the position of the left wheels in meters. */
  @AutoLogOutput
  public double getLeftPositionMeters() {
    return inputs.leftPositionRad * wheelRadiusMeters;
  }

  /** Returns the position of the right wheels in meters. */
  @AutoLogOutput
  public double getRightPositionMeters() {
    return inputs.rightPositionRad * wheelRadiusMeters;
  }

  /** Returns the velocity of the left wheels in meters/second. */
  @AutoLogOutput
  public double getLeftVelocityMetersPerSec() {
    return inputs.leftVelocityRadPerSec * wheelRadiusMeters;
  }

  /** Returns the velocity of the right wheels in meters/second. */
  @AutoLogOutput
  public double getRightVelocityMetersPerSec() {
    return inputs.rightVelocityRadPerSec * wheelRadiusMeters;
  }

  /** Returns the average velocity in radians/second. */
  public double getCharacterizationVelocity() {
    return (inputs.leftVelocityRadPerSec + inputs.rightVelocityRadPerSec) / 2.0;
  }
}
