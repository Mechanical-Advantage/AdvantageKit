// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import static first.robot.subsystems.drive.DriveConstants.*;

import com.revrobotics.AbsoluteEncoder;
import com.revrobotics.PersistMode;
import com.revrobotics.RelativeEncoder;
import com.revrobotics.ResetMode;
import com.revrobotics.spark.ClosedLoopSlot;
import com.revrobotics.spark.FeedbackSensor;
import com.revrobotics.spark.SparkBase;
import com.revrobotics.spark.SparkClosedLoopController;
import com.revrobotics.spark.SparkClosedLoopController.ArbFFUnits;
import com.revrobotics.spark.SparkFlex;
import com.revrobotics.spark.SparkLowLevel.ControlType;
import com.revrobotics.spark.SparkLowLevel.MotorType;
import com.revrobotics.spark.SparkMax;
import com.revrobotics.spark.config.SparkBaseConfig.IdleMode;
import com.revrobotics.spark.config.SparkFlexConfig;
import com.revrobotics.spark.config.SparkMaxConfig;
import first.robot.Constants;
import first.robot.util.SparkUtil;
import java.util.Queue;
import org.wpilib.hardware.bus.CANPort;
import org.wpilib.math.filter.Debouncer;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.util.MathUtil;
import org.wpilib.math.util.UnitConversions;

/**
 * Module IO implementation for Spark Flex drive motor controller, Spark Max turn motor controller,
 * and duty cycle absolute encoder.
 */
public class ModuleIOSpark implements ModuleIO {
  private final Rotation2d zeroRotation;

  // Hardware objects
  private final SparkBase driveSpark;
  private final SparkBase turnSpark;
  private final RelativeEncoder driveEncoder;
  private final AbsoluteEncoder turnEncoder;

  // Closed loop controllers
  private final SparkClosedLoopController driveController;
  private final SparkClosedLoopController turnController;

  // Queue inputs from odometry thread
  private final Queue<Double> timestampQueue;
  private final Queue<Double> drivePositionQueue;
  private final Queue<Double> turnPositionQueue;

  // Connection debouncers
  private final Debouncer driveConnectedDebounce =
      new Debouncer(0.5, Debouncer.DebounceType.FALLING);
  private final Debouncer turnConnectedDebounce =
      new Debouncer(0.5, Debouncer.DebounceType.FALLING);

  public ModuleIOSpark(int module) {
    zeroRotation =
        switch (module) {
          case 0 -> frontLeftZeroRotation;
          case 1 -> frontRightZeroRotation;
          case 2 -> backLeftZeroRotation;
          case 3 -> backRightZeroRotation;
          default -> Rotation2d.ZERO;
        };
    var canBus =
        switch (module) {
          case 0 -> frontLeftCanBus;
          case 1 -> frontRightCanBus;
          case 2 -> backLeftCanBus;
          case 3 -> backRightCanBus;
          default -> CANPort.CAN_S0;
        };
    driveSpark =
        new SparkFlex(
            canBus,
            switch (module) {
              case 0 -> frontLeftDriveCanId;
              case 1 -> frontRightDriveCanId;
              case 2 -> backLeftDriveCanId;
              case 3 -> backRightDriveCanId;
              default -> 0;
            },
            MotorType.kBrushless);
    turnSpark =
        new SparkMax(
            canBus,
            switch (module) {
              case 0 -> frontLeftTurnCanId;
              case 1 -> frontRightTurnCanId;
              case 2 -> backLeftTurnCanId;
              case 3 -> backRightTurnCanId;
              default -> 0;
            },
            MotorType.kBrushless);
    driveEncoder = driveSpark.getEncoder();
    turnEncoder = turnSpark.getAbsoluteEncoder();
    driveController = driveSpark.getClosedLoopController();
    turnController = turnSpark.getClosedLoopController();

    // Configure drive motor
    var driveConfig = new SparkFlexConfig();
    driveConfig
        .idleMode(IdleMode.kBrake)
        .smartCurrentLimit(driveMotorCurrentLimit)
        .voltageCompensation(12.0);
    driveConfig
        .closedLoop
        .feedbackSensor(FeedbackSensor.kPrimaryEncoder)
        .pid(driveKp, 0.0, driveKd);
    int loopPeriodMs = (int) UnitConversions.secondsToMilliseconds(Constants.loopPeriodSecs);
    driveConfig
        .signals
        .primaryEncoderPositionAlwaysOn(true)
        .primaryEncoderPositionPeriodMs((int) (1000.0 / odometryFrequency))
        .primaryEncoderVelocityAlwaysOn(true)
        .primaryEncoderVelocityPeriodMs(loopPeriodMs)
        .appliedOutputPeriodMs(loopPeriodMs)
        .busVoltagePeriodMs(loopPeriodMs)
        .outputCurrentPeriodMs(loopPeriodMs);
    SparkUtil.tryUntilOk(
        5,
        () ->
            driveSpark.configure(
                driveConfig, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));
    SparkUtil.tryUntilOk(5, () -> driveEncoder.setPosition(0.0));

    // Configure turn motor
    var turnConfig = new SparkMaxConfig();
    turnConfig
        .inverted(turnInverted)
        .idleMode(IdleMode.kBrake)
        .smartCurrentLimit(turnMotorCurrentLimit)
        .voltageCompensation(12.0);
    turnConfig.absoluteEncoder.inverted(turnEncoderInverted).averageDepth(2);
    turnConfig
        .closedLoop
        .feedbackSensor(FeedbackSensor.kAbsoluteEncoder)
        .positionWrappingEnabled(true)
        .positionWrappingInputRange(0.0, turnEncoderReduction)
        .pid(turnKp, 0.0, turnKd);
    turnConfig
        .signals
        .absoluteEncoderPositionAlwaysOn(true)
        .absoluteEncoderPositionPeriodMs((int) (1000.0 / odometryFrequency))
        .absoluteEncoderVelocityAlwaysOn(true)
        .absoluteEncoderVelocityPeriodMs(loopPeriodMs)
        .appliedOutputPeriodMs(loopPeriodMs)
        .busVoltagePeriodMs(loopPeriodMs)
        .outputCurrentPeriodMs(loopPeriodMs);
    SparkUtil.tryUntilOk(
        5,
        () ->
            turnSpark.configure(
                turnConfig, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters));

    // Create odometry queues
    timestampQueue = SparkOdometryThread.getInstance().makeTimestampQueue();
    drivePositionQueue =
        SparkOdometryThread.getInstance().registerSparkSignal(driveEncoder::getPosition);
    turnPositionQueue =
        SparkOdometryThread.getInstance().registerSparkSignal(turnEncoder::getPosition);
  }

