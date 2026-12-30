// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.networktables;

import io.avaje.json.JsonException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.littletonrobotics.junction.LogDataReceiver;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.networktables.*;
import org.wpilib.util.UsageReporting;

/** Publishes log data using NT4. */
public class NT4Publisher implements LogDataReceiver {
  private static final String timestampPropertiesJson =
      LogMetadataUtil.toJson(
          Map.of(
              "unit",
              "nanoseconds",
              "mutable",
              false,
              "detail",
              "Monotonic timestamp at the start of each robot loop cycle (synchronized across robot code and replay)."));
  private static final String defaultPropertiesJson =
      LogMetadataUtil.toJson(Map.of("mutable", false));

  private final NetworkTable akitTable;
  private LogTable lastTable = new LogTable(0);
  private final IntegerPublisher timestampPublisher;
  private final Map<String, GenericPublisher> publishers = new HashMap<>();
  private final Map<String, Map<String, Object>> publishedMetadata = new HashMap<>();
  private final Map<Map<String, Object>, Set<String>> failedMetadata = new WeakHashMap<>();
  private long lastMetadataErrorTime;

  /** Creates a new NT4Publisher. */
  public NT4Publisher() {
    akitTable = NetworkTableInstance.getDefault().getTable("/AdvantageKit");
    timestampPublisher =
        akitTable
            .getIntegerTopic(timestampKey.substring(1))
            .publishEx(IntegerTopic.TYPE_STRING, timestampPropertiesJson, PubSubOption.SEND_ALL);
  }

  public void start() {
    failedMetadata.clear();
    lastMetadataErrorTime = 0;
    UsageReporting.reportUsage("AdvantageKit/NT4Publisher", "");
  }

  public void end() {
    failedMetadata.clear();
  }

  public void putTable(LogTable table) {
    // Send timestamp
    timestampPublisher.set(table.getTimestampNanos(), table.getTimestampNanos());

    // Get old and new data
    Map<String, LogValue> newMap = table.getAll(false);
    Map<String, LogValue> oldMap = lastTable.getAll(false);
    Map<String, Map<String, Object>> allMetadata = table.getAllMetadata(false);

    // Encode new/changed fields
    for (Map.Entry<String, LogValue> field : newMap.entrySet()) {
      // Skip publishing child logs
      if (field.getValue().getNT4Type().startsWith("log:")) {
        continue;
      }

      String fullKey = field.getKey();
      String key = fullKey.substring(1);
      LogValue newValue = field.getValue();
      boolean valueChanged = !newValue.equals(oldMap.get(fullKey));
      GenericPublisher publisher = publishers.get(key);

      // Update metadata on existing publishers even if the value didn't change
      if (!valueChanged) {
        if (publisher != null) {
          syncMetadata(key, allMetadata.get(fullKey), newValue.unitStr);
        }
        continue;
      }

      // Create publisher if necessary
      if (publisher == null) {
        publisher =
            akitTable
                .getTopic(key)
                .genericPublishEx(
                    field.getValue().getNT4Type(), defaultPropertiesJson, PubSubOption.SEND_ALL);
        publishers.put(key, publisher);
      }

      // Sync field metadata and unit properties
      syncMetadata(key, allMetadata.get(fullKey), newValue.unitStr);

      // Write new data
      switch (field.getValue().type) {
        case Raw:
          publisher.setRaw(field.getValue().getRaw(), table.getTimestampNanos());
          break;
        case Boolean:
          publisher.setBoolean(field.getValue().getBoolean(), table.getTimestampNanos());
          break;
        case BooleanArray:
          publisher.setBooleanArray(field.getValue().getBooleanArray(), table.getTimestampNanos());
          break;
        case Integer:
          publisher.setInteger(field.getValue().getInteger(), table.getTimestampNanos());
          break;
        case IntegerArray:
          publisher.setIntegerArray(field.getValue().getIntegerArray(), table.getTimestampNanos());
          break;
        case Float:
          publisher.setFloat(field.getValue().getFloat(), table.getTimestampNanos());
          break;
        case FloatArray:
          publisher.setFloatArray(field.getValue().getFloatArray(), table.getTimestampNanos());
          break;
        case Double:
          publisher.setDouble(field.getValue().getDouble(), table.getTimestampNanos());
          break;
        case DoubleArray:
          publisher.setDoubleArray(field.getValue().getDoubleArray(), table.getTimestampNanos());
          break;
        case String:
          publisher.setString(field.getValue().getString(), table.getTimestampNanos());
          break;
        case StringArray:
          publisher.setStringArray(field.getValue().getStringArray(), table.getTimestampNanos());
          break;
      }
    }

    // Update last table
    lastTable = table;
  }

  /** Publishes any new or updated metadata properties for an NT4 topic. */
  private void syncMetadata(String key, Map<String, Object> fieldMetadata, String unit) {
    if ((fieldMetadata == null || fieldMetadata.isEmpty()) && unit == null) {
      return;
    }
    Topic topic = akitTable.getTopic(key);
    Map<String, Object> sent = publishedMetadata.computeIfAbsent(key, k -> new HashMap<>());
    if (fieldMetadata != null) {
      Set<String> failed = failedMetadata.get(fieldMetadata);
      for (Map.Entry<String, Object> prop : fieldMetadata.entrySet()) {
        String propKey = prop.getKey();
        Object propValue = prop.getValue();
        if (!propValue.equals(sent.get(propKey)) && (failed == null || !failed.contains(propKey))) {
          try {
            topic.setProperty(propKey, LogMetadataUtil.toJson(propValue));
            sent.put(propKey, propValue);
          } catch (JsonException exception) {
            failed = failedMetadata.computeIfAbsent(fieldMetadata, ignored -> new HashSet<>());
            failed.add(propKey);
            reportMetadataError(key, propKey, exception);
          }
        }
      }
    }
    if (unit != null && (fieldMetadata == null || !fieldMetadata.containsKey("unit"))) {
      if (!unit.equals(sent.get("unit"))) {
        topic.setProperty("unit", LogMetadataUtil.toJson(unit));
        sent.put("unit", unit);
      }
    }
  }

  private void reportMetadataError(String key, String property, JsonException exception) {
    long now = System.nanoTime();
    if (lastMetadataErrorTime == 0 || now - lastMetadataErrorTime >= 1_000_000_000L) {
      lastMetadataErrorTime = now;
      DriverStationErrors.reportError(
          "[AdvantageKit] Failed to serialize NT4 metadata for "
              + key
              + "/"
              + property
              + ": "
              + exception.getMessage(),
          false);
    }
  }
}
