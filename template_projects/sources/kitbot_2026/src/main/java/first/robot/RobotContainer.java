// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot;

import com.pathplanner.lib.auto.AutoBuilder; // COMMANDS_V2
import com.pathplanner.lib.auto.NamedCommands; // COMMANDS_V2
import first.robot.commands.DriveCommands;
import first.robot.subsystems.drive.Drive;
import first.robot.subsystems.drive.DriveIOBlank;
import first.robot.subsystems.drive.DriveIOSim;
import first.robot.subsystems.drive.DriveIOSpark;
import first.robot.subsystems.drive.GyroIOBlank;
import first.robot.subsystems.drive.GyroIOSystemcore;
import first.robot.subsystems.superstructure.Superstructure;
import first.robot.subsystems.superstructure.SuperstructureIOBlank;
import first.robot.subsystems.superstructure.SuperstructureIOSim;
import first.robot.subsystems.superstructure.SuperstructureIOSpark;
import first.robot.util.OpModeChooser;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.button.CommandGamepad; // COMMANDS_V2
import org.wpilib.command2.button.Trigger; // COMMANDS_V2
import org.wpilib.command2.sysid.SysIdRoutine; // COMMANDS_V2
import org.wpilib.hardware.hal.RobotMode;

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
  private final Superstructure superstructure;

  // Controller
  private final CommandGamepad controller = new CommandGamepad(0);

  // Autonomous chooser
  private final OpModeChooser<Command> autoChooser;

  /** The container for the robot. Contains subsystems, OI devices, and commands. */
  public RobotContainer() {
    switch (Constants.currentMode) {
      case REAL:
        // Real robot, instantiate hardware IO implementations
        drive = new Drive(new DriveIOSpark(), new GyroIOSystemcore());
        superstructure = new Superstructure(new SuperstructureIOSpark());
        break;

      case SIM:
        // Sim robot, instantiate physics sim IO implementations
        drive = new Drive(new DriveIOSim(), new GyroIOBlank());
        superstructure = new Superstructure(new SuperstructureIOSim());
        break;

      default:
        // Replayed robot, disable IO implementations
        drive = new Drive(new DriveIOBlank(), new GyroIOBlank());
        superstructure = new Superstructure(new SuperstructureIOBlank());
        break;
    }

    // Set up auto routines
    // COMMANDS_V2_START
    NamedCommands.registerCommand(
        "Launch", superstructure.launch().withTimeout(6.0).withName("Launch"));
    autoChooser = new OpModeChooser<>(RobotMode.AUTONOMOUS, AutoBuilder.buildAutoChooser());
    // COMMANDS_V3_START
    // // TODO: Enable PathPlanner AutoBuilder once PathPlannerLib supports Commands v3
    // autoChooser = new OpModeChooser<>(RobotMode.AUTONOMOUS);
    // autoChooser.addDefault("None", Command.noRequirements(coroutine -> {}).named("None"));
    // COMMANDS_END

    // Set up SysId routines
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
    // Default drive command, normal arcade drive
    drive.setDefaultCommand(
        DriveCommands.arcadeDrive(
            drive, () -> -controller.getLeftY(), () -> -controller.getRightX()));

    // Control bindings for superstructure
    controller.leftBumper().whileTrue(superstructure.intake());
    controller.rightBumper().whileTrue(superstructure.launch());
    controller.faceDown().whileTrue(superstructure.eject());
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
