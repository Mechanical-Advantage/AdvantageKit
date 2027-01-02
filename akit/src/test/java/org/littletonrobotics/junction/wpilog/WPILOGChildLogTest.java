// Copyright (c) 2021-2027 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.littletonrobotics.junction.LogTable;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;

public class WPILOGChildLogTest {
  @TempDir Path tempDir;

  @Test
  public void testRepeatedChildLogChunksAreKept() throws Exception {
    // Each value is the next piece of a vendor log, so equal pieces are still new data
    assertEquals(
        List.of("0.0,0.0\n", "0.0,0.0\n", "0.0,0.0\n"),
        writeAndRead("log:csv", "0.0,0.0\n", "0.0,0.0\n", "0.0,0.0\n"));
  }

  @Test
  public void testRepeatedEmptyChildLogChunksAreSkipped() throws Exception {
    // Vendor log capture sends an empty value in every cycle without new data
    assertEquals(List.of("a", ""), writeAndRead("log:csv", "a", "", "", ""));
  }

  @Test
  public void testRepeatedRawValuesAreSkipped() throws Exception {
    assertEquals(List.of("a", "b"), writeAndRead("raw", "a", "a", "b"));
  }

  /** Writes one value per cycle, then returns every record saved for that field. */
  private List<String> writeAndRead(String type, String... values) throws Exception {
    Path logPath = tempDir.resolve("child_log_test.wpilog");
    WPILOGWriter writer = new WPILOGWriter(logPath.toString());
    writer.start();
    for (int i = 0; i < values.length; i++) {
      LogTable table = new LogTable((i + 1) * 20_000_000L);
      table.put("Vendor", new LogValue(values[i].getBytes(StandardCharsets.UTF_8), type));
      writer.putTable(table);
    }
    writer.end();

    // Read the records directly because LogTable keeps the old value when a record is missing
    List<String> records = new ArrayList<>();
    int vendorID = -1;
    for (DataLogRecord record : new DataLogReader(ByteBuffer.wrap(Files.readAllBytes(logPath)))) {
      if (record.isStart()) {
        if (record.getStartData().name.equals("/Vendor")) {
          vendorID = record.getStartData().entry;
        }
      } else if (!record.isControl() && record.getEntry() == vendorID) {
        records.add(new String(record.getRaw(), StandardCharsets.UTF_8));
      }
    }
    return records;
  }
}
