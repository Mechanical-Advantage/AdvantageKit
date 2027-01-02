// Copyright (c) 2021-2027 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.wpilib.units.Units.Rotations;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Twist2d;
import org.wpilib.simulation.AlertSim;
import org.wpilib.units.measure.Angle;

/*
 * Units tests for testing storing/retrieving entries in a log table.
 */
public class LogTableTest {
  public static record TestRecord(int x, double y) {}

  public enum Mode {
    A,
    B
  }

  public static record PoseRecord(Pose2d pose, Mode mode) {}

  public static record NestedRecord(PoseRecord inner) {}

  public enum TestEnum {
    ALPHA,
    BETA
  }

  @AutoLog
  public static class NullDefaultInputs {
    public int[] intArray;
    public Twist2d twist;
    public Twist2d[] twistArray;
    public Twist2d[][] twist2dArray;
    public TestEnum enumVal;
    public TestEnum[] enumArray;
    public TestEnum[][] enum2dArray;
    public TestRecord recordVal;
    public TestRecord[] recordArray;
    public TestRecord[][] record2dArray;
    public Angle angle;
  }

  @Test
  public void TestMeasureExplicit() {
    LogTable table = new LogTable(0);

    // 1. Test putMeasure and getMeasure explicitly
    Angle angle = Rotations.of(0.15);
    table.putMeasure("AngleExplicit", angle);

    Angle defaultAngle = Rotations.of(0.2);
    Angle restoredAngle = table.getMeasure("AngleExplicit", defaultAngle);
    assertTrue(restoredAngle.isEquivalent(angle));

    // Verify stored type and value
    assertEquals(angle.baseUnitMagnitude(), table.get("AngleExplicit").getDouble());
    assertEquals(angle.baseUnit().name(), table.get("AngleExplicit").unitStr);
  }

  @Test
  public void TestMeasureRecordPassthrough() {
    LogTable table = new LogTable(0);

    // 2. Test put and get delegation on Angle record-measures
    Angle angle = Rotations.of(0.1);
    table.put("AngleRecord", angle); // Calls put(String, R extends Record)

    Angle defaultAngle = Rotations.of(0.2);
    Angle restoredAngle =
        table.get("AngleRecord", defaultAngle); // Calls get(String, R extends Record)
    assertTrue(restoredAngle.isEquivalent(angle));

    // Verify that the delegation redirected it to a measure instead of a struct
    assertEquals(angle.baseUnitMagnitude(), table.get("AngleRecord").getDouble());
    assertEquals(angle.baseUnit().name(), table.get("AngleRecord").unitStr);
    assertTrue(table.get("AngleRecord").customTypeStr == null);
  }

  @Test
  public void TestStandardRecord() {
    LogTable table = new LogTable(0);

    // 3. Test standard records (not measures)
    TestRecord rec = new TestRecord(42, 3.14);
    table.put("NormalRecord", rec);

    TestRecord defaultRec = new TestRecord(0, 0.0);
    TestRecord restoredRec = table.get("NormalRecord", defaultRec);
    assertEquals(rec, restoredRec);

    // Verify that it is stored as a struct
    assertTrue(table.get("NormalRecord").customTypeStr.startsWith("struct:"));
  }

  @Test
  public void TestSubtableWritesUseFullKeys() {
    LogTable table = new LogTable(0);

    // Same field names under different prefixes, with subtables recreated for each write
    for (int i = 0; i < 2; i++) {
      table.getSubtable("A").put("Value", i);
      table.getSubtable("B").put("Value", i + 10);
      table.getSubtable("A").getSubtable("C").put("Value", i + 20);
    }

    assertEquals(1, table.get("A/Value").getInteger());
    assertEquals(11, table.get("B/Value").getInteger());
    assertEquals(21, table.get("A/C/Value").getInteger());
    assertEquals(1, table.getSubtable("A").get("Value").getInteger());

    // A type mismatch is still rejected after the key has been cached
    table.getSubtable("A").put("Value", "text");
    assertEquals(1, table.get("A/Value").getInteger());

    // Clones keep writing to their own data
    LogTable clone = LogTable.clone(table);
    clone.getSubtable("A").put("Value", 5);
    assertEquals(5, clone.get("A/Value").getInteger());
    assertEquals(1, table.get("A/Value").getInteger());
  }

