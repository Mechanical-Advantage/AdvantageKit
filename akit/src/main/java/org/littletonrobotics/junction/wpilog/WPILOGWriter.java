// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Random;
import org.littletonrobotics.junction.LogDataReceiver;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.littletonrobotics.junction.LogTable.LoggableType;
import org.littletonrobotics.junction.Logger;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.driverstation.MatchType;
import org.wpilib.framework.RobotBase;
import org.wpilib.system.RobotController;
import org.wpilib.util.Alert;
import org.wpilib.util.Alert.Level;
import org.wpilib.util.UsageReporting;

/** Records log values to a WPILOG file. */
public class WPILOGWriter implements LogDataReceiver {
  // Wait several seconds after DS attached to ensure time is updated
  private static final double timestampUpdateDelayNs = 5_000_000_000L;
  private static final long flushPeriodNs = 250_000_000L;
  private static final long mountCheckPeriodNs = 250_000_000L;
  private static final long mountTimeoutNs = 15_000_000_000L;
  private static final String defaultPathRobot = "/U/logs";
  private static final String defaultPathSim = "logs";
  private static final DateTimeFormatter timeFormatter =
      DateTimeFormatter.ofPattern("yy-MM-dd_HH-mm-ss");
  private static final String advantageScopeFileName = "ascope-log-path.txt";
  private static final String defaultMetadataJson =
      LogMetadataUtil.toJson(Map.of("source", "AdvantageKit"));
  private static final String timestampMetadataJson =
      LogMetadataUtil.toJson(
          Map.of(
              "source",
              "AdvantageKit",
              "unit",
              "nanoseconds",
              "detail",
              "Monotonic timestamp at the start of each robot loop cycle (synchronized across robot code and replay)."));

  private final String folder;
  private final String baseFilename;
  private String filename;
  private final Optional<String> usbPrefix;
  private final String randomIdentifier;
  private OptionalLong dsAttachedTime;
  private OptionalInt xzPreset = OptionalInt.of(LZMA2Options.PRESET_MIN);
  private AdvantageScopeOpenBehavior openBehavior = AdvantageScopeOpenBehavior.AUTO;

  private WPILOGEncoder wpilogEncoder;
  private QueuedOutputStream queuedOutputStream;
  private FileOutputStream fileOutputStream; // Only used on real robots

  private final boolean autoRename;
  private boolean renameFailed = false;
  private LocalDateTime logDate;
  private String logMatchText = "";

  private boolean isStarted = false;
  private volatile boolean isOpen = false;
  private boolean waitingForMount = false;
  private long mountWaitStartTime = 0;
  private long lastMountCheckTimestamp = 0;
  private LogTable lastTable;
  private int timestampID;
  private long lastFlushTimestamp = 0;
  private Map<String, Integer> entryIDs;
  private Map<String, LoggableType> entryTypes;
  private Map<String, String> entryMetadata;

  private volatile boolean failedFault = false;
  private static final Alert failedAlert =
      new Alert(
          "AdvantageKit",
          "wpilog-failed",
          "Failed to start WPILOG logging, no data will be saved.",
          Level.MEDIUM);

  /**
   * Create a new WPILOGWriter for writing to a ".wpilog" or ".wpilogxz" file.
   *
   * @param path Path to log file or folder. If only a folder is provided, the filename will be
   *     generated based on the current time and match number (if applicable).
   */
  public WPILOGWriter(String path) {
    // Create random identifier
    Random random = new Random();
    StringBuilder randomIdentifierBuilder = new StringBuilder();
    for (int i = 0; i < 4; i++) {
      randomIdentifierBuilder.append(String.format("%04x", random.nextInt(0x10000)));
    }
    randomIdentifier = randomIdentifierBuilder.toString();

    // Set up folder, base filename, and default compression
    if (path.endsWith(".wpilog") || path.endsWith(".wpilogxz")) {
      File pathFile = new File(path);
      folder = USBDriveUtil.normalizeUSBPath(pathFile.getParent());
      String rawFilename = pathFile.getName();
      if (rawFilename.endsWith(".wpilogxz")) {
        baseFilename = rawFilename.substring(0, rawFilename.length() - ".wpilogxz".length());
      } else {
        baseFilename = rawFilename.substring(0, rawFilename.length() - ".wpilog".length());
        xzPreset = OptionalInt.empty();
      }
      autoRename = false;
    } else {
      folder = USBDriveUtil.normalizeUSBPath(path);
      baseFilename = "akit_" + randomIdentifier;
      autoRename = true;
    }
    usbPrefix = USBDriveUtil.getUSBDrivePrefix(folder);
  }

