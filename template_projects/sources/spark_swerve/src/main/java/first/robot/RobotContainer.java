// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot;

import com.pathplanner.lib.auto.AutoBuilder; // COMMANDS_V2
import first.robot.commands.DriveCommands;
import first.robot.subsystems.drive.Drive;
import first.robot.subsystems.drive.GyroIOBlank;
import first.robot.subsystems.drive.GyroIOSystemcore;
import first.robot.subsystems.drive.ModuleIOBlank;
import first.robot.subsystems.drive.ModuleIOSim;
import first.robot.subsystems.drive.ModuleIOSpark;
import first.robot.util.OpModeChooser;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.Commands; // COMMANDS_V2
import org.wpilib.command2.button.CommandGamepad; // COMMANDS_V2
import org.wpilib.command2.button.Trigger; // COMMANDS_V2
import org.wpilib.command2.sysid.SysIdRoutine; // COMMANDS_V2
import org.wpilib.hardware.hal.RobotMode;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;

// COMMANDS_V3_START
// import org.wpilib.command3.Command;
// import org.wpilib.command3.Trigger;
// import org.wpilib.command3.button.CommandGamepad;
// import org.wpilib.command3.sysid.SysIdRoutine;
// COMMANDS_END

/**
 * This class is where the bulk of the robot should be declared. Since Command-based is a
 * "declarative" paradigm, very little robot logic should actually be handled in the {@link Robot}
 * periodic methods (other than the scheduler calls). Instead, the structure of the robot (including
 * subsystems, commands, and button mappings) should be declared here.
 */
public class RobotContainer {
  // Subsystems
  private final Drive drive;

  // Controller
  private final CommandGamepad controller = new CommandGamepad(0);

  // Autonomous chooser
  private final OpModeChooser<Command> autoChooser;

  /** The container for the robot. Contains subsystems, OI devices, and commands. */
  public RobotContainer() {
    switch (Constants.currentMode) {
      case REAL:
        // Real robot, instantiate hardware IO implementations
        drive =
            new Drive(
                new GyroIOSystemcore(),
                new ModuleIOSpark(0),
                new ModuleIOSpark(1),
                new ModuleIOSpark(2),
                new ModuleIOSpark(3));
        break;

      case SIM:
        // Sim robot, instantiate physics sim IO implementations
        drive =
            new Drive(
                new GyroIOBlank(),
                new ModuleIOSim(),
                new ModuleIOSim(),
                new ModuleIOSim(),
                new ModuleIOSim());
        break;

      default:
        // Replayed robot, disable IO implementations
        drive =
            new Drive(
                new GyroIOBlank(),
                new ModuleIOBlank(),
                new ModuleIOBlank(),
                new ModuleIOBlank(),
                new ModuleIOBlank());
        break;
    }

    // Set up auto routines
    // COMMANDS_V2_START
    autoChooser = new OpModeChooser<>(RobotMode.AUTONOMOUS, AutoBuilder.buildAutoChooser());
    // COMMANDS_V3_START
    // // TODO: Enable PathPlanner AutoBuilder once PathPlannerLib supports Commands v3
    // autoChooser = new OpModeChooser<>(RobotMode.AUTONOMOUS);
    // autoChooser.addDefault("None", Command.noRequirements(coroutine -> {}).named("None"));
    // COMMANDS_END

    // Set up SysId routines
    autoChooser.add(
        "Drive Wheel Radius Characterization", DriveCommands.wheelRadiusCharacterization(drive));
    autoChooser.add(
        "Drive Simple FF Characterization", DriveCommands.feedforwardCharacterization(drive));
    autoChooser.add(
        "Drive SysId (Quasistatic Forward)",
        drive.sysIdQuasistatic(SysIdRoutine.Direction.FORWARD));
    autoChooser.add(
        "Drive SysId (Quasistatic Reverse)",
        drive.sysIdQuasistatic(SysIdRoutine.Direction.REVERSE));
    autoChooser.add(
        "Drive SysId (Dynamic Forward)", drive.sysIdDynamic(SysIdRoutine.Direction.FORWARD));
    autoChooser.add(
        "Drive SysId (Dynamic Reverse)", drive.sysIdDynamic(SysIdRoutine.Direction.REVERSE));

    // Configure the button bindings
    configureButtonBindings();
  }

  /**
   * Use this method to define your trigger->command mappings. Triggers can be created via the
   * {@link Trigger#Trigger(java.util.function.BooleanSupplier)} constructor with an arbitrary
   * predicate, or via the named factories in CommandGenericHID's subclasses for {@link
   * CommandGamepad Gamepad} gamepads or flight joysticks.
   */
  private void configureButtonBindings() {
    // Disable Gamepad's built-in per-axis deadbands (0.1 by default) so DriveCommands
    // can apply a radial deadband to the left stick without double-deadbanding or
    // snapping near-cardinal inputs to the axes.
    controller.getGamepad().setLeftXDeadband(0.0);
    controller.getGamepad().setLeftYDeadband(0.0);
    controller.getGamepad().setRightXDeadband(0.0);
    controller.getGamepad().setRightYDeadband(0.0);

    // Default command, normal field-relative drive
    drive.setDefaultCommand(
        DriveCommands.joystickDrive(
            drive,
            () -> -controller.getLeftY(),
            () -> -controller.getLeftX(),
            () -> -controller.getRightX()));

    // Lock to 0° when down face button is held
    controller
        .faceDown()
        .whileTrue(
            DriveCommands.joystickDriveAtAngle(
                drive,
                () -> -controller.getLeftY(),
                () -> -controller.getLeftX(),
                () -> Rotation2d.ZERO));

    // Switch to X pattern when the left face button is pressed
    // COMMANDS_V2_START
    controller.faceLeft().onTrue(Commands.runOnce(drive::stopWithX, drive).withName("StopWithX"));
    // COMMANDS_V3_START
    // controller.faceLeft().onTrue(drive.run(coroutine -> drive.stopWithX()).named("StopWithX"));
    // COMMANDS_END

    // Reset gyro to 0° when the right face button is pressed
    // COMMANDS_V2_START
    controller
        .faceRight()
        .onTrue(
            Commands.runOnce(
                    () ->
                        drive.setPose(
                            new Pose2d(drive.getPose().getTranslation(), Rotation2d.ZERO)),
                    drive)
                .ignoringDisable(true)
                .withName("ResetGyro"));
    // COMMANDS_V3_START
    // controller
    //     .faceRight()
    //     .onTrue(
    //         Command.noRequirements(
    //                 coroutine ->
    //                     drive.setPose(
    //                         new Pose2d(drive.getPose().getTranslation(), Rotation2d.ZERO)))
    //             .named("ResetGyro"));
    // COMMANDS_END
  }

  /**
   * Use this to pass the autonomous command to the main {@link Robot} class.
   *
   * @return the command to run in autonomous
   */
  public Command getAutonomousCommand() {
    return autoChooser.get();
  }
}