  @Test
  public void TestSchemasRegisteredOncePerTable() {
    LogTable table = new LogTable(0);
    table.put("Pose", Pose2d.struct, new Pose2d(1, 2, new Rotation2d()));
    table.put("Translation", Translation2d.proto, new Translation2d(3, 4));
    var schemaKeys =
        table.getAll(false).keySet().stream()
            .filter(k -> k.startsWith("/.schema/"))
            .collect(Collectors.toSet());
    assertTrue(schemaKeys.contains("/.schema/struct:Pose2d"));
    assertTrue(schemaKeys.contains("/.schema/struct:Translation2d"));
    assertTrue(schemaKeys.contains("/.schema/struct:Rotation2d"));
    assertTrue(schemaKeys.stream().anyMatch(k -> k.startsWith("/.schema/proto:")));

    // Later writes, including through subtables, still log values with the same schemas
    table.getSubtable("Sub").put("Pose", Pose2d.struct, new Pose2d(5, 6, new Rotation2d()));
    table.getSubtable("Sub").put("Translation", Translation2d.proto, new Translation2d(7, 8));
    assertEquals(
        new Pose2d(5, 6, new Rotation2d()), table.get("Sub/Pose", Pose2d.struct, new Pose2d()));
    assertEquals(
        new Translation2d(7, 8),
        table.get("Sub/Translation", Translation2d.proto, new Translation2d()));

    // Clones see the copied schemas and keep them when writing again
    LogTable clone = LogTable.clone(table);
    clone.put("Pose", Pose2d.struct, new Pose2d(9, 10, new Rotation2d()));
    clone.put("Translation", Translation2d.proto, new Translation2d(11, 12));
    assertEquals(
        schemaKeys,
        clone.getAll(false).keySet().stream()
            .filter(k -> k.startsWith("/.schema/"))
            .collect(Collectors.toSet()));
  }

  @Test
  public void TestStructArrayTypeStringReused() {
    LogTable table = new LogTable(0);
    table.put("Poses", Pose2d.struct, new Pose2d[] {new Pose2d(1, 2, new Rotation2d())});
    String typeString = table.get("Poses").customTypeStr;
    assertEquals("struct:Pose2d[]", typeString);

    Pose2d[] poses = {new Pose2d(3, 4, new Rotation2d()), new Pose2d(5, 6, new Rotation2d())};
    table.getSubtable("Sub").put("Poses", Pose2d.struct, poses);
    table.put("Poses", Pose2d.struct, poses);
    assertSame(typeString, table.get("Sub/Poses").customTypeStr);
    assertSame(typeString, table.get("Poses").customTypeStr);
    assertArrayEquals(poses, table.get("Poses", Pose2d.struct, new Pose2d[0]));
  }

  @Test
  public void TestIntArrayWithNullDefault() {
    LogTable table = new LogTable(0);
    int[] expected = new int[] {1, 2, 3};
    table.put("Ints", expected);

    int[] defaultValue = null;
    assertArrayEquals(expected, table.get("Ints", defaultValue));
    assertNull(table.get("Missing", defaultValue));
  }

  @Test
  public void TestNullValues() {
    LogTable table = new LogTable(0);

    // Every field in this class is null
    NullDefaultInputsAutoLogged source = new NullDefaultInputsAutoLogged();
    source.toLog(table);

    // Arrays with one null element
    table.put("Strings", new String[] {"a", null});
    table.put("Enums", new TestEnum[] {TestEnum.ALPHA, null});
    table.put("Structs", new Twist2d[] {new Twist2d(), null});
    table.put("Records", new TestRecord[] {new TestRecord(1, 2.0), null});

    assertTrue(table.getAll(true).isEmpty());
  }

  @Test
  public void TestNullValueAlerts() {
    LogTable table = new LogTable(0);

    // Fields that are null don't create an alert
    new NullDefaultInputsAutoLogged().toLog(table.getSubtable("NullFields"));

    // Repeated writes create one alert per field, and the last valid value is kept
    table.getSubtable("NullElements").put("Strings", new String[] {"a", "b"});
    for (int i = 0; i < 3; i++) {
      LogTable subtable = table.getSubtable("NullElements");
      subtable.put("Strings", new String[] {"c", null});
      subtable.put("Structs", new Twist2d[] {null, new Twist2d()});
    }
    assertArrayEquals(new String[] {"a", "b"}, table.get("NullElements/Strings").getStringArray());

    List<String> alerts =
        Arrays.stream(AlertSim.getActive())
            .map(alert -> alert.text)
            .filter(text -> text.contains("/Null"))
            .sorted()
            .toList();
    assertEquals(2, alerts.size());
    assertTrue(
        alerts
            .get(0)
            .contains("\"/NullElements/Strings\" because the element at index 1 is null."));
    assertTrue(
        alerts
            .get(1)
            .contains("\"/NullElements/Structs\" because the element at index 0 is null."));

    // The Driver Station doesn't support slashes in alert IDs
    assertTrue(Arrays.stream(AlertSim.getActive()).noneMatch(alert -> alert.id.contains("/")));
  }

