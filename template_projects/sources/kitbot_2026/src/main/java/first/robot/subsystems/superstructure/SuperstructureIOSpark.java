// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.superstructure;

import static first.robot.subsystems.superstructure.SuperstructureConstants.*;
import static first.robot.util.SparkUtil.*;

import com.revrobotics.PersistMode;
import com.revrobotics.RelativeEncoder;
import com.revrobotics.ResetMode;
import com.revrobotics.spark.SparkLowLevel.MotorType;
import com.revrobotics.spark.SparkMax;
import com.revrobotics.spark.config.SparkBaseConfig.IdleMode;
import com.revrobotics.spark.config.SparkMaxConfig;
import first.robot.Constants;
import org.wpilib.math.util.UnitConversions;

/**
 * This superstructure implementation is for Spark devices. It defaults to brushless control, but
 * can be easily adapted for a brushed motor. One or more Spark Flexes can be used by swapping
 * relevant instances of "SparkMax" with "SparkFlex".
 */
public class SuperstructureIOSpark implements SuperstructureIO {
  private final SparkMax feeder = new SparkMax(canBus, feederCanId, MotorType.kBrushless);
  private final SparkMax intakeLauncher =
      new SparkMax(canBus, intakeLauncherCanId, MotorType.kBrushless);
  private final RelativeEncoder feederEncoder = feeder.getEncoder();
  private final RelativeEncoder intakeLauncherEncoder = intakeLauncher.getEncoder();

  public SuperstructureIOSpark() {
    int loopPeriodMs = (int) UnitConversions.secondsToMilliseconds(Constants.loopPeriodSecs);

    var feederConfig = new SparkMaxConfig();
    feederConfig
        .idleMode(IdleMode.kBrake)
        .smartCurrentLimit(feederCurrentLimit)
        .voltageCompensation(12.0);
    feederConfig
        .signals
        .primaryEncoderPositionAlwaysOn(true)
        .primaryEncoderPositionPeriodMs(loopPeriodMs)
        .primaryEncoderVelocityAlwaysOn(true)
        .primaryEncoderVelocityPeriodMs(loopPeriodMs)
        .appliedOutputPeriodMs(loopPeriodMs)
        .busVoltagePeriodMs(loopPeriodMs)
        .outputCurrentPeriodMs(loopPeriodMs);
    tryUntilOk(
        5,
        () ->
            feeder.configure(
                feederConfig, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));

    var intakeLauncherConfig = new SparkMaxConfig();
    intakeLauncherConfig
        .idleMode(IdleMode.kBrake)
        .smartCurrentLimit(intakeLauncherCurrentLimit)
        .inverted(true)
        .voltageCompensation(12.0);
    intakeLauncherConfig
        .signals
        .primaryEncoderPositionAlwaysOn(true)
        .primaryEncoderPositionPeriodMs(loopPeriodMs)
        .primaryEncoderVelocityAlwaysOn(true)
        .primaryEncoderVelocityPeriodMs(loopPeriodMs)
        .appliedOutputPeriodMs(loopPeriodMs)
        .busVoltagePeriodMs(loopPeriodMs)
        .outputCurrentPeriodMs(loopPeriodMs);
    tryUntilOk(
        5,
        () ->
            intakeLauncher.configure(
                intakeLauncherConfig,
                ResetMode.kResetSafeParameters,
                PersistMode.kPersistParameters));
  }

  @Override
  public void updateInputs(SuperstructureIOInputs inputs) {
    var feederPosition = feederEncoder.getPosition();
    var feederVelocity = feederEncoder.getVelocity();
    var feederAppliedOutput = feeder.getAppliedOutput();
    var feederBusVoltage = feeder.getBusVoltage();
    var feederCurrentAmps = feeder.getOutputCurrent();

    if (feederPosition.isValid()) {
      inputs.feederPositionRad =
          UnitConversions.rotationsToRadians(feederPosition.get()) / feederMotorReduction;
    }
    if (feederVelocity.isValid()) {
      inputs.feederVelocityRadPerSec =
          UnitConversions.rotationsPerMinuteToRadiansPerSecond(feederVelocity.get())
              / feederMotorReduction;
    }
    if (feederAppliedOutput.isValid() && feederBusVoltage.isValid()) {
      inputs.feederAppliedVolts = feederAppliedOutput.get() * feederBusVoltage.get();
    }
    if (feederCurrentAmps.isValid()) {
      inputs.feederCurrentAmps = feederCurrentAmps.get();
    }

    var intakeLauncherPosition = intakeLauncherEncoder.getPosition();
    var intakeLauncherVelocity = intakeLauncherEncoder.getVelocity();
    var intakeLauncherAppliedOutput = intakeLauncher.getAppliedOutput();
    var intakeLauncherBusVoltage = intakeLauncher.getBusVoltage();
    var intakeLauncherCurrentAmps = intakeLauncher.getOutputCurrent();

    if (intakeLauncherPosition.isValid()) {
      inputs.intakeLauncherPositionRad =
          UnitConversions.rotationsToRadians(intakeLauncherPosition.get())
              / intakeLauncherMotorReduction;
    }
    if (intakeLauncherVelocity.isValid()) {
      inputs.intakeLauncherVelocityRadPerSec =
          UnitConversions.rotationsPerMinuteToRadiansPerSecond(intakeLauncherVelocity.get())
              / intakeLauncherMotorReduction;
    }
    if (intakeLauncherAppliedOutput.isValid() && intakeLauncherBusVoltage.isValid()) {
      inputs.intakeLauncherAppliedVolts =
          intakeLauncherAppliedOutput.get() * intakeLauncherBusVoltage.get();
    }
    if (intakeLauncherCurrentAmps.isValid()) {
      inputs.intakeLauncherCurrentAmps = intakeLauncherCurrentAmps.get();
    }
  }

  @Override
  public void setFeederVoltage(double volts) {
    feeder.setVoltage(volts);
  }

  @Override
  public void setIntakeLauncherVoltage(double volts) {
    intakeLauncher.setVoltage(volts);
  }
}
