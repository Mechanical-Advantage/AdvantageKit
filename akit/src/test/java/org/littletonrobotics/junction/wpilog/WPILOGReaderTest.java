// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.littletonrobotics.junction.LogTable;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;

public class WPILOGReaderTest {
  /** Writes a log with the provided number of cycles. */
  private static Path writeLog(Path path, int cycles) throws Exception {
    WPILOGWriter writer = new WPILOGWriter(path.toString());
    writer.start();
    LogTable table = new LogTable(0);
    for (int i = 0; i < cycles; i++) {
      table.setTimestampNanos((i + 1) * 20_000_000L);
      table.put("Inputs/First", i);
      table.put("Inputs/Second", i);
      writer.putTable(LogTable.clone(table));
    }
    writer.end();
    return path;
  }

  /** Replays a log and returns the timestamp and input values from every cycle. */
  private static List<List<Long>> replay(Path path) {
    WPILOGReader reader = new WPILOGReader(path.toString());
    reader.start();
    List<List<Long>> cycles = new ArrayList<>();
    LogTable table = new LogTable(0);
    while (reader.updateTable(table)) {
      cycles.add(
          List.of(
              table.getTimestampNanos(),
              table.get("Inputs/First", -1L),
              table.get("Inputs/Second", -1L)));
    }
    reader.end();
    return cycles;
  }

  @Test
  public void testLastCycleIsReplayed(@TempDir Path tempDir) throws Exception {
    List<List<Long>> expected = List.of(List.of(20_000_000L, 0L, 0L), List.of(40_000_000L, 1L, 1L));
    assertEquals(expected, replay(writeLog(tempDir.resolve("log.wpilog"), 2)));
    assertEquals(expected, replay(writeLog(tempDir.resolve("log.wpilogxz"), 2)));
    assertEquals(
        List.of(List.of(20_000_000L, 0L, 0L)), replay(writeLog(tempDir.resolve("one.wpilog"), 1)));
  }

  @Test
  public void testLastCycleIsReplayedFromOldCompressedLog(@TempDir Path tempDir) throws Exception {
    // Older versions didn't write the "complete" property
    byte[] log = Files.readAllBytes(writeLog(tempDir.resolve("log.wpilog"), 2));
    String text = new String(log, StandardCharsets.ISO_8859_1);
    log =
        text.replace("\"complete\":true", "\"complete\":null")
            .getBytes(StandardCharsets.ISO_8859_1);
    Path uncompressedPath = Files.write(tempDir.resolve("old.wpilog"), log);
    Path path = tempDir.resolve("old.wpilogxz");
    try (var stream = new XZOutputStream(Files.newOutputStream(path), new LZMA2Options(0))) {
      stream.write(log);
    }
    List<List<Long>> expected = List.of(List.of(20_000_000L, 0L, 0L), List.of(40_000_000L, 1L, 1L));
    assertEquals(expected, replay(path));
    assertEquals(expected.subList(0, 1), replay(uncompressedPath));

    // Without the XZ end marker, the last cycle may be incomplete
    byte[] compressed = Files.readAllBytes(path);
    Files.write(path, Arrays.copyOf(compressed, compressed.length - 1));
    assertEquals(expected.subList(0, 1), replay(path));
  }

  @Test
  public void testIncompleteLastCycleIsNotReplayed(@TempDir Path tempDir) throws Exception {
    byte[] log = Files.readAllBytes(writeLog(tempDir.resolve("log.wpilog"), 3));
    List<List<Long>> expected = List.of(List.of(20_000_000L, 0L, 0L), List.of(40_000_000L, 1L, 1L));

    // Cut the log one byte shorter each time until replay loses a cycle
    Path cutPath = tempDir.resolve("cut.wpilog");
    List<List<Long>> cycles = expected;
    int length = log.length - 1;
    while (cycles.equals(expected)) {
      Files.write(cutPath, Arrays.copyOf(log, length--));
      cycles = replay(cutPath);
    }
    assertEquals(expected.subList(0, 1), cycles);
  }
}
