// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.superstructure;

import static first.robot.subsystems.superstructure.SuperstructureConstants.intakingFeederVoltage;
import static first.robot.subsystems.superstructure.SuperstructureConstants.intakingIntakeVoltage;
import static first.robot.subsystems.superstructure.SuperstructureConstants.launchingFeederVoltage;
import static first.robot.subsystems.superstructure.SuperstructureConstants.launchingLauncherVoltage;
import static first.robot.subsystems.superstructure.SuperstructureConstants.spinUpFeederVoltage;
import static first.robot.subsystems.superstructure.SuperstructureConstants.spinUpSeconds;

import org.littletonrobotics.junction.Logger;
import org.wpilib.command2.Command;
import org.wpilib.command2.SubsystemBase;

public class Superstructure extends SubsystemBase {
  private final SuperstructureIO io;
  private final SuperstructureIOInputsAutoLogged inputs = new SuperstructureIOInputsAutoLogged();

  public Superstructure(SuperstructureIO io) {
    this.io = io;
  }

  @Override
  public void periodic() {
    io.updateInputs(inputs);
    Logger.processInputs("Superstructure", inputs);
  }

  /** Set the rollers to the values for intaking. */
  public Command intake() {
    return runEnd(
            () -> {
              io.setFeederVoltage(intakingFeederVoltage);
              io.setIntakeLauncherVoltage(intakingIntakeVoltage);
            },
            () -> {
              io.setFeederVoltage(0.0);
              io.setIntakeLauncherVoltage(0.0);
            })
        .withName("Intake");
  }

  /** Set the rollers to the values for ejecting fuel out the intake. */
  public Command eject() {
    return runEnd(
            () -> {
              io.setFeederVoltage(-intakingFeederVoltage);
              io.setIntakeLauncherVoltage(-intakingIntakeVoltage);
            },
            () -> {
              io.setFeederVoltage(0.0);
              io.setIntakeLauncherVoltage(0.0);
            })
        .withName("Eject");
  }

  /** Set the rollers to the values for launching. Spins up before feeding fuel. */
  public Command launch() {
    return run(
            () -> {
              io.setFeederVoltage(spinUpFeederVoltage);
              io.setIntakeLauncherVoltage(launchingLauncherVoltage);
            })
        .withTimeout(spinUpSeconds)
        .andThen(
            run(() -> {
              io.setFeederVoltage(launchingFeederVoltage);
              io.setIntakeLauncherVoltage(launchingLauncherVoltage);
            }))
        .finallyDo(() -> {
          io.setFeederVoltage(0.0);
          io.setIntakeLauncherVoltage(0.0);
        })
        .withName("Launch");
  }
}
