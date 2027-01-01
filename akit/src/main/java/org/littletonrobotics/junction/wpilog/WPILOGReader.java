// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import org.littletonrobotics.junction.LogDataReceiver;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogReplaySource;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.littletonrobotics.junction.LogTable.LoggableType;
import org.tukaani.xz.XZInputStream;
import org.wpilib.datalog.DataLogIterator;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.system.Timer;

/** Replays log values from a WPILOG file. */
public class WPILOGReader implements LogReplaySource {
  private final String filename;
  private boolean isValid;

  private Arena arena;
  private DataLogReader reader;
  private DataLogIterator iterator;

  private Long timestamp;
  private boolean isClosed;
  private boolean isFinished;
  private Map<Integer, String> entryIDs;
  private Map<Integer, LoggableType> entryTypes;
  private Map<Integer, String> entryCustomTypes;
  private Map<Integer, String> entryUnits;

  /**
   * Creates a new WPILOGReader for reading from a ".wpilog" or ".wpilogxz" file.
   *
   * @param filename The log filename to read.
   */
  public WPILOGReader(String filename) {
    this.filename = filename;
  }

  public void start() {
    isClosed = false;
    isFinished = false;

    // Open log file
    try {
      if (filename.endsWith(".wpilogxz")) {
        // Compressed log file, decompress in memory
        double startTime = Timer.getMonotonicTimestamp();
        try (FileInputStream fileInputStream = new FileInputStream(filename);
            XZInputStream xzInputStream = new XZInputStream(fileInputStream)) {
          ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
          byte[] buffer = new byte[8192];
          int read;
          try {
            while ((read = xzInputStream.read(buffer)) != -1) {
              outputStream.write(buffer, 0, read);
            }
            isClosed = true; // XZ files only have an end marker if the log was closed
          } catch (IOException e) {
            // Ignore errors if we have read some data (likely a truncated file)
            if (outputStream.size() == 0) {
              throw e;
            }
          }
          reader = new DataLogReader(ByteBuffer.wrap(outputStream.toByteArray()));
        }
        double endTime = Timer.getMonotonicTimestamp();
        System.out.printf(
            "[AdvantageKit] Replay log file decompressed in %.1f seconds.%n",
            (endTime - startTime));

      } else {
        // Uncompressed log file, read directly from disk
        arena = Arena.ofShared();
        try (FileChannel channel = FileChannel.open(Path.of(filename), StandardOpenOption.READ)) {
          ByteBuffer buffer =
              channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size(), arena).asByteBuffer();
          reader = new DataLogReader(buffer);
        } catch (IOException e) {
          arena.close();
          arena = null;
          throw e;
        }
      }
    } catch (IOException e) {
      DriverStationErrors.reportError("[AdvantageKit] Failed to open replay log file.", true);
    }

    // Check validity
    if (!reader.isValid()) {
      DriverStationErrors.reportError(
          "[AdvantageKit] The replay log is not a valid WPILOG file.", false);
      isValid = false;
    } else if (!reader.getExtraHeader().equals(WPILOGConstants.extraHeader)) {
      DriverStationErrors.reportError(
          "[AdvantageKit] The replay log was not produced by AdvantageKit.", true);
      isValid = false;
    } else {
      isValid = true;
    }

