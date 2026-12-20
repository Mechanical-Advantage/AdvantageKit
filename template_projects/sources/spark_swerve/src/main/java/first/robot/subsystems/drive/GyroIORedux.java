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
import java.util.OptionalDouble;
import java.util.Queue;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.util.UnitConversions;

/** IO implementation for the Boron Canandgyro. */
public class GyroIORedux implements GyroIO {
  private final Canandgyro gyro = new Canandgyro(gyroCanId, gyroCanBus);

  private final Queue<Double> yawPositionQueue;
  private final Queue<Double> yawTimestampQueue;

  public GyroIORedux() {
    var settings = new CanandgyroSettings();
    settings.setYawFramePeriod(1.0 / odometryFrequency);
    settings.setAngularVelocityFramePeriod(Constants.loopPeriodSecs);
    gyro.setSettings(settings);

    yawTimestampQueue = SparkOdometryThread.getInstance().makeTimestampQueue();
    yawPositionQueue =
        SparkOdometryThread.getInstance()
            .registerSignal(
                () -> {
                  var yawFrame = gyro.getYawFrame();
                  if (gyro.isConnected() && yawFrame.hasData()) {
                    return OptionalDouble.of(yawFrame.getValue());
                  } else {
                    return OptionalDouble.empty();
                  }
                });
  }

  @Override
  public void updateInputs(GyroIOInputs inputs) {
    inputs.connected = gyro.isConnected();
    inputs.yawPosition = gyro.getRotation2d();
    inputs.yawVelocityRadPerSec = UnitConversions.rotationsToRadians(gyro.getAngularVelocityYaw());

    inputs.odometryYawTimestamps =
        yawTimestampQueue.stream().mapToDouble((Double value) -> value).toArray();
    inputs.odometryYawPositions =
        yawPositionQueue.stream()
            .map((Double value) -> Rotation2d.fromRotations(value))
            .toArray(Rotation2d[]::new);
    yawTimestampQueue.clear();
    yawPositionQueue.clear();
  }
}
