// Copyright (c) 2021-2027 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot;

import static first.robot.subsystems.vision.VisionConstants.*;

import first.robot.subsystems.drive.DemoDrive;
import first.robot.subsystems.vision.Vision;
import first.robot.subsystems.vision.VisionIOBlank;
import first.robot.subsystems.vision.VisionIOLimelight;
import first.robot.subsystems.vision.VisionIOPhotonVisionSim;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.Commands; // COMMANDS_V2
import org.wpilib.command2.button.CommandGamepad; // COMMANDS_V2
import org.wpilib.command2.button.CommandGenericHID; // COMMANDS_V2
import org.wpilib.command2.button.Trigger; // COMMANDS_V2
import org.wpilib.math.controller.PIDController;

// COMMANDS_V3_START
// import org.wpilib.command3.Command;
// import org.wpilib.command3.Trigger;
// import org.wpilib.command3.button.CommandGamepad;
// import org.wpilib.command3.button.CommandGenericHID;
// COMMANDS_END

/**
 * This class is where the bulk of the robot should be declared. Since Command-based is a
 * "declarative" paradigm, very little robot logic should actually be handled in the {@link Robot}
 * periodic methods (other than the scheduler calls). Instead, the structure of the robot (including
 * subsystems, commands, and button mappings) should be declared here.
 */
public class RobotContainer {
  private final Vision vision;

  private final DemoDrive drive = new DemoDrive(); // Demo drive subsystem, sim only
  private final CommandGenericHID keyboard = new CommandGenericHID(0); // Keyboard 0 on port 0

  /** The container for the robot. Contains subsystems, OI devices, and commands. */
  public RobotContainer() {
    switch (Constants.currentMode) {
      case REAL:
        // Real robot, instantiate hardware IO implementations
        vision =
            new Vision(
                drive::addVisionMeasurement,
                drive::getPose,
                new VisionIOLimelight(camera0Name, robotToCamera0, drive::getRotation),
                new VisionIOLimelight(camera1Name, robotToCamera1, drive::getRotation));
        // vision =
        //     new Vision(
        //         drive::addVisionMeasurement,
        //         drive::getPose,
        //         new VisionIOPhotonVision(camera0Name, robotToCamera0),
        //         new VisionIOPhotonVision(camera1Name, robotToCamera1));
        break;

      case SIM:
        // Sim robot, instantiate physics sim IO implementations
        vision =
            new Vision(
                drive::addVisionMeasurement,
                drive::getPose,
                new VisionIOPhotonVisionSim(camera0Name, robotToCamera0, drive::getPose),
                new VisionIOPhotonVisionSim(camera1Name, robotToCamera1, drive::getPose));
        break;

      default:
        // Replayed robot, disable IO implementations
        // (Use same number of dummy implementations as the real robot)
        vision =
            new Vision(
                drive::addVisionMeasurement,
                drive::getPose,
                new VisionIOBlank(),
                new VisionIOBlank());
        break;
    }

    // Configure the button bindings
    configureButtonBindings();
  }

  /**
   * Use this method to define your trigger->command mappings. Triggers can be created via the
   * {@link Trigger#Trigger(java.util.function.BooleanSupplier)} constructor with an arbitrary
   * predicate, or via the named factories in {@link CommandGenericHID}'s subclasses for {@link
   * CommandGamepad Gamepad} gamepads or flight joysticks.
   */
  private void configureButtonBindings() {
    // Joystick drive command
    // COMMANDS_V2_START
    drive.setDefaultCommand(
        Commands.run(
                () -> {
                  drive.run(-keyboard.getRawAxis(1), -keyboard.getRawAxis(0));
                },
                drive)
            .withName("JoystickDrive"));
    // COMMANDS_V3_START
    // drive.setDefaultCommand(
    //     drive
    //         .runRepeatedly(
    //             () -> {
    //               drive.run(-keyboard.getRawAxis(1), -keyboard.getRawAxis(0));
    //             })
    //         .named("JoystickDrive"));
    // COMMANDS_END

    // Auto aim command example
    @SuppressWarnings("resource")
    PIDController aimController = new PIDController(0.2, 0.0, 0.0);
    aimController.enableContinuousInput(-Math.PI, Math.PI);
    // COMMANDS_V2_START
    keyboard
        .button(1)
        .whileTrue(
            Commands.startRun(
                    () -> {
                      aimController.reset();
                    },
                    () -> {
                      drive.run(0.0, aimController.calculate(vision.getTargetX(0).getRadians()));
                    },
                    drive)
                .withName("AutoAim"));
    // COMMANDS_V3_START
    // keyboard
    //     .button(1)
    //     .whileTrue(
    //         drive
    //             .run(
    //                 coroutine -> {
    //                   aimController.reset();
    //                   while (true) {
    //                     drive.run(
    //                         0.0, aimController.calculate(vision.getTargetX(0).getRadians()));
    //                     coroutine.yield();
    //                   }
    //                 })
    //             .named("AutoAim"));
    // COMMANDS_END
  }

  /**
   * Use this to pass the autonomous command to the main {@link Robot} class.
   *
   * @return the command to run in autonomous
   */
  public Command getAutonomousCommand() {
    // COMMANDS_V2_START
    return Commands.none().withName("None");
    // COMMANDS_V3_START
    // return Command.noRequirements(coroutine -> {}).named("None");
    // COMMANDS_END
  }
}
