// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;

import com.studica.frc.Navx;
import first.robot.Constants;
import org.wpilib.units.Units;

/** IO implementation for the NavX 3. */
public class GyroIONavX implements GyroIO {
  private final Navx navX = new Navx(gyroCanId, gyroCanBus, (int) (1.0 / Constants.loopPeriodSecs));

  @Override
  public void updateInputs(GyroIOInputs inputs) {
    var rotation = navX.getRotation2d();
    var velocity = navX.getAngularVelocity();

    inputs.connected = navX.isConnected() && rotation.isPresent() && velocity.isPresent();
    if (rotation.isPresent()) {
      inputs.yawPosition = rotation.get();
    }
    if (velocity.isPresent()) {
      inputs.yawVelocityRadPerSec = velocity.get().z().in(Units.RadiansPerSecond);
    }
  }
}
