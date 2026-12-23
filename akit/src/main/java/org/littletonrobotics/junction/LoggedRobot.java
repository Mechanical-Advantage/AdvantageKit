// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import static org.wpilib.units.Units.Seconds;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import org.wpilib.driverstation.RobotState;
import org.wpilib.framework.IterativeRobotBase;
import org.wpilib.hardware.hal.NotifierJNI;
import org.wpilib.system.RobotController;
import org.wpilib.system.Watchdog;
import org.wpilib.units.measure.Frequency;
import org.wpilib.units.measure.Time;
import org.wpilib.util.UsageReporting;
import org.wpilib.util.WPIUtilJNI;

/**
 * LoggedRobot is the robot base class for a robot with a single periodic loop (no separate OpMode
 * classes). It is the equivalent of WPILib's TimedRobot and should be subclassed by the Robot class
 * in the user program.
 *
 * <p>As with all AdvantageKit robot base classes, custom periodic callbacks are not supported. See
 * the documentation for more details and recommended alternatives.
 */
public class LoggedRobot extends IterativeRobotBase {
  /** Default loop period. */
  public static final double defaultPeriodSecs = 0.02;

  /** Multiplier from the loop period to the default loop overrun timeout. */
  private static final double defaultLoopOverrunMultipler = 4.0;

  private final int notifier = NotifierJNI.createNotifier();
  private final long periodNs;
  private Watchdog watchdog;
  private long nextCycleNs = 0;

  private boolean useTiming = true;

  /** Constructor for LoggedRobot. */
  protected LoggedRobot() {
    this(defaultPeriodSecs);
  }

  /**
   * Constructor for LoggedRobot.
   *
   * @param period Period in seconds.
   */
  protected LoggedRobot(double period) {
    super(period);
    Logger.registerTunableBackend();
    this.periodNs = (long) (period * 1_000_000_000.0);
    NotifierJNI.setNotifierName(notifier, "LoggedRobot");

    try {
      Field watchdogField = IterativeRobotBase.class.getDeclaredField("m_watchdog");
      watchdogField.setAccessible(true);
      watchdog = (Watchdog) watchdogField.get(this);
    } catch (Exception e) {
    }
    if (watchdog != null) {
      watchdog.setTimeout(period * defaultLoopOverrunMultipler);
    }

    UsageReporting.reportUsage("Framework", "AdvantageKit_LoggedRobot");
  }

  /**
   * Constructor for LoggedRobot.
   *
   * @param period The period of the robot loop function.
   */
  protected LoggedRobot(Time period) {
    this(period.in(Seconds));
  }

  /**
   * Constructor for LoggedRobot.
   *
   * @param frequency The frequency of the robot loop function.
   */
  protected LoggedRobot(Frequency frequency) {
    this(frequency.asPeriod());
  }

  @Override
  public void close() {
    NotifierJNI.destroyNotifier(notifier);
    super.close();
  }

  /** Provide an alternate "main loop" via startCompetition(). */
  @Override
  @SuppressWarnings("UnsafeFinalization")
  public void startCompetition() {
    try {
      // Robot init methods
      long initStart = RobotController.getMonotonicTime();
      if (isSimulation()) {
        simulationStart();
      }
      long initEnd =
          RobotController.getMonotonicTime(); // Includes Robot constructor and simulationStart

      // Register auto logged outputs
      AutoLogOutputManager.addObject(this);

      // Save data from init cycle
      Logger.periodicAfterUser(initEnd - initStart, 0);

      // Tell the DS that the robot is ready to be enabled
      System.out.println("********** Robot program startup complete **********");
      RobotState.observeUserProgramStarting();

      // Loop forever, calling the appropriate mode-dependent function
      while (true) {
        if (useTiming) {
          long currentTimeNs = RobotController.getMonotonicTime();
          if (nextCycleNs < currentTimeNs) {
            // Loop overrun, start next cycle immediately
            nextCycleNs = currentTimeNs;
          } else {
            // Wait before next cycle
            NotifierJNI.setNotifierAlarm(notifier, nextCycleNs, 0, true, true);

            try {
              WPIUtilJNI.waitForObject(notifier);
            } catch (InterruptedException ex) {
              Logger.end();
              Thread.currentThread().interrupt();
              break;
            }
          }
          nextCycleNs += periodNs;
        }

        long periodicBeforeStart = RobotController.getMonotonicTime();
        Logger.periodicBeforeUser();
        long userCodeStart = RobotController.getMonotonicTime();
        loopFunc();
        long userCodeEnd = RobotController.getMonotonicTime();

        Logger.periodicAfterUser(userCodeEnd - userCodeStart, userCodeStart - periodicBeforeStart);
      }
    } catch (Exception exception) {
      // Exception thrown, log crash information
      StringWriter stringWriter = new StringWriter();
      exception.printStackTrace(new PrintWriter(stringWriter));
      Logger.periodicAfterUser(0, 0, stringWriter.toString());
      Logger.end();
      throw exception;
    }
  }

  /** Ends the main loop in startCompetition(). */
  @Override
  public void endCompetition() {
    NotifierJNI.destroyNotifier(notifier);
  }

  /**
   * Return the system clock time in nanoseconds for the start of the current loop cycle. This is
   * the same as Timer.getTimestamp() and Logger.getTimestampNanos(), but is stable through a loop.
   * It is updated at the beginning of every loop cycle.
   *
   * @return Robot running time in nanoseconds, as of the start of the current loop cycle.
   */
  public long getLoopStartTime() {
    return Logger.getTimestampNanos();
  }

  /**
   * Sets whether to use standard timing or run as fast as possible.
   *
   * @param useTiming If true, use standard timing. If false, run as fast as possible.
   */
  public void setUseTiming(boolean useTiming) {
    this.useTiming = useTiming;
  }

  /**
   * Sets the timeout before a loop overrun warning is printed to the console. By default, the
   * timeout is 4x the loop period (e.g. 80 ms for a 20 ms loop). Loop times are always logged by
   * AdvantageKit under "/RealOutputs/LoggedRobot".
   *
   * @param timeoutSecs The timeout before a loop overrun warning is printed. This value should
   *     generally be greater than or equal to the loop cycle period.
   */
  public void setLoopOverrunWarningTimeout(double timeoutSecs) {
    if (watchdog != null) {
      watchdog.setTimeout(timeoutSecs);
    }
  }
}
