// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import com.ctre.phoenix6.BaseStatusSignal;
import com.ctre.phoenix6.StatusCode;
import com.ctre.phoenix6.StatusSignal;
import com.ctre.phoenix6.configs.ParentConfiguration;
import com.ctre.phoenix6.configs.Pigeon2Configuration;
import com.ctre.phoenix6.configs.Pigeon3Configuration;
import com.ctre.phoenix6.hardware.ParentDevice;
import com.ctre.phoenix6.hardware.Pigeon2;
import com.ctre.phoenix6.hardware.Pigeon3;
import com.ctre.phoenix6.hardware.traits.CommonPigeon;
import first.robot.Constants;
import first.robot.generated.TunerConstants;
import java.util.Queue;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.util.UnitConversions;
import org.wpilib.units.measure.Angle;
import org.wpilib.units.measure.AngularVelocity;

/** IO implementation for Pigeon 2 and Pigeon 3. */
public class GyroIOPigeon implements GyroIO {
  private final CommonPigeon pigeon;
  private final StatusSignal<Angle> yaw;
  private final Queue<Double> yawPositionQueue;
  private final Queue<Double> yawTimestampQueue;
  private final StatusSignal<AngularVelocity> yawVelocity;

  public GyroIOPigeon() {
    ParentConfiguration pigeonConfigs = TunerConstants.DrivetrainConstants.PigeonConfigs;
    switch (TunerConstants.DrivetrainConstants.PigeonType) {
      case Pigeon3 -> {
        Pigeon3 pigeon3 =
            new Pigeon3(TunerConstants.DrivetrainConstants.PigeonId, TunerConstants.kCANBus);
        if (pigeonConfigs instanceof Pigeon3Configuration configs) {
          pigeon3.getConfigurator().apply(configs);
        } else {
          pigeon3.getConfigurator().apply(new Pigeon3Configuration());
        }
        pigeon = pigeon3;
      }
      case Pigeon2 -> {
        Pigeon2 pigeon2 =
            new Pigeon2(TunerConstants.DrivetrainConstants.PigeonId, TunerConstants.kCANBus);
        if (pigeonConfigs instanceof Pigeon2Configuration configs) {
          pigeon2.getConfigurator().apply(configs);
        } else {
          pigeon2.getConfigurator().apply(new Pigeon2Configuration());
        }
        pigeon = pigeon2;
      }
      default ->
          throw new IllegalArgumentException(
              "Unsupported Pigeon type: " + TunerConstants.DrivetrainConstants.PigeonType);
    }

    pigeon.setYaw(0.0);
    yaw = pigeon.getYaw();
    yawVelocity = pigeon.getAngularVelocityZWorld();
    yaw.setUpdateFrequency(Drive.ODOMETRY_FREQUENCY);
    yawVelocity.setUpdateFrequency(1.0 / Constants.loopPeriodSecs);
    if (pigeon instanceof ParentDevice device) {
      device.optimizeBusUtilization();
    }
    yawTimestampQueue = PhoenixOdometryThread.getInstance().makeTimestampQueue();
    yawPositionQueue = PhoenixOdometryThread.getInstance().registerSignal(yaw.clone());
  }

  @Override
  public void updateInputs(GyroIOInputs inputs) {
    inputs.connected = BaseStatusSignal.refreshAll(yaw, yawVelocity).equals(StatusCode.OK);
    inputs.yawPosition = Rotation2d.fromDegrees(yaw.getValueAsDouble());
    inputs.yawVelocityRadPerSec = UnitConversions.degreesToRadians(yawVelocity.getValueAsDouble());

    inputs.odometryYawTimestamps =
        yawTimestampQueue.stream().mapToDouble((Double value) -> value).toArray();
    inputs.odometryYawPositions =
        yawPositionQueue.stream()
            .map((Double value) -> Rotation2d.fromDegrees(value))
            .toArray(Rotation2d[]::new);
    yawTimestampQueue.clear();
    yawPositionQueue.clear();
  }
}
