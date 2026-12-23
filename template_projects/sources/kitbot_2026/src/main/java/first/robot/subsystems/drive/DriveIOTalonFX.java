// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;
import static first.robot.util.PhoenixUtil.*;

import com.ctre.phoenix6.BaseStatusSignal;
import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.StatusSignal;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.Follower;
import com.ctre.phoenix6.controls.VelocityVoltage;
import com.ctre.phoenix6.controls.VoltageOut;
import com.ctre.phoenix6.hardware.TalonFX;
import com.ctre.phoenix6.signals.InvertedValue;
import com.ctre.phoenix6.signals.MotorAlignmentValue;
import com.ctre.phoenix6.signals.NeutralModeValue;
import first.robot.Constants;
import org.wpilib.math.util.UnitConversions;
import org.wpilib.units.measure.Angle;
import org.wpilib.units.measure.AngularVelocity;
import org.wpilib.units.measure.Current;
import org.wpilib.units.measure.Voltage;

/** This drive implementation is for Talon FXs driving motors like the Falcon 500 or Kraken X60. */
public class DriveIOTalonFX implements DriveIO {
  private final CANBus canBus = new CANBus(driveCanBus);
  private final TalonFX leftLeader = new TalonFX(leftLeaderCanId, canBus);
  private final TalonFX leftFollower = new TalonFX(leftFollowerCanId, canBus);
  private final TalonFX rightLeader = new TalonFX(rightLeaderCanId, canBus);
  private final TalonFX rightFollower = new TalonFX(rightFollowerCanId, canBus);

  private final StatusSignal<Angle> leftPosition = leftLeader.getPosition();
  private final StatusSignal<AngularVelocity> leftVelocity = leftLeader.getVelocity();
  private final StatusSignal<Voltage> leftAppliedVolts = leftLeader.getMotorVoltage();
  private final StatusSignal<Current> leftLeaderCurrent = leftLeader.getStatorCurrent();
  private final StatusSignal<Current> leftFollowerCurrent = leftFollower.getStatorCurrent();

  private final StatusSignal<Angle> rightPosition = rightLeader.getPosition();
  private final StatusSignal<AngularVelocity> rightVelocity = rightLeader.getVelocity();
  private final StatusSignal<Voltage> rightAppliedVolts = rightLeader.getMotorVoltage();
  private final StatusSignal<Current> rightLeaderCurrent = rightLeader.getStatorCurrent();
  private final StatusSignal<Current> rightFollowerCurrent = rightFollower.getStatorCurrent();

  private VoltageOut voltageRequest = new VoltageOut(0.0);
  private VelocityVoltage velocityRequest = new VelocityVoltage(0.0);

  public DriveIOTalonFX() {
    var config = new TalonFXConfiguration();
    config.CurrentLimits.SupplyCurrentLimit = currentLimit;
    config.CurrentLimits.SupplyCurrentLimitEnable = true;
    config.MotorOutput.NeutralMode = NeutralModeValue.Brake;
    config.Feedback.SensorToMechanismRatio = motorReduction;
    config.Slot0.kP = realKp;
    config.Slot0.kD = realKd;

    config.MotorOutput.Inverted =
        leftInverted ? InvertedValue.Clockwise_Positive : InvertedValue.CounterClockwise_Positive;
    tryUntilOk(5, () -> leftLeader.getConfigurator().apply(config, 0.25));
    tryUntilOk(5, () -> leftFollower.getConfigurator().apply(config, 0.25));

    config.MotorOutput.Inverted =
        rightInverted ? InvertedValue.Clockwise_Positive : InvertedValue.CounterClockwise_Positive;
    tryUntilOk(5, () -> rightLeader.getConfigurator().apply(config, 0.25));
    tryUntilOk(5, () -> rightFollower.getConfigurator().apply(config, 0.25));

    leftFollower.setControl(new Follower(leftLeader.getDeviceID(), MotorAlignmentValue.Aligned));
    rightFollower.setControl(new Follower(rightLeader.getDeviceID(), MotorAlignmentValue.Aligned));

    BaseStatusSignal.setUpdateFrequencyForAll(
        1.0 / Constants.loopPeriodSecs,
        leftPosition,
        leftVelocity,
        leftAppliedVolts,
        leftLeaderCurrent,
        leftFollowerCurrent,
        rightPosition,
        rightVelocity,
        rightAppliedVolts,
        rightLeaderCurrent,
        rightFollowerCurrent);
    leftLeader.optimizeBusUtilization();
    leftFollower.optimizeBusUtilization();
    rightLeader.optimizeBusUtilization();
    rightFollower.optimizeBusUtilization();
  }

  @Override
  public void updateInputs(DriveIOInputs inputs) {
    BaseStatusSignal.refreshAll(
        leftPosition,
        leftVelocity,
        leftAppliedVolts,
        leftLeaderCurrent,
        leftFollowerCurrent,
        rightPosition,
        rightVelocity,
        rightAppliedVolts,
        rightLeaderCurrent,
        rightFollowerCurrent);

    inputs.leftPositionRad = UnitConversions.rotationsToRadians(leftPosition.getValueAsDouble());
    inputs.leftVelocityRadPerSec =
        UnitConversions.rotationsToRadians(leftVelocity.getValueAsDouble());
    inputs.leftAppliedVolts = leftAppliedVolts.getValueAsDouble();
    inputs.leftCurrentAmps =
        new double[] {leftLeaderCurrent.getValueAsDouble(), leftFollowerCurrent.getValueAsDouble()};

    inputs.rightPositionRad = UnitConversions.rotationsToRadians(rightPosition.getValueAsDouble());
    inputs.rightVelocityRadPerSec =
        UnitConversions.rotationsToRadians(rightVelocity.getValueAsDouble());
    inputs.rightAppliedVolts = rightAppliedVolts.getValueAsDouble();
    inputs.rightCurrentAmps =
        new double[] {
          rightLeaderCurrent.getValueAsDouble(), rightFollowerCurrent.getValueAsDouble()
        };
  }

  @Override
  public void setVoltage(double leftVolts, double rightVolts) {
    leftLeader.setControl(voltageRequest.withOutput(leftVolts));
    rightLeader.setControl(voltageRequest.withOutput(rightVolts));
  }

  @Override
  public void setVelocity(
      double leftRadPerSec, double rightRadPerSec, double leftFFVolts, double rightFFVolts) {
    leftLeader.setControl(
        velocityRequest
            .withVelocity(UnitConversions.radiansToRotations(leftRadPerSec))
            .withFeedForward(leftFFVolts));
    rightLeader.setControl(
        velocityRequest
            .withVelocity(UnitConversions.radiansToRotations(rightRadPerSec))
            .withFeedForward(rightFFVolts));
  }
}
