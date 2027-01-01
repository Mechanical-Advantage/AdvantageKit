// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import org.littletonrobotics.conduit.ConduitApi;
import org.littletonrobotics.junction.inputs.LoggableInputs;
import org.littletonrobotics.junction.mechanism.LoggedMechanism2d;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.framework.RobotBase;
import org.wpilib.hardware.hal.HAL;
import org.wpilib.hardware.power.PowerDistribution;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.system.RobotController;
import org.wpilib.system.Timer;
import org.wpilib.tunable.TunableRegistry;
import org.wpilib.units.Measure;
import org.wpilib.units.Unit;
import org.wpilib.util.Alert;
import org.wpilib.util.Alert.Level;
import org.wpilib.util.UsageReporting;
import org.wpilib.util.WPISerializable;
import org.wpilib.util.protobuf.Protobuf;
import org.wpilib.util.struct.Struct;
import org.wpilib.util.struct.StructSerializable;
import us.hebi.quickbuf.ProtoMessage;

/** Central class for recording and replaying log data. */
public class Logger {
  private static final int receiverQueueCapacity = 2000; // 10s at 200Hz
  private static final int receiverQueueWarningThreshold = (int) (receiverQueueCapacity * 0.2);
  private static final double receiverQueueWarningRiseTime = 3.0;
  private static final double receiverQueueAlertMinTime = 30.0;

  private static boolean running = false;
  private static long cycleCount = 0;
  private static LogTable entry = new LogTable(0);
  private static LogTable outputTable;
  private static String robotBasePrefix = "RobotBase";
  private static Map<String, String> metadata = new HashMap<>();
  private static ConsoleSource console = null;
  private static LoggedTunableBackend tunableBackend = null;
  private static String tunablePrefix = "/Tunables";
  private static final GcStatsCollector gcStatsCollector = new GcStatsCollector();
  private static boolean enableConsole = true;
  private static String vendorLogCaptureDirectory = null;
  private static boolean checkRobotBase = true;

  private static LogReplaySource replaySource;
  private static final BlockingQueue<LogTable> receiverQueue =
      new ArrayBlockingQueue<LogTable>(receiverQueueCapacity);
  private static final ReceiverThread receiverThread = new ReceiverThread(receiverQueue);
  private static boolean receiverQueueFault = false;
  private static double lastReceiverQueueFault = Double.NEGATIVE_INFINITY;
  private static double receiverQueueWarningStart = Double.POSITIVE_INFINITY;
  private static double lastReceiverQueueWarning = Double.NEGATIVE_INFINITY;
  private static final Alert receiverQueueAlert =
      new Alert(
          "AdvantageKit",
          "receiver-queue",
          "Log data receivers are not keeping up, some AdvantageKit data will be lost. If logging with compression, consider lowering the preset or disabling compression.",
          Level.MEDIUM);
  private static final Alert receiverQueueWarningAlert =
      new Alert(
          "AdvantageKit",
          "receiver-queue-warning",
          "Log data receivers are falling behind. If logging with compression, consider lowering the preset or disabling compression.",
          Level.LOW);

  private Logger() {}

  /**
   * Sets the source to use for replaying data. Use null to disable replay. This method only works
   * during setup before starting to log and is disabled on the real robot.
   *
   * @param replaySource The supplier for incoming replay data.
   */
  public static void setReplaySource(LogReplaySource replaySource) {
    if (!running && RobotBase.isSimulation()) {
      Logger.replaySource = replaySource;
    }
  }

  /**
   * Adds a new data receiver to process real or replayed data. This method only works during setup
   * before starting to log.
   *
   * @param dataReceiver The target for outgoing data.
   */
  public static void addDataReceiver(LogDataReceiver dataReceiver) {
    if (!running) {
      receiverThread.addDataReceiver(dataReceiver);
    }
  }

  /**
   * Registers the AdvantageKit tunable backend on the root prefix if it has not already been
   * installed. Called by robot base class constructors before user field initializers run, and as a
   * fallback in {@link #start()}.
   */
  static void registerTunableBackend() {
    if (tunableBackend == null) {
      tunableBackend = new LoggedTunableBackend(NetworkTableInstance.getDefault(), tunablePrefix);
      TunableRegistry.registerBackend("", tunableBackend);
    }
  }