  @Override
  public void updateInputs(ModuleIOInputs inputs) {
    // Update drive inputs
    var drivePosition = driveEncoder.getPosition();
    var driveVelocity = driveEncoder.getVelocity();
    var driveAppliedOutput = driveSpark.getAppliedOutput();
    var driveBusVoltage = driveSpark.getBusVoltage();
    var driveCurrentAmps = driveSpark.getOutputCurrent();

    inputs.driveConnected =
        driveConnectedDebounce.calculate(
            drivePosition.isValid()
                && driveVelocity.isValid()
                && driveAppliedOutput.isValid()
                && driveBusVoltage.isValid()
                && driveCurrentAmps.isValid());
    inputs.drivePositionRad =
        UnitConversions.rotationsToRadians(drivePosition.get()) / driveMotorReduction;
    inputs.driveVelocityRadPerSec =
        UnitConversions.rotationsPerMinuteToRadiansPerSecond(driveVelocity.get())
            / driveMotorReduction;
    inputs.driveAppliedVolts = driveAppliedOutput.get() * driveBusVoltage.get();
    inputs.driveCurrentAmps = driveCurrentAmps.get();

    // Update turn inputs
    var turnPosition = turnEncoder.getPosition();
    var turnVelocity = turnEncoder.getVelocity();
    var turnAppliedOutput = turnSpark.getAppliedOutput();
    var turnBusVoltage = turnSpark.getBusVoltage();
    var turnCurrentAmps = turnSpark.getOutputCurrent();

    inputs.turnConnected =
        turnConnectedDebounce.calculate(
            turnPosition.isValid()
                && turnVelocity.isValid()
                && turnAppliedOutput.isValid()
                && turnBusVoltage.isValid()
                && turnCurrentAmps.isValid());
    inputs.turnPosition =
        Rotation2d.fromRotations(turnPosition.get() / turnEncoderReduction).minus(zeroRotation);
    inputs.turnVelocityRadPerSec =
        UnitConversions.rotationsPerMinuteToRadiansPerSecond(turnVelocity.get())
            / turnEncoderReduction;
    inputs.turnAppliedVolts = turnAppliedOutput.get() * turnBusVoltage.get();
    inputs.turnCurrentAmps = turnCurrentAmps.get();

    // Update odometry inputs
    inputs.odometryTimestamps =
        timestampQueue.stream().mapToDouble((Double value) -> value).toArray();
    inputs.odometryDrivePositionsRad =
        drivePositionQueue.stream()
            .mapToDouble(
                (Double value) -> UnitConversions.rotationsToRadians(value) / driveMotorReduction)
            .toArray();
    inputs.odometryTurnPositions =
        turnPositionQueue.stream()
            .map(
                (Double value) ->
                    Rotation2d.fromRotations(value / turnEncoderReduction).minus(zeroRotation))
            .toArray(Rotation2d[]::new);
    timestampQueue.clear();
    drivePositionQueue.clear();
    turnPositionQueue.clear();
  }

  @Override
  public void setDriveOpenLoop(double output) {
    driveSpark.setVoltage(output);
  }

  @Override
  public void setTurnOpenLoop(double output) {
    turnSpark.setVoltage(output);
  }

  @Override
  public void setDriveVelocity(double velocityRadPerSec) {
    double ffVolts = driveKs * Math.signum(velocityRadPerSec) + driveKv * velocityRadPerSec;
    driveController.setSetpoint(
        UnitConversions.radiansPerSecondToRotationsPerMinute(
            velocityRadPerSec * driveMotorReduction),
        ControlType.kVelocity,
        ClosedLoopSlot.kSlot0,
        ffVolts,
        ArbFFUnits.kVoltage);
  }

  @Override
  public void setTurnPosition(Rotation2d rotation) {
    double setpoint =
        MathUtil.inputModulus(rotation.plus(zeroRotation).getRotations(), 0.0, 1.0)
            * turnEncoderReduction;
    turnController.setSetpoint(setpoint, ControlType.kPosition);
  }
}