  /**
   * Create a new WPILOGWriter for writing to a ".wpilog" or ".wpilogxz" file.
   *
   * <p>The logs will be saved to "/U/logs" on the robot and "logs" in sim. The filename will be
   * generated based on the current time and match number (if applicable).
   */
  public WPILOGWriter() {
    this(RobotBase.isSimulation() ? defaultPathSim : defaultPathRobot);
  }

  /**
   * Set the XZ compression preset to use when writing the log file. Check the AdvantageKit
   * documentation for details.
   *
   * <p>This method must be called before starting the AdvantageKit logger, otherwise it will have
   * no effect.
   *
   * @param preset The preset to use. Must be between 0 and 9, inclusive.
   * @return This WPILOGWriter instance, for chaining.
   */
  public WPILOGWriter withXZCompressionPreset(int preset) {
    if (preset < LZMA2Options.PRESET_MIN || preset > LZMA2Options.PRESET_MAX) {
      preset = Math.clamp(preset, LZMA2Options.PRESET_MIN, LZMA2Options.PRESET_MAX);
      DriverStationErrors.reportWarning(
          "[AdvantageKit] XZ compression preset must be between "
              + LZMA2Options.PRESET_MIN
              + " and "
              + LZMA2Options.PRESET_MAX
              + ". Clamping to "
              + preset
              + ".",
          false);
    }
    if (!isStarted) {
      xzPreset = OptionalInt.of(preset);
    }
    return this;
  }

  /**
   * Disable XZ compression when writing the log file.
   *
   * <p>This method must be called before starting the AdvantageKit logger, otherwise it will have
   * no effect.
   *
   * @return This WPILOGWriter instance, for chaining.
   */
  public WPILOGWriter withNoCompression() {
    if (!isStarted) {
      xzPreset = OptionalInt.empty();
    }
    return this;
  }

  /**
   * Set the behavior to use when sending the log file to AdvantageScope after the robot program
   * exits in simulation.
   *
   * @param openBehavior The open behavior. See {@link
   *     org.littletonrobotics.junction.wpilog.WPILOGWriter.AdvantageScopeOpenBehavior
   *     AdvantageScopeOpenBehavior} for details.
   * @return This WPILOGWriter instance, for chaining.
   */
  public WPILOGWriter withAdvantageScopeOpenBehavior(AdvantageScopeOpenBehavior openBehavior) {
    this.openBehavior = openBehavior;
    return this;
  }

  private static void syncDirectory(String dirPath) {
    if (dirPath == null) {
      return;
    }
    try (FileChannel dirChannel = FileChannel.open(Path.of(dirPath), StandardOpenOption.READ)) {
      dirChannel.force(true);
    } catch (Exception ignored) {
    }
  }

  public void start() {
    isStarted = true;
    filename = baseFilename + getExtension();

    // Publish usage reporting
    UsageReporting.reportUsage(
        "AdvantageKit/WPILOGWriter", usbPrefix.isPresent() ? "USB" : "Onboard");
    if (xzPreset.isPresent()) {
      UsageReporting.reportUsage(
          "AdvantageKit/WPILOGWriter/XZ", Integer.toString(xzPreset.getAsInt()));
    }

    // Reset data
    lastTable = new LogTable(0);
    entryIDs = new HashMap<>();
    entryTypes = new HashMap<>();
    entryMetadata = new HashMap<>();
    logDate = null;
    logMatchText = null;

    // Create encoder and initialize log
    try {
      queuedOutputStream = new QueuedOutputStream();
      OutputStream compressionStream = queuedOutputStream;
      if (xzPreset.isPresent()) {
        compressionStream =
            new XZOutputStream(queuedOutputStream, new LZMA2Options(xzPreset.getAsInt()));
      }
      wpilogEncoder = new WPILOGEncoder(compressionStream);
      wpilogEncoder.writeHeader(WPILOGConstants.extraHeader);
      timestampID =
          wpilogEncoder.startEntry(
              timestampKey, LoggableType.Integer.getWPILOGType(), timestampMetadataJson, 0);
    } catch (IOException e) {
      e.printStackTrace();
      failedFault = true;
      failedAlert.set(true);
      return;
    }

    // Open log file or wait for USB mount
    if (usbPrefix.isPresent() && !USBDriveUtil.isUSBMounted(usbPrefix.get())) {
      waitingForMount = true;
      mountWaitStartTime = RobotController.getMonotonicTime();
      lastMountCheckTimestamp = 0;
      System.out.println(
          "[AdvantageKit] Waiting for USB drive to mount before opening log at \""
              + folder
              + "\"...");
    } else {
      openLogFile();
    }
  }