  /**
   * Sets the NetworkTables topic prefix used for WPILib tunables (default {@code "/Tunables"}).
   * This method only works during setup before starting to log.
   *
   * @param prefix The NetworkTables topic prefix (e.g. {@code "/Tunables"} or {@code ""}).
   */
  public static void setTunablePrefix(String prefix) {
    if (!running) {
      tunablePrefix = LoggedTunableBackend.normalizeNtPrefix(prefix);
      if (tunableBackend != null) {
        tunableBackend.setNtPrefix(tunablePrefix);
      }
    }
  }

  /**
   * Records a metadata value. This method only works during setup before starting to log, then data
   * will be recorded during the first cycle.
   *
   * @param key The name used to identify this metadata field.
   * @param value The value of the metadata field.
   */
  public static void recordMetadata(String key, String value) {
    if (!running) {
      metadata.put(key, value);
    }
  }

  /** Disables automatic console capture. */
  public static void disableConsoleCapture() {
    enableConsole = false;
  }

  /**
   * Sets the directory for automatic vendor log capture and enables capture. This method only works
   * during setup before starting to log.
   *
   * <p>You must select an appropriate directory (such as {@code "/home/systemcore/logs/"}) for
   * temporarily staging vendor logs during capture. Vendor logging tools must be initialized AFTER
   * the AdvantageKit logger. Check the AdvantageKit documentation for details.
   *
   * @param directory The directory path.
   */
  public static void setVendorLogDirectory(String directory) {
    if (!running) {
      vendorLogCaptureDirectory = directory;
    }
  }

  /**
   * Disables automatic vendor log capture. This method only works during setup before starting to
   * log.
   */
  public static void disableVendorLogCapture() {
    if (!running) {
      vendorLogCaptureDirectory = null;
    }
  }

  /**
   * Enables automatic power distribution logging for the provided {@link PowerDistribution}
   * instance (REV PDH or original CTRE PDP). This method only works during setup before starting to
   * log.
   *
   * @param powerDistribution The {@link PowerDistribution} instance to log.
   */
  public static void enablePowerDistributionLogging(PowerDistribution powerDistribution) {
    if (!running) {
      LoggedPowerDistribution.setPowerDistribution(powerDistribution);
    }
  }

  /**
   * Returns whether a replay source is currently being used.
   *
   * @return True if a replay source is being used, false otherwise.
   */
  public static boolean hasReplaySource() {
    return replaySource != null;
  }

  /** Collect stats about garbage collection. */
  private static final class GcStatsCollector {
    private List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
    private final long[] lastTimes = new long[gcBeans.size()];
    private final long[] lastCounts = new long[gcBeans.size()];

    public void update() {
      long accumTime = 0;
      long accumCounts = 0;
      for (int i = 0; i < gcBeans.size(); i++) {
        long gcTime = gcBeans.get(i).getCollectionTime();
        long gcCount = gcBeans.get(i).getCollectionCount();
        accumTime += gcTime - lastTimes[i];
        accumCounts += gcCount - lastCounts[i];

        lastTimes[i] = gcTime;
        lastCounts[i] = gcCount;
      }

      recordOutput(robotBasePrefix + "/GCTimeMS", (double) accumTime);
      recordOutput(robotBasePrefix + "/GCCounts", (double) accumCounts);
    }
  }

