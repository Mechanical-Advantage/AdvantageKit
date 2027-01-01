// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.networktables;

import java.util.HashMap;
import java.util.Map;
import org.littletonrobotics.junction.LogDataReceiver;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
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

  /** Creates a new NT4Publisher. */
  public NT4Publisher() {
    this(NetworkTableInstance.getDefault());
  }

  NT4Publisher(NetworkTableInstance instance) {
    akitTable = instance.getTable("/AdvantageKit");
    timestampPublisher =
        akitTable
            .getIntegerTopic(timestampKey.substring(1))
            .publishEx(IntegerTopic.TYPE_STRING, timestampPropertiesJson, PubSubOption.SEND_ALL);
  }

  public void start() {
    UsageReporting.reportUsage("AdvantageKit/NT4Publisher", "");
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
      LogValue newValue = field.getValue();
      boolean valueChanged = !newValue.equals(oldMap.get(fullKey));
      GenericPublisher publisher = publishers.get(fullKey);

      // Update metadata on existing publishers even if the value didn't change
      if (!valueChanged) {
        if (publisher != null) {
          syncMetadata(fullKey, publisher, allMetadata.get(fullKey), newValue.unitStr);
        }
        continue;
      }

      // Create publisher if necessary
      if (publisher == null) {
        publisher =
            akitTable
                .getTopic(fullKey.substring(1))
                .genericPublishEx(
                    field.getValue().getNT4Type(), defaultPropertiesJson, PubSubOption.SEND_ALL);
        publishers.put(fullKey, publisher);
      }

      // Sync field metadata and unit properties
      syncMetadata(fullKey, publisher, allMetadata.get(fullKey), newValue.unitStr);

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
  private void syncMetadata(
      String fullKey, GenericPublisher publisher, Map<String, Object> fieldMetadata, String unit) {
    if ((fieldMetadata == null || fieldMetadata.isEmpty()) && unit == null) {
      return;
    }
    Topic topic = publisher.getTopic();
    Map<String, Object> sent = publishedMetadata.computeIfAbsent(fullKey, k -> new HashMap<>());
    if (fieldMetadata != null) {
      for (Map.Entry<String, Object> prop : fieldMetadata.entrySet()) {
        String propKey = prop.getKey();
        Object propValue = prop.getValue();
        if (!propValue.equals(sent.get(propKey))) {
          topic.setProperty(propKey, LogMetadataUtil.toJson(propValue));
          sent.put(propKey, propValue);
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
}
