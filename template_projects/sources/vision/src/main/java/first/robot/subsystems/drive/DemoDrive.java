// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import first.robot.Constants;
import org.littletonrobotics.junction.AutoLogOutput;
import org.wpilib.command2.SubsystemBase; // COMMANDS_V2
import org.wpilib.math.estimator.DifferentialDrivePoseEstimator;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.linalg.Matrix;
import org.wpilib.math.numbers.N1;
import org.wpilib.math.numbers.N3;
import org.wpilib.simulation.DifferentialDrivetrainSim;
import org.wpilib.simulation.DifferentialDrivetrainSim.KitbotGearing;
import org.wpilib.simulation.DifferentialDrivetrainSim.KitbotMotor;
import org.wpilib.simulation.DifferentialDrivetrainSim.KitbotWheelSize;

// COMMANDS_V3_START
// import org.wpilib.command3.Mechanism;
// import org.wpilib.command3.Scheduler;
// COMMANDS_END

/**
 * <b>IMPORTANT: This is a simple simulator for a differential drive, and has no support for real
 * hardware or IO implementations. It is intended only for simple testing in simulation.</b>
 *
 * <p>Please reference the other AdvantageKit template projects for more complete examples of drive
 * subsystems, including swerve and differential drive. Any subsystem with equivalent {@link
 * #getPose()}, {@link #getRotation()}, and {@link #addVisionMeasurement(Pose2d, double, Matrix)}
 * methods is compatible with this project's vision code.
 */
// COMMANDS_V2_START
public class DemoDrive extends SubsystemBase {
  // COMMANDS_V3_START
  // public class DemoDrive implements Mechanism {
  // COMMANDS_END
  private final DifferentialDrivetrainSim sim =
      DifferentialDrivetrainSim.createKitbotSim(
          KitbotMotor.DUAL_CIM_PER_SIDE, KitbotGearing.RATIO_10P71, KitbotWheelSize.SIX_INCH, null);
  private final DifferentialDrivePoseEstimator poseEstimator =
      new DifferentialDrivePoseEstimator(Rotation2d.ZERO, 0.0, 0.0, Pose2d.ZERO);

  // COMMANDS_V2_START
  @Override
  // COMMANDS_V3_START
  // public DemoDrive() {
  //   // Register periodic method with scheduler
  //   Scheduler.getDefault().addPeriodic(this::periodic);
  // }
  //
  // COMMANDS_END
  public void periodic() {
    sim.update(Constants.loopPeriodSecs);
    poseEstimator.update(sim.getHeading(), sim.getLeftPosition(), sim.getRightPosition());
  }

  /**
   * Drive open loop with percent out.
   *
   * @param xAxis The forward-back axis, where positive is forward.
   * @param zAxis The left-right axis, where positive is left.
   */
  public void run(double xAxis, double zAxis) {
    sim.setInputs((xAxis - zAxis) * 12.0, (xAxis + zAxis) * 12.0);
  }

  /** Returns the latest estimated pose from the pose estimator. */
  @AutoLogOutput(key = "EstimatedPose")
  public Pose2d getPose() {
    return poseEstimator.getEstimatedPosition();
  }

  /** Returns the latest estimated rotation from the pose estimator. */
  public Rotation2d getRotation() {
    return getPose().getRotation();
  }

  /** Adds a new timestamped vision measurement. */
  public void addVisionMeasurement(
      Pose2d visionRobotPoseMeters,
      double timestampSeconds,
      Matrix<N3, N1> visionMeasurementStdDevs) {
    poseEstimator.addVisionMeasurement(
        visionRobotPoseMeters, timestampSeconds, visionMeasurementStdDevs);
  }
}