  /** Starts running the logging system, including any data receivers or the replay source. */
  public static void start() {
    if (!running) {
      running = true;

      // Exit if valid base class not present
      if (checkRobotBase) {
        var stackTrace = Thread.currentThread().getStackTrace();
        boolean isValid = false;
        for (var element : stackTrace) {
          try {
            Class<?> elementClass = Class.forName(element.getClassName());
            if (LoggedOpModeRobot.class.isAssignableFrom(elementClass)) {
              robotBasePrefix = "LoggedOpModeRobot";
              isValid = true;
              break;
            } else if (LoggedRobot.class.isAssignableFrom(elementClass)) {
              robotBasePrefix = "LoggedRobot";
              isValid = true;
              break;
            }
          } catch (ClassNotFoundException e) {
          }
        }
        if (!isValid) {
          DriverStationErrors.reportError(
              "The main robot class must inherit from LoggedRobot or LoggedOpModeRobot when using AdvantageKit. For more details, check the AdvantageKit installation documentation: https://docs.advantagekit.org/getting-started/installation\n\n*** EXITING DUE TO INVALID ADVANTAGEKIT INSTALLATION, SEE ABOVE. ***",
              false);
          System.exit(1);
        }
      }

      // In replay, check that HAL sim extensions are not loaded
      if (replaySource != null) {
        String halSimEnv = System.getenv("HALSIM_EXTENSIONS");
        if (halSimEnv != null && halSimEnv.length() > 0) {
          DriverStationErrors.reportError(
              "All HAL simulation extensions must be disabled when running AdvantageKit replay, including the simulation GUI and DriverStation connection. Check the configuration in \"build.gradle\" and ensure that all checkboxes are disabled in the VSCode simulation popup.\n\n*** EXITING DUE TO INVALID SIMULATION CONFIGURATION, SEE ABOVE. ***",
              false);
          System.exit(1);
        }
      }

      // Report usage and publish version
      UsageReporting.reportUsage("AdvantageKit/Logger", "");
      HAL.publishVersion("AdvantageKit", AdvantageKitVersion.version);

      // Start console capture
      if (enableConsole && console == null) {
        if (RobotBase.isReal()) {
          console = new ConsoleSource.Systemcore();
        } else {
          console = new ConsoleSource.Simulator();
        }
      }

      // Start vendor log capture
      if (!hasReplaySource() && vendorLogCaptureDirectory != null) {
        UsageReporting.reportUsage("AdvantageKit/VendorLogCapture", "");
        VendorLogCapture.start(vendorLogCaptureDirectory);
      }

      // Start power distribution logging
      if (!hasReplaySource() && LoggedPowerDistribution.isEnabled()) {
        LoggedPowerDistribution.start();
      }

      // Start replay source
      if (replaySource != null) {
        replaySource.start();
      }

      // Start tunable backend in live or replay mode
      registerTunableBackend();
      tunableBackend.start(hasReplaySource());

      // Create output table
      if (replaySource == null) {
        outputTable = entry.getSubtable("RealOutputs");
      } else {
        outputTable = entry.getSubtable("ReplayOutputs");
      }
      if (enableConsole) {
        outputTable.setMetadata("Console", "clearEmpty", true);
        outputTable.setMetadata(
            "Console",
            "detail",
            "Standard output (System.out), standard error (System.err), and native console output captured from the robot program.");
      }
      outputTable.setMetadata(
          "Logger/EntryUpdateMS",
          "detail",
          "Time spent updating the active log table timestamp or reading the next replay cycle, in milliseconds.");
      outputTable.setMetadata(
          "Logger/DriverStationMS",
          "detail",
          "Time spent saving Driver Station inputs (or applying them during replay), in milliseconds.");
      outputTable.setMetadata(
          "Logger/TunableInputsMS",
          "detail",
          "Time spent syncing WPILib Tunables inputs with NetworkTables or replay, in milliseconds.");
      outputTable.setMetadata(
          "Logger/ConduitCaptureMS",
          "detail",
          "Time spent capturing native hardware/system data from Conduit, in milliseconds.");
      outputTable.setMetadata(
          "Logger/ConduitSaveMS",
          "detail",
          "Time spent writing SystemStats and PowerDistribution data to the log table, in milliseconds.");
      outputTable.setMetadata(
          "Logger/AutoLogMS",
          "detail",
          "Time spent evaluating @AutoLogOutput fields and methods, in milliseconds.");
      outputTable.setMetadata(
          "Logger/AlertLogMS",
          "detail",
          "Time spent reading active Driver Station alerts into the log table, in milliseconds.");
      outputTable.setMetadata(
          "Logger/RadioLogMS",
          "detail",
          "Time spent recording the latest VH-109 radio status into the log table, in milliseconds.");
      if (vendorLogCaptureDirectory != null) {
        outputTable.setMetadata(
            "Logger/VendorLogMS",
            "detail",
            "Time spent draining captured vendor log chunks into the log table, in milliseconds.");
      }
      outputTable.setMetadata(
          "Logger/ConsoleMS",
          "detail",
          "Time spent capturing System.out and System.err console output, in milliseconds.");
      outputTable.setMetadata(
          "Logger/GCStatsMS",
          "detail",
          "Time spent querying JVM garbage collection statistics, in milliseconds.");
      outputTable.setMetadata(
          "Logger/DataReceivers/QueuedCycles",
          "detail",
          "Number of loop cycles currently queued for background log receivers (max 500; sustained growth indicates slow IO).");
      outputTable.setMetadata(
          robotBasePrefix + "/FullCycleMS",
          "detail",
          "Total execution time of the loop cycle (UserCodeMS + LogPeriodicMS), in milliseconds.");
      outputTable.setMetadata(
          robotBasePrefix + "/UserCodeMS",
          "detail",
          "Execution time of user periodic code during the loop cycle, in milliseconds.");
      outputTable.setMetadata(
          robotBasePrefix + "/LogPeriodicMS",
          "detail",
          "Total execution time of AdvantageKit's periodic work before and after user code, in milliseconds.");
      outputTable.setMetadata(
          robotBasePrefix + "/GCTimeMS",
          "detail",
          "Time spent by the Java garbage collector during the loop cycle, in milliseconds (may include background threads).");
      outputTable.setMetadata(
          robotBasePrefix + "/GCCounts",
          "detail",
          "Number of Java garbage collection cycles that occurred during the loop cycle.");

      // Record metadata
      LogTable metadataTable =
          entry.getSubtable(replaySource == null ? "RealMetadata" : "ReplayMetadata");
      for (Map.Entry<String, String> item : metadata.entrySet()) {
        metadataTable.put(item.getKey(), item.getValue());
      }

      // Start receiver thread
      receiverThread.start();

      // Update RobotController to AdvantageKit timestamp
      RobotController.setTimeSource(Logger::getTimestampNanos);

      // Start first periodic cycle
      periodicBeforeUser();
    }
  }

