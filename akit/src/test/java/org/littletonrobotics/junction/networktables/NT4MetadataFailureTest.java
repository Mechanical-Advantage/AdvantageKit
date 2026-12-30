// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.networktables;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.littletonrobotics.junction.LogTable;
import org.wpilib.networktables.NetworkTableInstance;

class NT4MetadataFailureTest {
  private static final class UnsupportedMetadata {}

  @Test
  void failedPropertiesDoNotBlockMeasurementsOrRecovery() {
    var instance = NetworkTableInstance.getDefault();
    var publisher = new NT4Publisher();
    String key = "MetadataFailureTest/Value";
    var topic = instance.getTopic("/AdvantageKit/" + key);
    LogTable table = new LogTable(0);
    Object invalid = new UnsupportedMetadata();
    try (var value = instance.getDoubleTopic("/AdvantageKit/" + key).subscribe(-1)) {
      for (int cycle = 0; cycle < 4; cycle++) {
        table.setTimestampNanos(cycle + 1);
        table.put(key, (double) Math.min(cycle, 2), "volts");
        table.setMetadata(key, "detail", cycle == 0 ? "before" : cycle == 3 ? "after" : invalid);
        table.setMetadata(key, "healthy", true);
        assertDoesNotThrow(() -> publisher.putTable(LogTable.clone(table)));
        assertEquals((double) Math.min(cycle, 2), value.get());
        assertEquals(cycle == 3 ? "\"after\"" : "\"before\"", topic.getProperty("detail"));
        assertEquals("true", topic.getProperty("healthy"));
        assertEquals("\"volts\"", topic.getProperty("unit"));
      }
    } finally {
      publisher.end();
    }
  }
}