  @Test
  public void TestRecordsWithNullComponents() {
    LogTable table = new LogTable(0);
    PoseRecord valid = new PoseRecord(new Pose2d(1.0, 2.0, new Rotation2d()), Mode.A);
    PoseRecord nullPose = new PoseRecord(null, Mode.A);
    PoseRecord nullMode = new PoseRecord(new Pose2d(), null);

    // The last valid value is kept
    table.put("NullRecords/Single", valid);
    table.put("NullRecords/Single", nullPose);
    assertEquals(valid, table.get("NullRecords/Single", nullMode));

    // Arrays and nested records are skipped
    table.put("NullRecords/Array", new PoseRecord[] {valid, nullMode});
    table.put("NullRecords/Nested", new NestedRecord(nullPose));
    assertNull(table.get("NullRecords/Array"));
    assertNull(table.get("NullRecords/Nested"));

    // Logging works again when the value is valid
    PoseRecord updated = new PoseRecord(new Pose2d(3.0, 4.0, new Rotation2d()), Mode.B);
    table.put("NullRecords/Single", updated);
    table.put("NullRecords/Nested", new NestedRecord(updated));
    assertEquals(updated, table.get("NullRecords/Single", valid));
    assertEquals(
        new NestedRecord(updated), table.get("NullRecords/Nested", new NestedRecord(valid)));

    List<String> alerts =
        Arrays.stream(AlertSim.getActive())
            .map(alert -> alert.text)
            .filter(text -> text.contains("/NullRecords/"))
            .sorted()
            .toList();
    assertEquals(3, alerts.size());
    assertTrue(alerts.get(0).contains("Array\" because record component \"mode\" is null."));
    assertTrue(alerts.get(1).contains("Nested\" because record component \"inner.pose\" is null."));
    assertTrue(alerts.get(2).contains("Single\" because record component \"pose\" is null."));
  }

  @Test
  public void TestStruct2dExplicitWithNullDefault() {
    LogTable table = new LogTable(0);
    Twist2d[][] expected =
        new Twist2d[][] {
          new Twist2d[] {new Twist2d(1.0, 2.0, 3.0)},
          new Twist2d[] {new Twist2d(4.0, 5.0, 6.0), new Twist2d(7.0, 8.0, 9.0)}
        };
    table.put("Twist2d", Twist2d.struct, expected);

    Twist2d[][] defaultValue = null;
    Twist2d[][] actual = table.get("Twist2d", Twist2d.struct, defaultValue);
    assertEquals(expected.length, actual.length);
    for (int i = 0; i < expected.length; i++) {
      assertArrayEquals(expected[i], actual[i]);
    }
  }

  @Test
  public void TestStructAndProtoWithClassAndNullDefault() {
    LogTable table = new LogTable(0);
    Twist2d expected = new Twist2d(1.0, 2.0, 3.0);
    table.put("TwistStruct", expected);
    table.put("TwistProto", Twist2d.proto, expected);

    Twist2d defaultValue = null;
    assertEquals(expected, table.get("TwistStruct", Twist2d.class, defaultValue));
    assertEquals(expected, table.get("TwistProto", Twist2d.class, defaultValue));
    assertNull(table.get("Missing", Twist2d.class, defaultValue));

    // 2-arg overloads with null default should not throw
    assertNull(assertDoesNotThrow(() -> table.get("TwistStruct", defaultValue)));
    assertNull(assertDoesNotThrow(() -> table.get("TwistProto", defaultValue)));
  }

  @Test
  public void TestStructArraysWithClassAndNullDefault() {
    LogTable table = new LogTable(0);
    Twist2d[] expected1d = new Twist2d[] {new Twist2d(1.0, 2.0, 3.0), new Twist2d(4.0, 5.0, 6.0)};
    Twist2d[][] expected2d = new Twist2d[][] {expected1d};
    table.put("Twist1d", expected1d);
    table.put("Twist2d", expected2d);

    Twist2d[] default1d = null;
    Twist2d[][] default2d = null;
    assertArrayEquals(expected1d, table.get("Twist1d", Twist2d.class, default1d));
    Twist2d[][] actual2d = table.get("Twist2d", Twist2d.class, default2d);
    assertEquals(1, actual2d.length);
    assertArrayEquals(expected1d, actual2d[0]);

    assertNull(assertDoesNotThrow(() -> table.get("Twist1d", default1d)));
    assertNull(assertDoesNotThrow(() -> table.get("Twist2d", default2d)));
  }