  /** Ends the logging system, including any data receivers or the replay source. */
  public static void end() {
    if (running) {
      running = false;
      if (console != null) {
        try {
          console.close();
        } catch (Exception e) {
          DriverStationErrors.reportError("[AdvantageKit] Failed to stop console capture.", true);
        }
      }
      if (!hasReplaySource() && vendorLogCaptureDirectory != null) {
        VendorLogCapture.end();
      }
      if (replaySource != null) {
        replaySource.end();
      }
      if (tunableBackend != null) {
        tunableBackend.close();
        tunableBackend = null;
      }
      receiverThread.interrupt();
      try {
        receiverThread.join();
      } catch (InterruptedException e) {
        e.printStackTrace();
      }
      RobotController.setTimeSource(RobotController::getMonotonicTime);
      RobotController.getTime();
    }
  }

  /**
   * Periodic method to be called during the constructor of Robot and each loop cycle. Updates
   * timestamp, replay entry, and dashboard inputs.
   */
  static void periodicBeforeUser() {
    cycleCount++;
    if (running) {
      // Get next entry
      long entryUpdateStart = RobotController.getMonotonicTime();
      if (replaySource == null) {
        synchronized (entry) {
          entry.setTimestampNanos(RobotController.getMonotonicTime());
        }
      } else {
        if (!replaySource.updateTable(entry)) {
          end();
          System.exit(0);
        }
      }

      // Update Driver Station
      long dsStart = RobotController.getMonotonicTime();
      if (hasReplaySource()) {
        LoggedDriverStation.replayFromLog(entry.getSubtable("DriverStation"));
      }

      // Update tunable inputs
      long tunableInputsStart = RobotController.getMonotonicTime();
      if (tunableBackend != null) {
        tunableBackend.updateInputs(entry.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
      }
      long tunableInputsEnd = RobotController.getMonotonicTime();

      // Record timing data
      recordOutput("Logger/EntryUpdateMS", (dsStart - entryUpdateStart) / 1_000_000.0);
      if (hasReplaySource()) {
        recordOutput("Logger/DriverStationMS", (tunableInputsStart - dsStart) / 1_000_000.0);
      }
      recordOutput("Logger/TunableInputsMS", (tunableInputsEnd - tunableInputsStart) / 1_000_000.0);
    }
  }

  /**
   * Periodic method to be called after the constructor of Robot and each loop cycle. Updates
   * default log values and sends data to data receivers. Running this after user code allows IO
   * operations to occur between cycles rather than interferring with the main thread.
   */
  static void periodicAfterUser(long userCodeLength, long periodicBeforeLength) {
    periodicAfterUser(userCodeLength, periodicBeforeLength, null);
  }

  /**
   * Periodic method to be called after the constructor of Robot and each loop cycle. Updates
   * default log values and sends data to data receivers. Running this after user code allows IO
   * operations to occur between cycles rather than interferring with the main thread.
   */
  static void periodicAfterUser(
      long userCodeLength, long periodicBeforeLength, String extraConsoleData) {
    if (running) {
      // Capture conduit data
      ConduitApi conduit = ConduitApi.getInstance();
      long conduitCaptureStart = RobotController.getMonotonicTime();
      conduit.captureData();

      // Update Driver Station
      long dsStart = RobotController.getMonotonicTime();
      if (!hasReplaySource()) {
        LoggedDriverStation.saveToLog(entry.getSubtable("DriverStation"));
      }

      // Save other conduit inputs
      long conduitSaveStart = RobotController.getMonotonicTime();
      if (!hasReplaySource()) {
        LoggedSystemStats.saveToLog(entry.getSubtable("SystemStats"));
        if (LoggedPowerDistribution.isEnabled()) {
          LoggedPowerDistribution.saveToLog(entry.getSubtable("PowerDistribution"));
        }
      }

      // Update automatic outputs from user code
      long autoLogStart = RobotController.getMonotonicTime();
      AutoLogOutputManager.periodic();
      long alertLogStart = RobotController.getMonotonicTime();
      AlertLogger.periodic();
      long radioLogStart = RobotController.getMonotonicTime();
      if (!hasReplaySource()) {
        RadioLogger.periodic(entry.getSubtable("RadioStatus"));
      }
      long vendorLogStart = RobotController.getMonotonicTime();
      if (!hasReplaySource() && vendorLogCaptureDirectory != null) {
        VendorLogCapture.periodic(
            entry,
            receiverQueue.size() < receiverQueueWarningThreshold && !receiverThread.getFileFault());
      }
      long consoleCaptureStart = RobotController.getMonotonicTime();
      if (enableConsole) {
        String consoleData = console.getNewData();
        if (extraConsoleData != null) {
          consoleData += extraConsoleData;
        }
        recordOutput("Console", consoleData.trim());
      }
      long gcStatsStart = RobotController.getMonotonicTime();
      gcStatsCollector.update();
      long gcStatsEnd = RobotController.getMonotonicTime();

      // Record timing data
      recordOutput("Logger/ConduitCaptureMS", (dsStart - conduitCaptureStart) / 1_000_000.0);
      if (!hasReplaySource()) {
        recordOutput("Logger/DriverStationMS", (conduitSaveStart - dsStart) / 1_000_000.0);
      }
      recordOutput("Logger/ConduitSaveMS", (autoLogStart - conduitSaveStart) / 1_000_000.0);
      recordOutput("Logger/AutoLogMS", (alertLogStart - autoLogStart) / 1_000_000.0);
      recordOutput("Logger/AlertLogMS", (radioLogStart - alertLogStart) / 1_000_000.0);
      recordOutput("Logger/RadioLogMS", (vendorLogStart - radioLogStart) / 1_000_000.0);
      if (vendorLogCaptureDirectory != null) {
        recordOutput("Logger/VendorLogMS", (consoleCaptureStart - vendorLogStart) / 1_000_000.0);
      }
      recordOutput("Logger/ConsoleMS", (gcStatsStart - consoleCaptureStart) / 1_000_000.0);
      recordOutput("Logger/GCStatsMS", (gcStatsEnd - gcStatsStart) / 1_000_000.0);
      recordOutput(robotBasePrefix + "/UserCodeMS", userCodeLength / 1_000_000.0);
      long periodicAfterLength = gcStatsEnd - conduitCaptureStart;
      recordOutput(
          robotBasePrefix + "/LogPeriodicMS",
          (periodicBeforeLength + periodicAfterLength) / 1_000_000.0);
      recordOutput(
          robotBasePrefix + "/FullCycleMS",
          (periodicBeforeLength + userCodeLength + periodicAfterLength) / 1_000_000.0);

      // Record receiver thread data
      receiverThread.logOutputs();

      try {
        // Send a copy of the data to the receivers. The original object will be
        // kept and updated with the next timestamp (and new data if replaying).
        if (hasReplaySource()) {
          // When in replay, block the thread if the queue is full to avoid dropping data
          receiverQueue.put(LogTable.clone(entry));
        } else {
          // When not in replay, drop data rather than blocking the main thread
          receiverQueue.add(LogTable.clone(entry));
        }
        receiverQueueFault = false;
      } catch (IllegalStateException exception) {
        receiverQueueFault = true;
        DriverStationErrors.reportError(
            "[AdvantageKit] Capacity of receiver queue exceeded, some data will be lost. If logging with compression, consider lowering the preset or disabling compression.",
            false);
      } catch (InterruptedException e) {
        e.printStackTrace();
      }

      // Update receiver queue alerts
      if (!hasReplaySource()) {
        double now = Timer.getMonotonicTimestamp();
        if (receiverQueueFault) {
          lastReceiverQueueFault = now;
        }
        if (receiverQueue.size() >= receiverQueueWarningThreshold) {
          if (receiverQueueWarningStart == Double.POSITIVE_INFINITY) {
            receiverQueueWarningStart = now;
          }
          if ((now - receiverQueueWarningStart) >= receiverQueueWarningRiseTime) {
            lastReceiverQueueWarning = now;
          }
        } else {
          receiverQueueWarningStart = Double.POSITIVE_INFINITY;
        }

        boolean faultAlertActive = (now - lastReceiverQueueFault) < receiverQueueAlertMinTime;
        boolean warningAlertActive =
            !faultAlertActive && (now - lastReceiverQueueWarning) < receiverQueueAlertMinTime;
        receiverQueueAlert.set(faultAlertActive);
        receiverQueueWarningAlert.set(warningAlertActive);
      }
    }
  }

  /**
   * Advanced hooks for highly custom integration with the Logger class, including use of custom
   * robot base classes. <b>The vast majority of users do not need to interact with this class.</b>
   */
  public static class AdvancedHooks {
    /** Disable the robot base class check. */
    public static void disableRobotBaseCheck() {
      checkRobotBase = false;
    }

    /** Invoke the "before user" periodic method. */
    public static void invokePeriodicBeforeUser() {
      periodicBeforeUser();
    }

    /**
     * Invoke the "after user" periodic method.
     *
     * @param userCodeLength Timestamp information for logging
     * @param periodicBeforeLength Timestamp information for logging
     */
    public static void invokePeriodicAfterUser(long userCodeLength, long periodicBeforeLength) {
      periodicAfterUser(userCodeLength, periodicBeforeLength);
    }

    /**
     * Invoke the "after user" periodic method.
     *
     * @param userCodeLength Timestamp information for logging
     * @param periodicBeforeLength Timestamp information for logging
     * @param extraConsoleData Console information for logging
     */
    public static void invokePeriodicAfterUser(
        long userCodeLength, long periodicBeforeLength, String extraConsoleData) {
      periodicAfterUser(userCodeLength, periodicBeforeLength, extraConsoleData);
    }

    /**
     * Set a custom console source
     *
     * @param console The console source to use
     */
    public static void setConsoleSource(ConsoleSource console) {
      Logger.console = console;
    }

    private AdvancedHooks() {}
  }

  /**
   * Returns the state of the receiver queue fault. This is tripped when the receiver queue fills
   * up, meaning that data is no longer being saved.
   *
   * @return Whether the receiver queue is full.
   */
  public static boolean getReceiverQueueFault() {
    return receiverQueueFault;
  }

  /**
   * Returns the state of the console fault. This is tripped when console log capture fails.
   *
   * @return Whether console log capture has failed.
   */
  public static boolean getConsoleFault() {
    return console != null && console.getFault();
  }

  /**
   * Returns the current timestamp or replayed time based on the current log entry (nanoseconds).
   *
   * @return The timestamp.
   */
  public static long getTimestampNanos() {
    synchronized (entry) {
      if (!running || entry == null) {
        return RobotController.getMonotonicTime();
      } else {
        return entry.getTimestampNanos();
      }
    }
  }

  /**
   * Runs the provided callback function every N loop cycles. This method can be used to update
   * inputs or log outputs at a lower rate than the standard loop cycle.
   *
   * <p><b>Note that this method must be called periodically to continue running the callback
   * function</b>.
   *
   * @param n The number of loop cycles between runs.
   * @param function The function to run.
   */
  public static void runEveryN(int n, Runnable function) {
    if (cycleCount % n == 0) {
      function.run();
    }
  }

  /**
   * Processes a set of inputs, logging them on the real robot or updating them in the simulator.
   * This should be called every loop cycle after updating the inputs from the hardware (if
   * applicable).
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name used to identify this set of inputs.
   * @param inputs The inputs to log or update.
   */
  public static void processInputs(String key, LoggableInputs inputs) {
    if (running) {
      if (replaySource == null) {
        inputs.toLog(entry.getSubtable(key));
      } else {
        inputs.fromLog(entry.getSubtable(key));
      }
    }
  }

  /** Sets a metadata property on an output field. */
  static void setOutputMetadata(String key, String property, Object value) {
    if (running && outputTable != null) {
      outputTable.setMetadata(key, property, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, byte[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, byte[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, boolean value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, BooleanSupplier value) {
    if (running) {
      outputTable.put(key, value.getAsBoolean());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, boolean[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, boolean[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, int value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, IntSupplier value) {
    if (running) {
      outputTable.put(key, value.getAsInt());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, int[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, int[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, long value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, LongSupplier value) {
    if (running) {
      outputTable.put(key, value.getAsLong());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, long[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, long[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, float value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the float value with unit metadata that is compatible with AdvantageScope.
   * The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, float value, Unit unit) {
    if (running) {
      outputTable.put(key, value, unit.name());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the float value with unit metadata that is compatible with AdvantageScope.
   * The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, float value, String unit) {
    if (running) {
      outputTable.put(key, value, unit);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, float[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, float[] value, Unit unit) {
    if (running) {
      outputTable.put(key, value, unit.name());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, float[] value, String unit) {
    if (running) {
      outputTable.put(key, value, unit);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, float[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, double value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, double value, Unit unit) {
    if (running) {
      outputTable.put(key, value, unit.name());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, double value, String unit) {
    if (running) {
      outputTable.put(key, value, unit);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, double[] value, Unit unit) {
    if (running) {
      outputTable.put(key, value, unit.name());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the double value with unit metadata that is compatible with
   * AdvantageScope. The raw value preserves the <b>user-specified unit</b>.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   * @param unit The unit to save as metadata.
   */
  public static void recordOutput(String key, double[] value, String unit) {
    if (running) {
      outputTable.put(key, value, unit);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, DoubleSupplier value) {
    if (running) {
      outputTable.put(key, value.getAsDouble());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, double[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, double[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, String value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, String[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, String[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <E> The enum type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <E extends Enum<E>> void recordOutput(String key, E value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <E> The enum type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <E extends Enum<E>> void recordOutput(String key, E[] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <E> The enum type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <E extends Enum<E>> void recordOutput(String key, E[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the unit value with metadata that is compatible with AdvantageScope. The
   * raw value uses the <b>user-specified unit</b>, not the base unit.
   *
   * @param <U> The unit type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <U extends Unit> void recordOutputMeasure(String key, Measure<U> value) {
    if (running && value != null) {
      // The measure overload of LogTable is intended primarily for input logging and
      // always uses the base unit. Calling the double overload ensures that the
      // user-specified unit is preserved.
      outputTable.put(key, value.magnitude(), value.unit().name());
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method saves the unit value with metadata that is compatible with AdvantageScope. The
   * raw value uses the <b>base unit</b> not the user-specified unit, as arrays must all be logged
   * in the same unit.
   *
   * @param <U> The unit type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <U extends Unit> void recordOutputMeasures(String key, Measure<U>[] value) {
    if (running && value != null) {
      // Because all array indexes must contain the same unit, we will use the measure
      // overload of LogTable and log the base unit.
      outputTable.putMeasures(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * <p>This method serializes a single object as a struct. Example usage: {@code
   * recordOutput("MyPose", Pose2d.struct, new Pose2d())}
   *
   * @param <T> The struct type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param struct The struct serialization object.
   * @param value The value of the field.
   */
  public static <T> void recordOutput(String key, Struct<T> struct, T value) {
    if (running) {
      outputTable.put(key, struct, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes an array of objects as a struct. Example usage: {@code
   * recordOutput("MyPoses", Pose2d.struct, new Pose2d(), new Pose2d()); recordOutput("MyPoses",
   * Pose2d.struct, new Pose2d[] {new Pose2d(), new Pose2d()}); }
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The struct type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param struct The struct serialization object.
   * @param value The value of the field.
   */
  @SuppressWarnings("unchecked")
  public static <T> void recordOutput(String key, Struct<T> struct, T... value) {
    if (running) {
      outputTable.put(key, struct, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The struct type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param struct The struct serialization object.
   * @param value The value of the field.
   */
  public static <T> void recordOutput(String key, Struct<T> struct, T[][] value) {
    if (running) {
      outputTable.put(key, struct, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes a single object as a protobuf. Protobuf should only be used for
   * objects that do not support struct serialization. Example usage: {@code recordOutput("MyPose",
   * Pose2d.proto, new Pose2d())}
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The value type.
   * @param <MessageType> The protobuf message type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param proto The protobuf serialization object.
   * @param value The value of the field.
   */
  public static <T, MessageType extends ProtoMessage<?>> void recordOutput(
      String key, Protobuf<T, MessageType> proto, T value) {
    if (running) {
      outputTable.put(key, proto, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes a single object as a struct or protobuf automatically. Struct is
   * preferred if both methods are supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The object type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <T extends WPISerializable> void recordOutput(String key, T value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes an array of objects as a struct automatically. Top-level protobuf
   * arrays are not supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The object type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  @SuppressWarnings("unchecked")
  public static <T extends StructSerializable> void recordOutput(String key, T... value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes an array of objects as a struct automatically. Top-level protobuf
   * arrays are not supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <T> The object type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <T extends StructSerializable> void recordOutput(String key, T[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes a single object as a struct or protobuf automatically. Struct is
   * preferred if both methods are supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <R> The record type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  @SuppressWarnings("unchecked")
  public static <R extends Record> void recordOutput(String key, R value) {
    if (value instanceof Measure<?> measure) {
      recordOutputMeasure(key, (Measure<Unit>) measure);
      return;
    }
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes an array of objects as a struct automatically. Top-level protobuf
   * arrays are not supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <R> The record type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  @SuppressWarnings("unchecked")
  public static <R extends Record> void recordOutput(String key, R... value) {
    if (value instanceof Measure<?>[] measures) {
      recordOutputMeasures(key, (Measure<Unit>[]) measures);
      return;
    }
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>This method serializes an array of objects as a struct automatically. Top-level protobuf
   * arrays are not supported.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param <R> The record type.
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static <R extends Record> void recordOutput(String key, R[][] value) {
    if (running) {
      outputTable.put(key, value);
    }
  }

  /**
   * Records a single output field for easy access when viewing the log. On the simulator, use this
   * method to record extra data based on the original inputs.
   *
   * <p>The current position of the Mechanism2d is logged once as a set of nested fields. If the
   * position is updated, this method must be called again.
   *
   * <p>This method is <b>not thread-safe</b> and should only be called from the main thread. Check
   * the <a href=
   * "https://docs.advantagekit.org/getting-started/common-issues/multithreading">documentation</a>
   * for details.
   *
   * @param key The name of the field to record. It will be stored under "/RealOutputs" or
   *     "/ReplayOutputs"
   * @param value The value of the field.
   */
  public static void recordOutput(String key, LoggedMechanism2d value) {
    if (running) {
      value.logOutput(outputTable.getSubtable(key));
    }
  }
}