  private String getExtension() {
    return xzPreset.isPresent() ? ".wpilogxz" : ".wpilog";
  }

  private void openLogFile() {
    // Create folder if necessary
    if (folder != null) {
      File logFolder = new File(folder);
      if (!logFolder.exists()) {
        logFolder.mkdirs();
      }
    }

    // Delete log if it already exists
    File logFile = folder == null ? new File(filename) : new File(folder, filename);
    if (logFile.exists()) {
      logFile.delete();
    }

    // Create new log
    String logPath =
        folder == null ? filename : FileSystems.getDefault().getPath(folder, filename).toString();
    System.out.println(
        "[AdvantageKit] Logging to \""
            + logPath
            + "\""
            + (xzPreset.isPresent() ? " with XZ compression" : ""));
    try {
      OutputStream fileStream;
      if (RobotBase.isReal()) {
        fileOutputStream = new FileOutputStream(logPath);
        fileStream = fileOutputStream;
      } else {
        // Unlike FileOutputStream, this allows renaming the open file on Windows
        fileStream = Files.newOutputStream(Path.of(logPath));
      }
      queuedOutputStream.setFileStream(new BufferedOutputStream(fileStream));
      syncDirectory(folder);
    } catch (IOException | InvalidPathException e) {
      DriverStationErrors.reportError(
          "[AdvantageKit] Failed to open output log file, no data will be saved.", true);
      try {
        queuedOutputStream.close();
      } catch (IOException ignored) {
      }
      waitingForMount = false;
      failedFault = true;
      failedAlert.set(true);
      return;
    }

    isOpen = true;
    waitingForMount = false;
  }

  public void end() {
    if (waitingForMount) {
      waitingForMount = false;
      try {
        queuedOutputStream.close();
      } catch (IOException ignored) {
      }
      isStarted = false;
      return;
    }

    if (!isOpen) {
      return;
    }

    try {
      // Mark the log as closed so that replay includes the last cycle
      Map<String, Object> timestampMetadata =
          new LinkedHashMap<>(LogMetadataUtil.fromJson(timestampMetadataJson));
      timestampMetadata.put(WPILOGConstants.completeProperty, true);
      wpilogEncoder.setMetadata(
          timestampID, LogMetadataUtil.toJson(timestampMetadata), lastTable.getTimestampNanos());

      wpilogEncoder.flush();
      if (fileOutputStream != null) {
        fileOutputStream.getFD().sync();
      }
      syncDirectory(folder);
      wpilogEncoder.close();
    } catch (IOException e) {
    }

    // Send log path to AdvantageScope
    boolean shouldOpen =
        switch (openBehavior) {
          case ALWAYS -> RobotBase.isSimulation();
          case AUTO -> RobotBase.isSimulation() && Logger.hasReplaySource();
          case NEVER -> false;
        };
    if (shouldOpen) {
      try {
        String fullLogPath =
            folder == null
                ? FileSystems.getDefault().getPath(filename).normalize().toAbsolutePath().toString()
                : FileSystems.getDefault()
                    .getPath(folder, filename)
                    .normalize()
                    .toAbsolutePath()
                    .toString();
        Path advantageScopeTempPath =
            Paths.get(System.getProperty("java.io.tmpdir"), advantageScopeFileName);
        PrintWriter writer = new PrintWriter(advantageScopeTempPath.toString(), "UTF-8");
        writer.println(fullLogPath);
        writer.close();
        System.out.println("[AdvantageKit] Log sent to AdvantageScope.");
      } catch (Exception e) {
        DriverStationErrors.reportError(
            "[AdvantageKit] Failed to send log to AdvantageScope.", false);
      }
    }
    isStarted = false;
  }

