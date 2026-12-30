// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.networktables;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.littletonrobotics.junction.LogTable;
import org.wpilib.networktables.DoubleSubscriber;
import org.wpilib.networktables.NetworkTableInstance;

public class NT4PublisherTest {
  @Test
  public void testNestedTopicsAndMetadataUpdatesWithUnchangedValues() {
    try (NetworkTableInstance instance = NetworkTableInstance.create()) {
      instance.startLocal();
      NT4Publisher publisher = new NT4Publisher(instance);
      try (DoubleSubscriber front =
              instance.getDoubleTopic("/AdvantageKit/Drive/Front/Value").subscribe(-1.0);
          DoubleSubscriber rear =
              instance.getDoubleTopic("/AdvantageKit/Drive/Rear/Value").subscribe(-1.0)) {
        LogTable table = new LogTable(1_000_000L);
        LogTable frontTable = table.getSubtable("Drive/Front");
        LogTable rearTable = table.getSubtable("Drive/Rear");
        frontTable.put("Value", 12.0, "volts");
        frontTable.setMetadata("Value", "detail", "Front before");
        rearTable.put("Value", 24.0, "amps");
        rearTable.setMetadata("Value", "detail", "Rear before");
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 12.0, "Front before", "volts");
        assertPublished(rear, 24.0, "Rear before", "amps");
        assertEquals("false", front.getTopic().getProperty("mutable"));
        assertEquals("false", rear.getTopic().getProperty("mutable"));
        front.readQueue();
        rear.readQueue();

        table.setTimestampNanos(2_000_000L);
        frontTable.setMetadata("Value", "detail", "Front after");
        rearTable.setMetadata("Value", "detail", "Rear after");
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 12.0, "Front after", "volts");
        assertPublished(rear, 24.0, "Rear after", "amps");
        assertEquals(0, front.readQueue().length);
        assertEquals(0, rear.readQueue().length);

        table.setTimestampNanos(3_000_000L);
        frontTable.put("Value", 12.0, "amps");
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 12.0, "Front after", "amps");
        assertPublished(rear, 24.0, "Rear after", "amps");
        front.readQueue();

        table.setTimestampNanos(4_000_000L);
        frontTable.setMetadata("Value", "unit", "radians");
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 12.0, "Front after", "radians");
        assertPublished(rear, 24.0, "Rear after", "amps");
        assertEquals(0, front.readQueue().length);

        table.setTimestampNanos(5_000_000L);
        frontTable.put("Value", 36.0, "volts");
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 36.0, "Front after", "radians");
        assertPublished(rear, 24.0, "Rear after", "amps");

        table.setTimestampNanos(6_000_000L);
        front.readQueue();
        publisher.putTable(LogTable.clone(table));

        assertPublished(front, 36.0, "Front after", "radians");
        assertPublished(rear, 24.0, "Rear after", "amps");
        assertEquals(0, front.readQueue().length);
        assertEquals(0, rear.readQueue().length);
      }
    }
  }

  private static void assertPublished(
      DoubleSubscriber subscriber, double value, String detail, String unit) {
    assertEquals(value, subscriber.get());
    assertEquals("\"" + detail + "\"", subscriber.getTopic().getProperty("detail"));
    assertEquals("\"" + unit + "\"", subscriber.getTopic().getProperty("unit"));
  }
}