  @Test
  public void TestEnumsWithClassAndNullDefault() {
    LogTable table = new LogTable(0);
    TestEnum[] expected1d = new TestEnum[] {TestEnum.ALPHA, TestEnum.BETA};
    TestEnum[][] expected2d = new TestEnum[][] {expected1d};
    table.put("Enum", TestEnum.BETA);
    table.put("Enum1d", expected1d);
    table.put("Enum2d", expected2d);

    TestEnum defaultVal = null;
    TestEnum[] default1d = null;
    TestEnum[][] default2d = null;
    assertEquals(TestEnum.BETA, table.get("Enum", TestEnum.class, defaultVal));
    assertArrayEquals(expected1d, table.get("Enum1d", TestEnum.class, default1d));
    TestEnum[][] actual2d = table.get("Enum2d", TestEnum.class, default2d);
    assertEquals(1, actual2d.length);
    assertArrayEquals(expected1d, actual2d[0]);

    assertNull(assertDoesNotThrow(() -> table.get("Enum", defaultVal)));
    assertNull(assertDoesNotThrow(() -> table.get("Enum1d", default1d)));
    assertNull(assertDoesNotThrow(() -> table.get("Enum2d", default2d)));
  }

  @Test
  public void TestRecordsWithClassAndNullDefault() {
    LogTable table = new LogTable(0);
    TestRecord expected = new TestRecord(42, 3.14);
    TestRecord[] expected1d = new TestRecord[] {expected, new TestRecord(7, 2.71)};
    TestRecord[][] expected2d = new TestRecord[][] {expected1d};
    table.put("Rec", expected);
    table.put("Rec1d", expected1d);
    table.put("Rec2d", expected2d);

    TestRecord defaultVal = null;
    TestRecord[] default1d = null;
    TestRecord[][] default2d = null;
    assertEquals(expected, table.get("Rec", TestRecord.class, defaultVal));
    assertArrayEquals(expected1d, table.get("Rec1d", TestRecord.class, default1d));
    TestRecord[][] actual2d = table.get("Rec2d", TestRecord.class, default2d);
    assertEquals(1, actual2d.length);
    assertArrayEquals(expected1d, actual2d[0]);

    assertNull(assertDoesNotThrow(() -> table.get("Rec", defaultVal)));
    assertNull(assertDoesNotThrow(() -> table.get("Rec1d", default1d)));
    assertNull(assertDoesNotThrow(() -> table.get("Rec2d", default2d)));
  }

  @Test
  public void TestAutoLogReplayWithNullDefaults() {
    NullDefaultInputsAutoLogged source = new NullDefaultInputsAutoLogged();
    source.intArray = new int[] {10, 20};
    source.twist = new Twist2d(1.0, 2.0, 3.0);
    source.twistArray = new Twist2d[] {new Twist2d(4.0, 5.0, 6.0)};
    source.twist2dArray = new Twist2d[][] {source.twistArray};
    source.enumVal = TestEnum.BETA;
    source.enumArray = new TestEnum[] {TestEnum.ALPHA, TestEnum.BETA};
    source.enum2dArray = new TestEnum[][] {source.enumArray};
    source.recordVal = new TestRecord(1, 2.5);
    source.recordArray = new TestRecord[] {source.recordVal};
    source.record2dArray = new TestRecord[][] {source.recordArray};
    source.angle = Rotations.of(0.25);

    LogTable table = new LogTable(0);
    source.toLog(table);

    // Replay into a fresh AutoLogged instance where every field starts as null
    NullDefaultInputsAutoLogged replayed = new NullDefaultInputsAutoLogged();
    assertDoesNotThrow(() -> replayed.clone());
    assertDoesNotThrow(() -> replayed.fromLog(table));

    assertArrayEquals(source.intArray, replayed.intArray);
    assertEquals(source.twist, replayed.twist);
    assertArrayEquals(source.twistArray, replayed.twistArray);
    assertArrayEquals(source.twist2dArray[0], replayed.twist2dArray[0]);
    assertEquals(source.enumVal, replayed.enumVal);
    assertArrayEquals(source.enumArray, replayed.enumArray);
    assertArrayEquals(source.enum2dArray[0], replayed.enum2dArray[0]);
    assertEquals(source.recordVal, replayed.recordVal);
    assertArrayEquals(source.recordArray, replayed.recordArray);
    assertArrayEquals(source.record2dArray[0], replayed.record2dArray[0]);
    // Measure cannot be reconstructed from null default, so it logs an error and stays null
    assertNull(replayed.angle);
  }
}