  public void putTable(LogTable table) {
    if (waitingForMount) {
      long now = RobotController.getMonotonicTime();
      if (now - lastMountCheckTimestamp > mountCheckPeriodNs) {
        lastMountCheckTimestamp = now;
        if (USBDriveUtil.isUSBMounted(usbPrefix.get())) {
          openLogFile();
        } else if (now - mountWaitStartTime > mountTimeoutNs) {
          waitingForMount = false;
          try {
            queuedOutputStream.close();
          } catch (IOException ignored) {
          }
          DriverStationErrors.reportWarning(
              "[AdvantageKit] Timed out waiting for USB drive at \""
                  + folder
                  + "\", no data will be saved.",
              false);
          failedFault = true;
          failedAlert.set(true);
          return;
        }
      }
    }

    // Exit if log not open and not waiting for mount
    if (!isOpen && !waitingForMount) return;

    // Auto rename
    if (autoRename) {

      // Update timestamp
      if (logDate == null) {
        if ((table.get("DriverStation/DSAttached", false)
                && table.get("SystemStats/EpochTimeValid", false))
            || RobotBase.isSimulation()) {
          if (dsAttachedTime == null) {
            dsAttachedTime = OptionalLong.of(RobotController.getMonotonicTime());
          } else if (RobotController.getMonotonicTime() - dsAttachedTime.getAsLong()
                  > timestampUpdateDelayNs
              || RobotBase.isSimulation()) {
            logDate = LocalDateTime.now();
          }
        } else {
          dsAttachedTime = null;
        }
      }

      // Update match text
      boolean fmsAttached = table.get("DriverStation/FMSAttached", false);
      if (fmsAttached) {
        StringBuilder matchTextBuilder = new StringBuilder();
        String eventName = table.get("DriverStation/EventName", "").toLowerCase();
        if (eventName.length() > 0) {
          matchTextBuilder.append("_");
          matchTextBuilder.append(eventName);
        }
        MatchType matchType;
        switch (table.get("DriverStation/MatchType", 0)) {
          case 1:
            matchType = MatchType.PRACTICE;
            break;
          case 2:
            matchType = MatchType.QUALIFICATION;
            break;
          case 3:
            matchType = MatchType.ELIMINATION;
            break;
          default:
            matchType = MatchType.NONE;
            break;
        }
        if (matchType != MatchType.NONE) {
          switch (matchType) {
            case PRACTICE:
              matchTextBuilder.append("_p");
              break;
            case QUALIFICATION:
              matchTextBuilder.append("_q");
              break;
            case ELIMINATION:
              matchTextBuilder.append("_e");
              break;
            default:
              break;
          }
          matchTextBuilder.append(table.get("DriverStation/MatchNumber", 0));
        }
        logMatchText = matchTextBuilder.toString();
      }

      // Update filename
      if (isOpen) {
        StringBuilder newFilenameBuilder = new StringBuilder();
        newFilenameBuilder.append("akit_");
        if (logDate == null) {
          newFilenameBuilder.append(randomIdentifier);
        } else {
          newFilenameBuilder.append(timeFormatter.format(logDate));
        }
        if (logMatchText != null) {
          newFilenameBuilder.append(logMatchText);
        }
        newFilenameBuilder.append(getExtension());
        String newFilename = newFilenameBuilder.toString();
        if (!newFilename.equals(filename)) {
          String logPath =
              folder == null
                  ? newFilename
                  : FileSystems.getDefault().getPath(folder, newFilename).toString();

          File fileA = folder == null ? new File(filename) : new File(folder, filename);
          File fileB = folder == null ? new File(newFilename) : new File(folder, newFilename);
          if (fileA.renameTo(fileB)) {
            System.out.println("[AdvantageKit] Renamed log to \"" + logPath + "\"");
            filename = newFilename;
            renameFailed = false;
          } else if (!renameFailed) {
            // Another program may be using the file. Retry every cycle, but only warn once.
            renameFailed = true;
            DriverStationErrors.reportWarning(
                "[AdvantageKit] Failed to rename log to \"" + logPath + "\", will keep trying.",
                false);
          }
        }
      }
    }

    try {
      // Save timestamp
      wpilogEncoder.appendInteger(
          timestampID, table.getTimestampNanos(), table.getTimestampNanos());

      // Get new and old data
      Map<String, LogValue> newMap = table.getAll(false);
      Map<String, LogValue> oldMap = lastTable.getAll(false);

      // Encode fields
      Map<String, Map<String, Object>> allMetadata = table.getAllMetadata(false);
      for (Map.Entry<String, LogValue> field : newMap.entrySet()) {

        // Check if field should be updated
        LoggableType type = field.getValue().type;
        String unit = field.getValue().unitStr;
        String metadata = buildMetadataJson(allMetadata.get(field.getKey()), unit);
        boolean appendData = false;
        if (!entryIDs.containsKey(field.getKey())) { // New field
          entryIDs.put(
              field.getKey(),
              wpilogEncoder.startEntry(
                  field.getKey(),
                  field.getValue().getWPILOGType(),
                  metadata,
                  table.getTimestampNanos()));
          entryTypes.put(field.getKey(), type);
          entryMetadata.put(field.getKey(), metadata);
          appendData = true;
        } else {
          // Check if metadata changed
          if (!metadata.equals(entryMetadata.get(field.getKey()))) {
            wpilogEncoder.setMetadata(
                entryIDs.get(field.getKey()), metadata, table.getTimestampNanos());
            entryMetadata.put(field.getKey(), metadata);
          }
          if (!field.getValue().equals(oldMap.get(field.getKey())) // Updated field
              || isChildLogChunk(field.getValue())) {
            appendData = true;
          }
        }

        // Append data
        if (appendData) {
          int id = entryIDs.get(field.getKey());

          // Add field value
          switch (field.getValue().type) {
            case Raw:
              wpilogEncoder.appendRaw(id, field.getValue().getRaw(), table.getTimestampNanos());
              break;
            case Boolean:
              wpilogEncoder.appendBoolean(
                  id, field.getValue().getBoolean(), table.getTimestampNanos());
              break;
            case Integer:
              wpilogEncoder.appendInteger(
                  id, field.getValue().getInteger(), table.getTimestampNanos());
              break;
            case Float:
              wpilogEncoder.appendFloat(id, field.getValue().getFloat(), table.getTimestampNanos());
              break;
            case Double:
              wpilogEncoder.appendDouble(
                  id, field.getValue().getDouble(), table.getTimestampNanos());
              break;
            case String:
              wpilogEncoder.appendString(
                  id, field.getValue().getString(), table.getTimestampNanos());
              break;
            case BooleanArray:
              wpilogEncoder.appendBooleanArray(
                  id, field.getValue().getBooleanArray(), table.getTimestampNanos());
              break;
            case IntegerArray:
              wpilogEncoder.appendIntegerArray(
                  id, field.getValue().getIntegerArray(), table.getTimestampNanos());
              break;
            case FloatArray:
              wpilogEncoder.appendFloatArray(
                  id, field.getValue().getFloatArray(), table.getTimestampNanos());
              break;
            case DoubleArray:
              wpilogEncoder.appendDoubleArray(
                  id, field.getValue().getDoubleArray(), table.getTimestampNanos());
              break;
            case StringArray:
              wpilogEncoder.appendStringArray(
                  id, field.getValue().getStringArray(), table.getTimestampNanos());
              break;
          }
        }
      }

      // Flush to disk
      if (isOpen && table.getTimestampNanos() - lastFlushTimestamp > flushPeriodNs) {
        lastFlushTimestamp = table.getTimestampNanos();
        wpilogEncoder.flush();
        if (fileOutputStream != null) {
          fileOutputStream.getFD().sync();
        }
        syncDirectory(folder);
      }
    } catch (IOException e) {
      e.printStackTrace();
      isOpen = false;
      waitingForMount = false;
      failedFault = true;
      failedAlert.set(true);
    }

    // Update last table
    lastTable = table;
  }

