// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import com.pathplanner.lib.config.ModuleConfig;
import com.pathplanner.lib.config.RobotConfig;
import org.wpilib.hardware.bus.CANPort;
import org.wpilib.math.system.DCMotor;
import org.wpilib.math.util.UnitConversions;

public class DriveConstants {
  public static final double maxSpeedMetersPerSec = 4.0;
  public static final double trackWidth = UnitConversions.inchesToMeters(26.0);

  // Device CAN configuration
  public static final CANPort gyroCanBus = CANPort.CAN_S2;
  public static final int gyroCanId = 9;

  public static final CANPort driveCanBus = CANPort.CAN_S2;
  public static final int leftLeaderCanId = 1;
  public static final int leftFollowerCanId = 2;
  public static final int rightLeaderCanId = 3;
  public static final int rightFollowerCanId = 4;

  // Motor configuration
  public static final int currentLimit = 60;
  public static final double wheelRadiusMeters = UnitConversions.inchesToMeters(3.0);
  public static final double motorReduction = 10.71;
  public static final boolean leftInverted = false;
  public static final boolean rightInverted = true;
  public static final DCMotor gearbox = DCMotor.getCIM(2);

  // Velocity PID configuration
  public static final double realKp = 0.0;
  public static final double realKd = 0.0;
  public static final double realKs = 0.0;
  public static final double realKv = 0.1;

  public static final double simKp = 0.05;
  public static final double simKd = 0.0;
  public static final double simKs = 0.0;
  public static final double simKv = 0.227;

  // PathPlanner configuration
  public static final double robotMassKg = 74.088;
  public static final double robotMOI = 6.883;
  public static final double wheelCOF = 1.2;
  public static final RobotConfig ppConfig =
      new RobotConfig(
          robotMassKg,
          robotMOI,
          new ModuleConfig(
              wheelRadiusMeters,
              maxSpeedMetersPerSec,
              wheelCOF,
              gearbox.withReduction(motorReduction),
              currentLimit,
              2),
          trackWidth);
}
