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
import static org.wpilib.units.Units.Seconds;

import org.littletonrobotics.junction.Logger;
import org.wpilib.command3.Command;
import org.wpilib.command3.Mechanism;
import org.wpilib.command3.Scheduler;

public class Superstructure implements Mechanism {
  private final SuperstructureIO io;
  private final SuperstructureIOInputsAutoLogged inputs = new SuperstructureIOInputsAutoLogged();

  public Superstructure(SuperstructureIO io) {
    this.io = io;

    // Register periodic method with scheduler
    Scheduler.getDefault().addPeriodic(this::periodic);
  }

  public void periodic() {
    io.updateInputs(inputs);
    Logger.processInputs("Superstructure", inputs);
  }

  /** Set the rollers to the values for intaking. */
  public Command intake() {
    return runRepeatedly(
            () -> {
              io.setFeederVoltage(intakingFeederVoltage);
              io.setIntakeLauncherVoltage(intakingIntakeVoltage);
            })
        .whenExited(
            () -> {
              io.setFeederVoltage(0.0);
              io.setIntakeLauncherVoltage(0.0);
            })
        .named("Intake");
  }

  /** Set the rollers to the values for ejecting fuel out the intake. */
  public Command eject() {
    return runRepeatedly(
            () -> {
              io.setFeederVoltage(-intakingFeederVoltage);
              io.setIntakeLauncherVoltage(-intakingIntakeVoltage);
            })
        .whenExited(
            () -> {
              io.setFeederVoltage(0.0);
              io.setIntakeLauncherVoltage(0.0);
            })
        .named("Eject");
  }

  /** Set the rollers to the values for launching. Spins up before feeding fuel. */
  public Command launch() {
    return run(coroutine -> {
          io.setFeederVoltage(spinUpFeederVoltage);
          io.setIntakeLauncherVoltage(launchingLauncherVoltage);
          coroutine.wait(Seconds.of(spinUpSeconds));

          while (true) {
            io.setFeederVoltage(launchingFeederVoltage);
            io.setIntakeLauncherVoltage(launchingLauncherVoltage);
            coroutine.yield();
          }
        })
        .whenExited(
            () -> {
              io.setFeederVoltage(0.0);
              io.setIntakeLauncherVoltage(0.0);
            })
        .named("Launch");
  }
}