  /** Returns whether a value is a chunk of a child log (e.g. a vendor log) */
  private static boolean isChildLogChunk(LogValue value) {
    return value.type == LoggableType.Raw
        && value.getWPILOGType().startsWith("log:")
        && value.getRaw().length > 0;
  }

  /**
   * Returns the state of the general "failed" fault. This is tripped when the log file fails to
   * open due to a general IO error or USB timeout.
   *
   * @return Whether the fault is active.
   */
  public boolean getFailedFault() {
    return failedFault;
  }

  @Override
  public boolean getFileFault() {
    return !isOpen || failedFault;
  }

  /** Builds the WPILOG JSON metadata string for a field from LogTable metadata and unit. */
  private static String buildMetadataJson(Map<String, Object> fieldMetadata, String unit) {
    boolean hasMetadata = fieldMetadata != null && !fieldMetadata.isEmpty();
    if (!hasMetadata && unit == null) {
      // Skip JSON encoding for efficiency
      return defaultMetadataJson;
    }
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("source", "AdvantageKit");
    if (hasMetadata) {
      for (Map.Entry<String, Object> prop : fieldMetadata.entrySet()) {
        if ("source".equals(prop.getKey())) continue;
        props.put(prop.getKey(), prop.getValue());
      }
    }
    if (unit != null) {
      props.putIfAbsent("unit", unit);
    }
    return LogMetadataUtil.toJson(props);
  }

  /**
   * The behavior to use when sending the log file to AdvantageScope after the robot program exits
   * in simulation.
   */
  public static enum AdvantageScopeOpenBehavior {
    /** Always open the log file in AdvantageScope when running in sim. */
    ALWAYS,

    /** Open the log file in AdvantageScope when running in replay. */
    AUTO,

    /** Never open the log file in AdvantageScope */
    NEVER
  }
}
