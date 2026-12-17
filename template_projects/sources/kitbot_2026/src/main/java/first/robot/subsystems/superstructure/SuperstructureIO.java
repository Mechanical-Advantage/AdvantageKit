// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.superstructure;

import org.littletonrobotics.junction.AutoLog;
import org.littletonrobotics.junction.GenerateBlank;

@GenerateBlank
public interface SuperstructureIO {
  @AutoLog
  public static class SuperstructureIOInputs {
    public double feederPositionRad = 0.0;
    public double feederVelocityRadPerSec = 0.0;
    public double feederAppliedVolts = 0.0;
    public double feederCurrentAmps = 0.0;

    public double intakeLauncherPositionRad = 0.0;
    public double intakeLauncherVelocityRadPerSec = 0.0;
    public double intakeLauncherAppliedVolts = 0.0;
    public double intakeLauncherCurrentAmps = 0.0;
  }

  /** Update the set of loggable inputs. */
  public void updateInputs(SuperstructureIOInputs inputs);

  /** Run the feeder at the specified voltage. */
  public void setFeederVoltage(double volts);

  /** Run the intake and launcher at the specified voltage. */
  public void setIntakeLauncherVoltage(double volts);
}
