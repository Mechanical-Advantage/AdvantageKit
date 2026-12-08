// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import com.studica.frc.Navx;
import java.util.OptionalDouble;
import java.util.Queue;
import org.wpilib.hardware.bus.CANPort;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.units.Units;

/** IO implementation for the NavX 3. */
public class GyroIONavX implements GyroIO {
  private static final CANPort canBus = CANPort.CAN_S2;
  private static final int canId = 1;

  private final Navx navX = new Navx(canId, canBus, (int) Drive.ODOMETRY_FREQUENCY);
  private final Queue<Double> yawPositionQueue;
  private final Queue<Double> yawTimestampQueue;

  public GyroIONavX() {
    yawTimestampQueue = PhoenixOdometryThread.getInstance().makeTimestampQueue();
    yawPositionQueue =
        PhoenixOdometryThread.getInstance()
            .registerSignal(
                () -> {
                  var yaw = navX.getYaw();
                  if (yaw.isPresent()) {
                    return OptionalDouble.of(yaw.get().in(Units.Radians));
                  } else {
                    return OptionalDouble.empty();
                  }
                });
  }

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

    inputs.odometryYawTimestamps =
        yawTimestampQueue.stream().mapToDouble((Double value) -> value).toArray();
    inputs.odometryYawPositions =
        yawPositionQueue.stream()
            .map((Double value) -> Rotation2d.fromRadians(value))
            .toArray(Rotation2d[]::new);
    yawTimestampQueue.clear();
    yawPositionQueue.clear();
  }
}
