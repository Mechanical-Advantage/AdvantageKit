// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;

import com.reduxrobotics.canandgyro.Canandgyro;
import com.reduxrobotics.canandgyro.CanandgyroSettings;
import first.robot.Constants;
import org.wpilib.math.util.UnitConversions;

/** IO implementation for the Boron Canandgyro. */
public class GyroIORedux implements GyroIO {
  private final Canandgyro gyro = new Canandgyro(gyroCanId, gyroCanBus);

  public GyroIORedux() {
    var settings = new CanandgyroSettings();
    settings.setYawFramePeriod(Constants.loopPeriodSecs);
    settings.setAngularVelocityFramePeriod(Constants.loopPeriodSecs);
    gyro.setSettings(settings);
  }

  @Override
  public void updateInputs(GyroIOInputs inputs) {
    inputs.connected = gyro.isConnected();
    inputs.yawPosition = gyro.getRotation2d();
    inputs.yawVelocityRadPerSec = UnitConversions.rotationsToRadians(gyro.getAngularVelocityYaw());
  }
}
