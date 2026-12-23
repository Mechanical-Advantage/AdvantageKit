// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.littletonrobotics.conduit.ConduitApi;

/**
 * Logs active alerts from Conduit's shared alert buffer.
 *
 * <p>See {@code alert_reader.h} for the layout of the shared alert buffer.
 */
class AlertLogger {
  private static final String[] emptyStringArray = new String[0];

  private static final class GroupKeys {
    final String typeKey;
    final String errorsKey;
    final String warningsKey;
    final String infosKey;

    GroupKeys(String table) {
      this.typeKey = table + "/.type";
      this.errorsKey = table + "/errors";
      this.warningsKey = table + "/warnings";
      this.infosKey = table + "/infos";
    }
  }

  private static final Map<String, GroupKeys> groupKeysCache = new HashMap<>();
  private static long lastGeneration = 0;
  private static byte[] scratchBytes = new byte[256];

  /** Log the current state of all alerts as outputs. */
  public static void periodic() {
    ConduitApi conduit = ConduitApi.getInstance();
    long generation = conduit.getAlertsGeneration();
    if (generation == lastGeneration) {
      return;
    }
    lastGeneration = generation;

    ByteBuffer buffer = conduit.getAlertBuffer();
    int size = conduit.getAlertsBufferSize();
    if (buffer == null || size <= 0) {
      return;
    }

    buffer.position(0);
    int numGroups = buffer.getInt();
    for (int i = 0; i < numGroups; i++) {
      String group = readString(buffer);
      String[] errors = readStringArray(buffer);
      String[] warnings = readStringArray(buffer);
      String[] infos = readStringArray(buffer);

      GroupKeys keys = groupKeysCache.get(group);
      if (keys == null) {
        String table =
            group.isEmpty() || group.equals("Alerts") ? "Alerts" : "AlertGroups/" + group;
        keys = new GroupKeys(table);
        groupKeysCache.put(group, keys);
        Logger.recordOutput(keys.typeKey, "Alerts");
        Logger.setOutputMetadata(
            keys.errorsKey, "detail", "Active high level alerts in this alert group.");
        Logger.setOutputMetadata(
            keys.warningsKey, "detail", "Active medium level alerts in this alert group.");
        Logger.setOutputMetadata(
            keys.infosKey, "detail", "Active low level alerts in this alert group.");
      }
      Logger.recordOutput(keys.errorsKey, errors);
      Logger.recordOutput(keys.warningsKey, warnings);
      Logger.recordOutput(keys.infosKey, infos);
    }
  }

  private static String readString(ByteBuffer buffer) {
    int len = buffer.getInt();
    if (len <= 0) {
      return "";
    }
    if (len > scratchBytes.length) {
      scratchBytes = new byte[len];
    }
    buffer.get(scratchBytes, 0, len);
    return new String(scratchBytes, 0, len, StandardCharsets.UTF_8);
  }

  private static String[] readStringArray(ByteBuffer buffer) {
    int count = buffer.getInt();
    if (count == 0) {
      return emptyStringArray;
    }
    String[] result = new String[count];
    for (int i = 0; i < count; i++) {
      result[i] = readString(buffer);
    }
    return result;
  }
}