    // Create iterator and reset
    iterator = reader.iterator();
    timestamp = null;
    entryIDs = new HashMap<>();
    entryTypes = new HashMap<>();
    entryCustomTypes = new HashMap<>();
    entryUnits = new HashMap<>();
  }

  private void applyMetadata(LogTable table, String entryName, Map<String, Object> parsedMetadata) {
    if (entryName == null || entryName.equals(LogDataReceiver.timestampKey)) {
      return;
    }
    String tableKey = entryName.startsWith("/") ? entryName.substring(1) : entryName;
    if (tableKey.startsWith("ReplayOutputs")) {
      return;
    }
    for (Map.Entry<String, Object> prop : parsedMetadata.entrySet()) {
      if ("source".equals(prop.getKey())) {
        continue;
      }
      table.setMetadata(tableKey, prop.getKey(), prop.getValue());
    }
  }

  public boolean updateTable(LogTable table) {
    if (!isValid || isFinished) {
      return false;
    }

    // Update timestamp (except the first cycle b/c it isn't known yet)
    if (timestamp != null) {
      table.setTimestampNanos(timestamp);
    }

    // Iterate over log
    boolean readError = false;
    while (iterator.hasNext()) {
      DataLogRecord record;
      try {
        record = iterator.next();
      } catch (Exception e) {
        readError = true;
        break;
      }

      if (record.isControl()) {
        if (record.isStart()) {
          entryIDs.put(record.getStartData().entry, record.getStartData().name);
          String typeStr = record.getStartData().type;
          var loggableType = LoggableType.fromWPILOGType(typeStr);
          entryTypes.put(record.getStartData().entry, loggableType);
          if ((loggableType == LoggableType.Raw && !typeStr.equals("raw"))
              || typeStr.equals("json")) {
            entryCustomTypes.put(record.getStartData().entry, typeStr);
          }

          // Parse and store metadata from the start record
          Map<String, Object> parsedMetadata =
              LogMetadataUtil.fromJson(record.getStartData().metadata);
          Object unitObj = parsedMetadata.get("unit");
          String unit = unitObj instanceof String ? (String) unitObj : null;
          if (unit != null) {
            entryUnits.put(record.getStartData().entry, unit);
          }

          // Check timestamp unit
          if (record.getStartData().name.equals(LogDataReceiver.timestampKey)) {
            if (!"nanoseconds".equals(unit)) {
              throw new RuntimeException(
                  "[AdvantageKit] The replay log uses an incompatible timestamp unit. Logs must be recorded and replayed on the same version of AdvantageKit.");
            }
          } else {
            applyMetadata(table, record.getStartData().name, parsedMetadata);
          }
        } else if (record.isSetMetadata()) {
          // Handle metadata updates dynamically
          Map<String, Object> parsedMetadata =
              LogMetadataUtil.fromJson(record.getSetMetadataData().metadata);
          Object unitObj = parsedMetadata.get("unit");
          String unit = unitObj instanceof String ? (String) unitObj : null;
          if (unit != null) {
            entryUnits.put(record.getSetMetadataData().entry, unit);
          } else {
            entryUnits.remove(record.getSetMetadataData().entry);
          }
          String name = entryIDs.get(record.getSetMetadataData().entry);
          applyMetadata(table, name, parsedMetadata);
          if (LogDataReceiver.timestampKey.equals(name)
              && Boolean.TRUE.equals(parsedMetadata.get(WPILOGConstants.completeProperty))) {
            isClosed = true;
          }
        }
      } else {
        String entry = entryIDs.get(record.getEntry());
        if (entry != null) {
          if (entry.equals(LogDataReceiver.timestampKey)) {
            boolean firstTimestamp = timestamp == null;
            timestamp = record.getInteger();
            if (firstTimestamp) {
              table.setTimestampNanos(timestamp);
            } else {
              // End of cycle, continue if there is another cycle to replay
              return iterator.hasNext() || isClosed;
            }

          } else if (timestamp != null) {
            entry = entry.substring(1); // Remove leading slash
            if (entry.startsWith("ReplayOutputs")) {
              // Don't retrieve old replay outputs
              continue;
            }
            String customType = entryCustomTypes.get(record.getEntry());
            String unit = entryUnits.get(record.getEntry()); // NEW: Get the unit

            switch (entryTypes.get(record.getEntry())) {
              case Raw:
                table.put(entry, new LogValue(record.getRaw(), customType));
                break;
              case Boolean:
                table.put(entry, new LogValue(record.getBoolean(), customType));
                break;
              case Integer:
                table.put(entry, new LogValue(record.getInteger(), customType));
                break;
              case Float:
                if (unit != null) {
                  table.put(entry, new LogValue(record.getFloat(), customType, unit));
                } else {
                  table.put(entry, new LogValue(record.getFloat(), customType));
                }
                break;
              case Double:
                if (unit != null) {
                  table.put(entry, new LogValue(record.getDouble(), customType, unit));
                } else {
                  table.put(entry, new LogValue(record.getDouble(), customType));
                }
                break;
              case String:
                table.put(entry, new LogValue(record.getString(), customType));
                break;
              case BooleanArray:
                table.put(entry, new LogValue(record.getBooleanArray(), customType));
                break;
              case IntegerArray:
                table.put(entry, new LogValue(record.getIntegerArray(), customType));
                break;
              case FloatArray:
                table.put(entry, new LogValue(record.getFloatArray(), customType));
                break;
              case DoubleArray:
                table.put(entry, new LogValue(record.getDoubleArray(), customType));
                break;
              case StringArray:
                table.put(entry, new LogValue(record.getStringArray(), customType));
                break;
            }
          }
        }
      }
    }

    // End of log. Skip the last cycle if the log was never closed (e.g. after a power loss)
    // because it may be incomplete.
    isFinished = true;
    return isClosed && !readError && timestamp != null;
  }

  @Override
  public void end() {
    isValid = false;
    iterator = null;
    reader = null;
    if (arena != null) {
      arena.close();
      arena = null;
    }
  }
}
