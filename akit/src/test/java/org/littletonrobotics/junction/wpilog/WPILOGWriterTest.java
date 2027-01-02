// Copyright (c) 2021-2027 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.littletonrobotics.junction.LogTable;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;

public class WPILOGWriterTest {
  @Test
  public void testRenamesLogWhileWriting(@TempDir Path tempDir) throws Exception {
    WPILOGWriter writer = new WPILOGWriter(tempDir.toString()).withNoCompression();
    writer.start();
    for (int i = 1; i <= 6; i++) {
      LogTable table = new LogTable(i);
      table.put("Count", i);
      if (i > 3) {
        table.put("DriverStation/FMSAttached", true);
        table.put("DriverStation/EventName", "QCMO");
        table.put("DriverStation/MatchType", 2);
        table.put("DriverStation/MatchNumber", 12);
      }
      writer.putTable(table);
    }
    writer.end();

    String[] files = tempDir.toFile().list();
    assertEquals(1, files.length);
    assertTrue(
        files[0].matches("akit_\\d{2}(-\\d{2}){2}_\\d{2}(-\\d{2}){2}_qcmo_q12\\.wpilog"), files[0]);

    int countEntry = -1;
    int countRecords = 0;
    byte[] log = Files.readAllBytes(tempDir.resolve(files[0]));
    for (DataLogRecord record : new DataLogReader(ByteBuffer.wrap(log))) {
      if (record.isStart() && record.getStartData().name.endsWith("Count")) {
        countEntry = record.getStartData().entry;
      } else if (record.getEntry() == countEntry) {
        countRecords++;
      }
    }
    assertEquals(6, countRecords);
  }

  @Test
  public void testFailedRenameDoesNotSpamAndRecovers(@TempDir Path tempDir) throws Exception {
    PrintStream originalOut = System.out;
    ByteArrayOutputStream console = new ByteArrayOutputStream();
    System.setOut(new PrintStream(console, true));
    try {
      WPILOGWriter writer = new WPILOGWriter(tempDir.toString());
      writer.start();
      for (int i = 1; i <= 6; i++) {
        LogTable table = new LogTable(i);
        table.put("DriverStation/FMSAttached", true);
        // The first name fails on every OS because the folder does not exist
        table.put("DriverStation/EventName", i <= 3 ? "missing/folder" : "QCMO");
        writer.putTable(table);
      }
      writer.end();
    } finally {
      System.setOut(originalOut);
    }

    assertEquals(1, console.toString().lines().filter(l -> l.contains("log to")).count());
    String[] files = tempDir.toFile().list();
    assertEquals(1, files.length);
    assertTrue(files[0].endsWith("_qcmo.wpilogxz"), files[0]);
  }
}
