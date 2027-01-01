// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.littletonrobotics.junction.LogMetadataUtil;
import org.littletonrobotics.junction.LogTable;
import org.wpilib.datalog.DataLogReader;

class WPILOGMetadataFailureTest {
  private static final class UnsupportedMetadata {}

  @Test
  void failuresPreserveMetadataAndMeasurementsThenRecover(@TempDir Path tempDir) throws Exception {
    Path path = tempDir.resolve("metadata_failure.wpilog");
    WPILOGWriter writer =
        new WPILOGWriter(path.toString())
            .withAdvantageScopeOpenBehavior(WPILOGWriter.AdvantageScopeOpenBehavior.NEVER);
    LogTable table = new LogTable(0);
    Object invalid = new UnsupportedMetadata();
    writer.start();
    try {
      for (int cycle = 1; cycle <= 4; cycle++) {
        table.setTimestampNanos(cycle);
        table.put("Existing", (double) cycle, "volts");
        table.put("Healthy", (double) cycle);
        table.setMetadata(
            "Existing", "detail", cycle == 1 ? "before" : cycle == 4 ? "after" : invalid);
        if (cycle > 1) {
          table.put("New", (double) cycle, "amps");
          table.setMetadata("New", "detail", cycle == 4 ? "after" : invalid);
        }
        assertDoesNotThrow(() -> writer.putTable(LogTable.clone(table)));
      }
      assertFalse(writer.getFileFault());
    } finally {
      writer.end();
    }

    Map<Integer, String> names = new HashMap<>();
    Map<String, List<Double>> values = new HashMap<>();
    Map<String, List<Map<String, Object>>> metadata = new HashMap<>();
    for (var record : new DataLogReader(ByteBuffer.wrap(Files.readAllBytes(path)))) {
      if (record.isStart()) {
        var start = record.getStartData();
        names.put(start.entry, start.name);
        metadata
            .computeIfAbsent(start.name, ignored -> new ArrayList<>())
            .add(LogMetadataUtil.fromJson(start.metadata));
      } else if (record.isSetMetadata()) {
        var update = record.getSetMetadataData();
        metadata.get(names.get(update.entry)).add(LogMetadataUtil.fromJson(update.metadata));
      } else if (!record.isControl() && !"/Timestamp".equals(names.get(record.getEntry()))) {
        values
            .computeIfAbsent(names.get(record.getEntry()), ignored -> new ArrayList<>())
            .add(record.getDouble());
      }
    }
    assertEquals(List.of(1d, 2d, 3d, 4d), values.get("/Existing"));
    assertEquals(List.of(1d, 2d, 3d, 4d), values.get("/Healthy"));
    assertEquals(List.of(2d, 3d, 4d), values.get("/New"));
    assertEquals(
        List.of(
            Map.of("source", "AdvantageKit", "unit", "volts", "detail", "before"),
            Map.of("source", "AdvantageKit", "unit", "volts", "detail", "after")),
        metadata.get("/Existing"));
    assertEquals(
        List.of(
            Map.of("source", "AdvantageKit", "unit", "amps"),
            Map.of("source", "AdvantageKit", "unit", "amps", "detail", "after")),
        metadata.get("/New"));
  }
}
