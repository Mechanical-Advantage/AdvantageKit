// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.superstructure;

import static first.robot.subsystems.superstructure.SuperstructureConstants.*;

import first.robot.Constants;
import org.wpilib.math.system.DCMotor;
import org.wpilib.math.system.Models;
import org.wpilib.simulation.DCMotorSim;

public class SuperstructureIOSim implements SuperstructureIO {
  private DCMotorSim feederSim =
      new DCMotorSim(
          Models.angularPositionFromPhysicalConstants(
              DCMotor.getCIM(1), 0.004, feederMotorReduction),
          DCMotor.getCIM(1));
  private DCMotorSim intakeLauncherSim =
      new DCMotorSim(
          Models.angularPositionFromPhysicalConstants(
              DCMotor.getCIM(1), 0.004, intakeLauncherMotorReduction),
          DCMotor.getCIM(1));

  private double feederAppliedVolts = 0.0;
  private double intakeLauncherAppliedVolts = 0.0;

  @Override
  public void updateInputs(SuperstructureIOInputs inputs) {
    feederSim.setInputVoltage(feederAppliedVolts);
    feederSim.update(Constants.loopPeriodSecs);

    intakeLauncherSim.setInputVoltage(intakeLauncherAppliedVolts);
    intakeLauncherSim.update(Constants.loopPeriodSecs);

    inputs.feederPositionRad = feederSim.getAngularPosition();
    inputs.feederVelocityRadPerSec = feederSim.getAngularVelocity();
    inputs.feederAppliedVolts = feederAppliedVolts;
    inputs.feederCurrentAmps = Math.abs(feederSim.getMotorCurrent());

    inputs.intakeLauncherPositionRad = intakeLauncherSim.getAngularPosition();
    inputs.intakeLauncherVelocityRadPerSec = intakeLauncherSim.getAngularVelocity();
    inputs.intakeLauncherAppliedVolts = intakeLauncherAppliedVolts;
    inputs.intakeLauncherCurrentAmps = Math.abs(intakeLauncherSim.getMotorCurrent());
  }

  @Override
  public void setFeederVoltage(double volts) {
    feederAppliedVolts = Math.clamp(volts, -12.0, 12.0);
  }

  @Override
  public void setIntakeLauncherVoltage(double volts) {
    intakeLauncherAppliedVolts = Math.clamp(volts, -12.0, 12.0);
  }
}
