// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;
import static first.robot.util.SparkUtil.*;

import com.revrobotics.PersistMode;
import com.revrobotics.RelativeEncoder;
import com.revrobotics.ResetMode;
import com.revrobotics.spark.ClosedLoopSlot;
import com.revrobotics.spark.FeedbackSensor;
import com.revrobotics.spark.SparkClosedLoopController;
import com.revrobotics.spark.SparkClosedLoopController.ArbFFUnits;
import com.revrobotics.spark.SparkLowLevel.ControlType;
import com.revrobotics.spark.SparkLowLevel.MotorType;
import com.revrobotics.spark.SparkMax;
import com.revrobotics.spark.config.SparkBaseConfig.IdleMode;
import com.revrobotics.spark.config.SparkMaxConfig;
import first.robot.Constants;
import org.wpilib.math.util.UnitConversions;

/**
 * This drive implementation is for Spark devices. It defaults to brushless control, but can be
 * easily adapted for brushed motors and external encoders. Spark Flexes can be used by swapping all
 * instances of "SparkMax" with "SparkFlex".
 */
public class DriveIOSpark implements DriveIO {
  private final SparkMax leftLeader =
      new SparkMax(driveCanBus, leftLeaderCanId, MotorType.kBrushless);
  private final SparkMax rightLeader =
      new SparkMax(driveCanBus, rightLeaderCanId, MotorType.kBrushless);
  private final SparkMax leftFollower =
      new SparkMax(driveCanBus, leftFollowerCanId, MotorType.kBrushless);
  private final SparkMax rightFollower =
      new SparkMax(driveCanBus, rightFollowerCanId, MotorType.kBrushless);
  private final RelativeEncoder leftEncoder = leftLeader.getEncoder();
  private final RelativeEncoder rightEncoder = rightLeader.getEncoder();
  private final SparkClosedLoopController leftController = leftLeader.getClosedLoopController();
  private final SparkClosedLoopController rightController = rightLeader.getClosedLoopController();

  public DriveIOSpark() {
    // Create config
    var config = new SparkMaxConfig();
    config.idleMode(IdleMode.kBrake).smartCurrentLimit(currentLimit).voltageCompensation(12.0);
    config.closedLoop.feedbackSensor(FeedbackSensor.kPrimaryEncoder).pid(realKp, 0.0, realKd);
    int loopPeriodMs = (int) UnitConversions.secondsToMilliseconds(Constants.loopPeriodSecs);
    config
        .signals
        .primaryEncoderPositionAlwaysOn(true)
        .primaryEncoderPositionPeriodMs(loopPeriodMs)
        .primaryEncoderVelocityAlwaysOn(true)
        .primaryEncoderVelocityPeriodMs(loopPeriodMs)
        .appliedOutputPeriodMs(loopPeriodMs)
        .busVoltagePeriodMs(loopPeriodMs)
        .outputCurrentPeriodMs(loopPeriodMs);

    // Apply config to leaders
    config.inverted(leftInverted);
    tryUntilOk(
        5,
        () ->
            leftLeader.configure(
                config, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));
    tryUntilOk(5, () -> leftEncoder.setPosition(0.0));

    config.inverted(rightInverted);
    tryUntilOk(
        5,
        () ->
            rightLeader.configure(
                config, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));
    tryUntilOk(5, () -> rightEncoder.setPosition(0.0));

    // Apply config to followers
    config.inverted(leftInverted).follow(leftLeader);
    tryUntilOk(
        5,
        () ->
            leftFollower.configure(
                config, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));
    config.inverted(rightInverted).follow(rightLeader);
    tryUntilOk(
        5,
        () ->
            rightFollower.configure(
                config, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));
  }

  @Override
  public void updateInputs(DriveIOInputs inputs) {
    var leftPosition = leftEncoder.getPosition();
    var leftVelocity = leftEncoder.getVelocity();
    var leftAppliedOutput = leftLeader.getAppliedOutput();
    var leftBusVoltage = leftLeader.getBusVoltage();
    var leftLeaderCurrent = leftLeader.getOutputCurrent();
    var leftFollowerCurrent = leftFollower.getOutputCurrent();

    if (leftPosition.isValid()) {
      inputs.leftPositionRad =
          UnitConversions.rotationsToRadians(leftPosition.get()) / motorReduction;
    }
    if (leftVelocity.isValid()) {
      inputs.leftVelocityRadPerSec =
          UnitConversions.rotationsPerMinuteToRadiansPerSecond(leftVelocity.get()) / motorReduction;
    }
    if (leftAppliedOutput.isValid() && leftBusVoltage.isValid()) {
      inputs.leftAppliedVolts = leftAppliedOutput.get() * leftBusVoltage.get();
    }
    if (leftLeaderCurrent.isValid() && leftFollowerCurrent.isValid()) {
      inputs.leftCurrentAmps = new double[] {leftLeaderCurrent.get(), leftFollowerCurrent.get()};
    }

    var rightPosition = rightEncoder.getPosition();
    var rightVelocity = rightEncoder.getVelocity();
    var rightAppliedOutput = rightLeader.getAppliedOutput();
    var rightBusVoltage = rightLeader.getBusVoltage();
    var rightLeaderCurrent = rightLeader.getOutputCurrent();
    var rightFollowerCurrent = rightFollower.getOutputCurrent();

    if (rightPosition.isValid()) {
      inputs.rightPositionRad =
          UnitConversions.rotationsToRadians(rightPosition.get()) / motorReduction;
    }
    if (rightVelocity.isValid()) {
      inputs.rightVelocityRadPerSec =
          UnitConversions.rotationsPerMinuteToRadiansPerSecond(rightVelocity.get())
              / motorReduction;
    }
    if (rightAppliedOutput.isValid() && rightBusVoltage.isValid()) {
      inputs.rightAppliedVolts = rightAppliedOutput.get() * rightBusVoltage.get();
    }
    if (rightLeaderCurrent.isValid() && rightFollowerCurrent.isValid()) {
      inputs.rightCurrentAmps = new double[] {rightLeaderCurrent.get(), rightFollowerCurrent.get()};
    }
  }

  @Override
  public void setVoltage(double leftVolts, double rightVolts) {
    leftLeader.setVoltage(leftVolts);
    rightLeader.setVoltage(rightVolts);
  }

  @Override
  public void setVelocity(
      double leftRadPerSec, double rightRadPerSec, double leftFFVolts, double rightFFVolts) {
    leftController.setSetpoint(
        UnitConversions.radiansPerSecondToRotationsPerMinute(leftRadPerSec * motorReduction),
        ControlType.kVelocity,
        ClosedLoopSlot.kSlot0,
        leftFFVolts,
        ArbFFUnits.kVoltage);
    rightController.setSetpoint(
        UnitConversions.radiansPerSecondToRotationsPerMinute(rightRadPerSec * motorReduction),
        ControlType.kVelocity,
        ClosedLoopSlot.kSlot0,
        rightFFVolts,
        ArbFFUnits.kVoltage);
  }
}
