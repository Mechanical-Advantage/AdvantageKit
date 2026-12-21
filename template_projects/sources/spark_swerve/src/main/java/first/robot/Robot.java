// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot;

import com.ctre.phoenix6.SignalLogger;
import com.revrobotics.util.StatusLogger;
import java.util.HashMap; // COMMANDS_V2
import java.util.Map; // COMMANDS_V2
import java.util.function.BiConsumer; // COMMANDS_V2
import org.littletonrobotics.junction.LogFileUtil;
import org.littletonrobotics.junction.LoggedRobot;
import org.littletonrobotics.junction.Logger;
import org.littletonrobotics.junction.networktables.NT4Publisher;
import org.littletonrobotics.junction.wpilog.WPILOGReader;
import org.littletonrobotics.junction.wpilog.WPILOGWriter;
import org.wpilib.command2.Command; // COMMANDS_V2
import org.wpilib.command2.CommandScheduler; // COMMANDS_V2

// COMMANDS_V3_START
// import org.littletonrobotics.junction.AutoLogOutput;
// import org.wpilib.command3.Command;
// import org.wpilib.command3.Scheduler;
// COMMANDS_END

/**
 * The methods in this class are called automatically corresponding to each mode, as described in
 * the LoggedRobot documentation. This class handles logging configuration and global robot
 * lifecycle flow, keeping it isolated from robot-specific subsystems, commands, and bindings in
 * {@link RobotContainer}. If you change the name of this class or the package after creating this
 * project, you must also update the Main.java file in the project.
 */
public class Robot extends LoggedRobot {
  private Command autonomousCommand;
  private RobotContainer robotContainer;

  // COMMANDS_V3_START
  // @AutoLogOutput(key = "Scheduler")
  // private final Scheduler scheduler = Scheduler.getDefault();
  // COMMANDS_END

  public Robot() {
    super(Constants.loopPeriodSecs);

    // Record metadata
    Logger.recordMetadata("ProjectName", BuildConstants.MAVEN_NAME);
    Logger.recordMetadata("BuildDate", BuildConstants.BUILD_DATE);
    Logger.recordMetadata("GitSHA", BuildConstants.GIT_SHA);
    Logger.recordMetadata("GitDate", BuildConstants.GIT_DATE);
    Logger.recordMetadata("GitBranch", BuildConstants.GIT_BRANCH);
    Logger.recordMetadata(
        "GitDirty",
        switch (BuildConstants.DIRTY) {
          case 0 -> "All changes committed";
          case 1 -> "Uncommitted changes";
          default -> "Unknown";
        });

    // Set up data receivers & replay source
    switch (Constants.currentMode) {
      case REAL:
        // Running on a real robot, log to a USB stick ("/U/logs")
        Logger.addDataReceiver(new WPILOGWriter());
        Logger.addDataReceiver(new NT4Publisher());
        Logger.setVendorLogDirectory("/home/systemcore/logs/");
        break;

      case SIM:
        // Running a physics simulator, log to NT
        Logger.addDataReceiver(new NT4Publisher());
        break;

      case REPLAY:
        // Replaying a log, set up replay source
        setUseTiming(false); // Run as fast as possible
        String logPath = LogFileUtil.findReplayLog();
        Logger.setReplaySource(new WPILOGReader(logPath));
        Logger.addDataReceiver(
            new WPILOGWriter(LogFileUtil.addPathSuffix(logPath, "_sim")).withNoCompression());
        break;
    }

    // Start AdvantageKit logger
    Logger.start();

    // Start vendor loggers
    if (Constants.currentMode == Constants.Mode.REAL) {
      StatusLogger.setLogDirectory("/home/systemcore/logs/");
      StatusLogger.start();
      SignalLogger.setPath("/home/systemcore/logs/");
      SignalLogger.start();
    }

    // COMMANDS_V2_START
    // Match CommandScheduler loop overrun timeout to LoggedRobot default (4x loop period)
    // https://docs.advantagekit.org/features/robot-base-classes#loop-overrun-timeouts
    CommandScheduler.getInstance().setPeriod(Constants.loopPeriodSecs * 4.0);

    // Log active commands
    Map<String, Integer> commandCounts = new HashMap<>();
    BiConsumer<Command, Boolean> logCommandFunction =
        (Command command, Boolean active) -> {
          String name = command.getName();
          int count = commandCounts.getOrDefault(name, 0) + (active ? 1 : -1);
          commandCounts.put(name, count);
          Logger.recordOutput("Commands/" + name, count > 0);
        };
    CommandScheduler.getInstance()
        .onCommandInitialize((Command command) -> logCommandFunction.accept(command, true));
    CommandScheduler.getInstance()
        .onCommandFinish((Command command) -> logCommandFunction.accept(command, false));
    CommandScheduler.getInstance()
        .onCommandInterrupt((Command command) -> logCommandFunction.accept(command, false));
    // COMMANDS_END

    // Instantiate our RobotContainer. This will perform all our button bindings,
    // and publish our autonomous OpMode options to the Driver Station.
    robotContainer = new RobotContainer();
  }

  /** This function is called periodically during all modes. */
  @Override
  public void robotPeriodic() {
    // Runs the Scheduler. This is responsible for polling buttons, adding
    // newly-scheduled commands, running already-scheduled commands, removing
    // finished or interrupted commands, and running subsystem periodic() methods.
    // This must be called from the robot's periodic block in order for anything in
    // the Command-based framework to work.
    // COMMANDS_V2_START
    CommandScheduler.getInstance().run();
    // COMMANDS_V3_START
    // scheduler.run();
    // COMMANDS_END
  }

  /** This function is called once when the robot is disabled. */
  @Override
  public void disabledStart() {}

  /** This function is called periodically when disabled. */
  @Override
  public void disabledPeriodic() {}

  /** This autonomous runs the autonomous command selected by your {@link RobotContainer} class. */
  @Override
  public void autonomousStart() {
    autonomousCommand = robotContainer.getAutonomousCommand();

    // schedule the autonomous command (example)
    if (autonomousCommand != null) {
      // COMMANDS_V2_START
      CommandScheduler.getInstance().schedule(autonomousCommand);
      // COMMANDS_V3_START
      // scheduler.schedule(autonomousCommand);
      // COMMANDS_END
    }
  }

  /** This function is called periodically during autonomous. */
  @Override
  public void autonomousPeriodic() {}

  /** This function is called once when teleop is enabled. */
  @Override
  public void teleopStart() {
    // This makes sure that the autonomous stops running when
    // teleop starts running. If you want the autonomous to
    // continue until interrupted by another command, remove
    // this line or comment it out.
    if (autonomousCommand != null) {
      // COMMANDS_V2_START
      autonomousCommand.cancel();
      // COMMANDS_V3_START
      // scheduler.cancel(autonomousCommand);
      // COMMANDS_END
    }
  }

  /** This function is called periodically during operator control. */
  @Override
  public void teleopPeriodic() {}

  /** This function is called once when utility mode is enabled. */
  @Override
  public void utilityStart() {
    // Cancels all running commands at the start of utility mode.
    // COMMANDS_V2_START
    CommandScheduler.getInstance().cancelAll();
    // COMMANDS_V3_START
    // scheduler.cancelAll();
    // COMMANDS_END
  }

  /** This function is called periodically during utility mode. */
  @Override
  public void utilityPeriodic() {}

  /** This function is called once when the robot is first started up. */
  @Override
  public void simulationStart() {}

  /** This function is called periodically whilst in simulation. */
  @Override
  public void simulationPeriodic() {}
}
