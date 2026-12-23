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
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.wpilib.networktables.*;
import org.wpilib.util.UsageReporting;

/** Publishes log data using NT4. */
public class NT4Publisher implements LogDataReceiver {
  private final NetworkTable akitTable;
  private LogTable lastTable = new LogTable(0);
  private final IntegerPublisher timestampPublisher;
  private final Map<String, GenericPublisher> publishers = new HashMap<>();
  private final Map<String, String> units = new HashMap<>();

  /** Creates a new NT4Publisher. */
  public NT4Publisher() {
    akitTable = NetworkTableInstance.getDefault().getTable("/AdvantageKit");
    timestampPublisher =
        akitTable
            .getIntegerTopic(timestampKey.substring(1))
            .publishEx(
                IntegerTopic.TYPE_STRING,
                "{\"unit\":\"nanoseconds\",\"mutable\":\"false\"}",
                PubSubOption.SEND_ALL);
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

    // Encode new/changed fields
    for (Map.Entry<String, LogValue> field : newMap.entrySet()) {
      // Skip publishing child logs
      if (field.getValue().getNT4Type().startsWith("log:")) {
        continue;
      }

      // Check if field has changed
      LogValue newValue = field.getValue();
      if (newValue.equals(oldMap.get(field.getKey()))) {
        continue;
      }

      // Create publisher if necessary
      String key = field.getKey().substring(1);
      String unit = field.getValue().unitStr;
      GenericPublisher publisher = publishers.get(key);
      if (publisher == null) {
        publisher =
            akitTable
                .getTopic(key)
                .genericPublishEx(
                    field.getValue().getNT4Type(),
                    "{\"mutable\":\"false\"}",
                    PubSubOption.SEND_ALL);
        publishers.put(key, publisher);

        // Set initial unit
        if (unit != null) {
          akitTable.getTopic(key).setProperty("unit", "\"" + unit + "\"");
          units.put(key, unit);
        }
      }

      // Check if unit changed
      if (unit != null && !unit.equals(units.get(key))) {
        akitTable.getTopic(key).setProperty("unit", "\"" + unit + "\"");
        units.put(key, unit);
      }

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
}
