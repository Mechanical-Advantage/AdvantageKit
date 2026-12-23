// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.littletonrobotics.junction.LogDataReceiver;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogTable;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;

public class WPILOGMetadataTest {
  @Test
  public void testWPILOGWriterAndReaderPreserveMetadata(@TempDir Path tempDir) throws Exception {
    Path logPath = tempDir.resolve("metadata_test.wpilog");

    WPILOGWriter writer = new WPILOGWriter(logPath.toString()).withNoCompression();
    writer.start();

    LogTable cycle1 = new LogTable(1_000_000L);
    cycle1.put("SystemStats/BatteryVoltage", 12.5, "volts");
    cycle1.setMetadata(
        "SystemStats/BatteryVoltage", "detail", "Main input voltage measured by Systemcore.");
    cycle1.put("PowerDistribution/ChannelCurrent", new double[] {1.0, 2.0});
    cycle1.setMetadata("PowerDistribution/ChannelCurrent", "unit", "amps");
    cycle1.setMetadata(
        "PowerDistribution/ChannelCurrent",
        "detail",
        "Output current drawn on each power distribution channel.");
    cycle1.put("RealOutputs/Console", "hello");
    cycle1.setMetadata("RealOutputs/Console", "clearEmpty", true);
    cycle1.setMetadata("RealOutputs/Console", "detail", "Captured console output.");
    cycle1.put("ReplayOutputs/Ignored", 42);
    cycle1.setMetadata("ReplayOutputs/Ignored", "detail", "Should not be replayed.");
    writer.putTable(LogTable.clone(cycle1));

    LogTable cycle2 = new LogTable(2_000_000L);
    cycle2.put("SystemStats/BatteryVoltage", 12.4, "volts");
    cycle2.setMetadata("SystemStats/BatteryVoltage", "detail", "Updated detail.");
    writer.putTable(LogTable.clone(cycle2));

    writer.end();

    // Verify Timestamp start record includes detail metadata
    DataLogReader rawReader = new DataLogReader(ByteBuffer.wrap(Files.readAllBytes(logPath)));
    Map<String, Object> timestampMetadata = null;
    for (DataLogRecord record : rawReader) {
      if (record.isStart() && record.getStartData().name.equals(LogDataReceiver.timestampKey)) {
        timestampMetadata = LogMetadataUtil.fromJson(record.getStartData().metadata);
        break;
      }
    }
    assertNotNull(timestampMetadata);
    assertEquals("nanoseconds", timestampMetadata.get("unit"));
    assertEquals(
        "Monotonic timestamp at the start of each robot loop cycle (synchronized across robot code and replay).",
        timestampMetadata.get("detail"));

    // Verify WPILOGReader propagates metadata into LogTable
    WPILOGReader reader = new WPILOGReader(logPath.toString());
    reader.start();

    LogTable replayed = new LogTable(0);
    assertTrue(reader.updateTable(replayed));

    Map<String, Object> batteryMeta = replayed.getMetadata("SystemStats/BatteryVoltage");
    assertNotNull(batteryMeta);
    assertEquals("Main input voltage measured by Systemcore.", batteryMeta.get("detail"));
    assertEquals("volts", batteryMeta.get("unit"));
    assertNull(batteryMeta.get("source"));

    Map<String, Object> channelCurrentMeta =
        replayed.getMetadata("PowerDistribution/ChannelCurrent");
    assertNotNull(channelCurrentMeta);
    assertEquals("amps", channelCurrentMeta.get("unit"));
    assertEquals(
        "Output current drawn on each power distribution channel.",
        channelCurrentMeta.get("detail"));

    Map<String, Object> consoleMeta = replayed.getMetadata("RealOutputs/Console");
    assertNotNull(consoleMeta);
    assertEquals(Boolean.TRUE, consoleMeta.get("clearEmpty"));
    assertEquals("Captured console output.", consoleMeta.get("detail"));

    assertNull(replayed.getMetadata("ReplayOutputs/Ignored"));

    // Cycle 2 should apply dynamic SetMetadata updates
    reader.updateTable(replayed);
    assertEquals(
        "Updated detail.", replayed.getMetadata("SystemStats/BatteryVoltage").get("detail"));

    reader.end();
  }
}
