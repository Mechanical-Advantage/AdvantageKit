// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.wpilib.math.controller.PIDController;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.tunable.ComplexTunable;
import org.wpilib.tunable.Selectable;
import org.wpilib.tunable.Tunable;
import org.wpilib.tunable.TunableBoolean;
import org.wpilib.tunable.TunableConfig;
import org.wpilib.tunable.TunableDouble;
import org.wpilib.tunable.TunableFloat;
import org.wpilib.tunable.TunableInt;
import org.wpilib.tunable.TunableLong;
import org.wpilib.tunable.TunableOption;
import org.wpilib.tunable.TunableRegistry;
import org.wpilib.tunable.TunableTable;
import org.wpilib.tunable.Tunables;
import org.wpilib.util.protobuf.ProtobufBuffer;
import org.wpilib.util.struct.StructBuffer;

/** Unit tests for {@link LoggedTunableBackend} live logging and deterministic replay. */
public class LoggedTunableBackendTest {
  private NetworkTableInstance ntInst;

  @BeforeEach
  public void setUp() {
    TunableRegistry.reset();
    ntInst = NetworkTableInstance.create();
  }

  @AfterEach
  public void tearDown() {
    TunableRegistry.reset();
    ntInst.close();
  }

  @Test
  public void testPrimitivesAndArraysLiveAndReplay() {
    // Live phase
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);
    liveBackend.start(false);

    TunableDouble liveDouble = Tunables.addDouble("doubleVal", 1.0);
    TunableBoolean liveBool = Tunables.addBoolean("boolVal", false);
    TunableInt liveInt = Tunables.addInt("intVal", 1);
    TunableLong liveLong = Tunables.addLong("longVal", 10L);
    TunableFloat liveFloat = Tunables.addFloat("floatVal", 0.5f);
    Tunable<String> liveStr = Tunables.addValue("strVal", "init");
    Tunable<double[]> liveDoubleArr = Tunables.addValue("doubleArr", new double[] {1.0});
    Tunable<int[]> liveIntArr = Tunables.addValue("intArr", new int[] {1});
    Tunable<String[]> liveStrArr = Tunables.addValue("strArr", new String[] {"a"});
    Tunable<byte[]> liveRaw = Tunables.addValue("rawVal", new byte[] {1});

    // Simulate remote NT client writes
    try (var pubDouble = ntInst.getDoubleTopic("/Tunables/doubleVal").publish();
        var pubBool = ntInst.getBooleanTopic("/Tunables/boolVal").publish();
        var pubInt = ntInst.getIntegerTopic("/Tunables/intVal").publish();
        var pubLong = ntInst.getIntegerTopic("/Tunables/longVal").publish();
        var pubFloat = ntInst.getFloatTopic("/Tunables/floatVal").publish();
        var pubStr = ntInst.getStringTopic("/Tunables/strVal").publish();
        var pubDoubleArr = ntInst.getDoubleArrayTopic("/Tunables/doubleArr").publish();
        var pubIntArr = ntInst.getIntegerArrayTopic("/Tunables/intArr").publish();
        var pubStrArr = ntInst.getStringArrayTopic("/Tunables/strArr").publish();
        var pubRaw = ntInst.getRawTopic("/Tunables/rawVal").publish("raw")) {
      pubDouble.set(3.5);
      pubBool.set(true);
      pubInt.set(42);
      pubLong.set(123456789012L);
      pubFloat.set(2.25f);
      pubStr.set("tuned");
      pubDoubleArr.set(new double[] {2.0, 4.0});
      pubIntArr.set(new long[] {7, 8, 9});
      pubStrArr.set(new String[] {"x", "y"});
      pubRaw.set(new byte[] {9, 8, 7});
      ntInst.flushLocal();
    }

    LogTable cycle1 = new LogTable(1000);
    liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));

    assertEquals(3.5, liveDouble.get());
    assertTrue(liveBool.get());
    assertEquals(42, liveInt.get());
    assertEquals(123456789012L, liveLong.get());
    assertEquals(2.25f, liveFloat.get());
    assertEquals("tuned", liveStr.get());
    assertArrayEquals(new double[] {2.0, 4.0}, liveDoubleArr.get());
    assertArrayEquals(new int[] {7, 8, 9}, liveIntArr.get());
    assertArrayEquals(new String[] {"x", "y"}, liveStrArr.get());
    assertArrayEquals(new byte[] {9, 8, 7}, liveRaw.get());

    // Replay phase
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    TunableDouble repDouble = Tunables.addDouble("doubleVal", 1.0);
    TunableBoolean repBool = Tunables.addBoolean("boolVal", false);
    TunableInt repInt = Tunables.addInt("intVal", 1);
    TunableLong repLong = Tunables.addLong("longVal", 10L);
    TunableFloat repFloat = Tunables.addFloat("floatVal", 0.5f);
    Tunable<String> repStr = Tunables.addValue("strVal", "init");
    Tunable<double[]> repDoubleArr = Tunables.addValue("doubleArr", new double[] {1.0});
    Tunable<int[]> repIntArr = Tunables.addValue("intArr", new int[] {1});
    Tunable<String[]> repStrArr = Tunables.addValue("strArr", new String[] {"a"});
    Tunable<byte[]> repRaw = Tunables.addValue("rawVal", new byte[] {1});

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));

    assertEquals(3.5, repDouble.get());
    assertTrue(repBool.get());
    assertEquals(42, repInt.get());
    assertEquals(123456789012L, repLong.get());
    assertEquals(2.25f, repFloat.get());
    assertEquals("tuned", repStr.get());
    assertArrayEquals(new double[] {2.0, 4.0}, repDoubleArr.get());
    assertArrayEquals(new int[] {7, 8, 9}, repIntArr.get());
    assertArrayEquals(new String[] {"x", "y"}, repStrArr.get());
    assertArrayEquals(new byte[] {9, 8, 7}, repRaw.get());
  }

  @Test
  public void testStructStructArrayAndProtobufLiveAndReplay() throws Exception {
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);
    liveBackend.start(false);

    Tunable<Pose2d> liveStruct = Tunables.addValue("pose", new Pose2d());
    Tunable<Translation2d[]> liveStructArr =
        Tunables.addValue("translations", new Translation2d[0]);
    Tunable<Pose2d> liveProto = Tunable.create(new Pose2d(), Pose2d.proto);
    Tunables.publish("poseProto", liveProto);

    Pose2d targetPose = new Pose2d(1.5, 2.5, Rotation2d.fromDegrees(90.0));
    Translation2d[] targetTranslations =
        new Translation2d[] {new Translation2d(1.0, 2.0), new Translation2d(3.0, 4.0)};

    StructBuffer<Pose2d> poseBuf = StructBuffer.create(Pose2d.struct);
    StructBuffer<Translation2d> transBuf = StructBuffer.create(Translation2d.struct);
    ProtobufBuffer<Pose2d, ?> protoBuf = ProtobufBuffer.create(Pose2d.proto);

    try (var pubPose = ntInst.getRawTopic("/Tunables/pose").publish(Pose2d.struct.getTypeString());
        var pubTrans =
            ntInst
                .getRawTopic("/Tunables/translations")
                .publish(Translation2d.struct.getTypeString() + "[]");
        var pubProto =
            ntInst.getRawTopic("/Tunables/poseProto").publish(Pose2d.proto.getTypeString())) {
      ByteBuffer bb1 = poseBuf.write(targetPose);
      byte[] b1 = new byte[bb1.position()];
      bb1.position(0);
      bb1.get(b1);
      pubPose.set(b1);

      ByteBuffer bb2 = transBuf.writeArray(targetTranslations);
      byte[] b2 = new byte[bb2.position()];
      bb2.position(0);
      bb2.get(b2);
      pubTrans.set(b2);

      ByteBuffer bb3 = protoBuf.write(targetPose);
      byte[] b3 = new byte[bb3.position()];
      bb3.position(0);
      bb3.get(b3);
      pubProto.set(b3);
      ntInst.flushLocal();
    }

    LogTable cycle1 = new LogTable(1000);
    liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));

    assertEquals(targetPose, liveStruct.get());
    assertArrayEquals(targetTranslations, liveStructArr.get());
    assertEquals(targetPose, liveProto.get());

    // Also test null struct tune (empty raw payload)
    try (var pubPose =
        ntInst.getRawTopic("/Tunables/pose").publish(Pose2d.struct.getTypeString())) {
      pubPose.set(new byte[0]);
      ntInst.flushLocal();
    }
    LogTable cycle2 = LogTable.clone(cycle1);
    cycle2.setTimestampNanos(2000);
    liveBackend.updateInputs(cycle2.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertNull(liveStruct.get());

    // Replay both cycles
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    Tunable<Pose2d> repStruct = Tunables.addValue("pose", new Pose2d());
    Tunable<Translation2d[]> repStructArr = Tunables.addValue("translations", new Translation2d[0]);
    Tunable<Pose2d> repProto = Tunable.create(new Pose2d(), Pose2d.proto);
    Tunables.publish("poseProto", repProto);

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(targetPose, repStruct.get());
    assertArrayEquals(targetTranslations, repStructArr.get());
    assertEquals(targetPose, repProto.get());

    replayBackend.updateInputs(cycle2.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertNull(repStruct.get());
  }

  @Test
  public void testCoalescingAndCanonicalOrder() {
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);
    liveBackend.start(false);

    List<String> liveCallbackOrder = new ArrayList<>();
    TunableDouble z =
        TunableDouble.createConfig(
            0.0, TunableConfig.of(TunableOption.onTune(() -> liveCallbackOrder.add("z"))));
    TunableDouble a =
        TunableDouble.createConfig(
            0.0, TunableConfig.of(TunableOption.onTune(() -> liveCallbackOrder.add("a"))));
    // Publish in reverse order and write in reverse order, with multiple writes to z.
    Tunables.publish("z", z);
    Tunables.publish("a", a);

    try (var pubZ = ntInst.getDoubleTopic("/Tunables/z").publish();
        var pubA = ntInst.getDoubleTopic("/Tunables/a").publish()) {
      pubZ.set(1.0);
      pubZ.set(2.0);
      pubZ.set(3.0);
      pubA.set(10.0);
      ntInst.flushLocal();
    }

    LogTable cycle1 = new LogTable(1000);
    liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));

    // Coalesced to 1 tune per path, applied in sorted path order: /a before /z.
    assertEquals(List.of("a", "z"), liveCallbackOrder);
    assertEquals(10.0, a.get());
    assertEquals(3.0, z.get());
    assertEquals(1L, TunableRegistry.getTuneRevision(a));
    assertEquals(1L, TunableRegistry.getTuneRevision(z));

    // Replay matches exact order and values
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    List<String> replayCallbackOrder = new ArrayList<>();
    TunableDouble repZ =
        TunableDouble.createConfig(
            0.0, TunableConfig.of(TunableOption.onTune(() -> replayCallbackOrder.add("z"))));
    TunableDouble repA =
        TunableDouble.createConfig(
            0.0, TunableConfig.of(TunableOption.onTune(() -> replayCallbackOrder.add("a"))));
    Tunables.publish("z", repZ);
    Tunables.publish("a", repA);

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));

    assertEquals(List.of("a", "z"), replayCallbackOrder);
    assertEquals(10.0, repA.get());
    assertEquals(3.0, repZ.get());
    assertEquals(1L, TunableRegistry.getTuneRevision(repA));
    assertEquals(1L, TunableRegistry.getTuneRevision(repZ));
  }

  @Test
  public void testSameValueConsecutiveTunesAndLocalMutationPreserved() {
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);
    liveBackend.start(false);

    AtomicInteger liveHits = new AtomicInteger();
    TunableBoolean liveCmd =
        TunableBoolean.createConfig(
            false, TunableConfig.of(TunableOption.onTune(liveHits::incrementAndGet)));
    Tunables.publish("cmd/running", liveCmd);

    LogTable cycle1 = new LogTable(1000);
    LogTable cycle2;
    LogTable cycle3;
    try (var pub = ntInst.getBooleanTopic("/Tunables/cmd/running").publish()) {
      // Cycle 1: remote tunes to true
      pub.set(true);
      ntInst.flushLocal();
      liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
      assertEquals(1, liveHits.get());
      assertTrue(liveCmd.get());

      // Cycle 2: local code sets to false and pushes to NT; no remote tune
      liveCmd.set(false);
      TunableRegistry.update();
      ntInst.flushLocal();
      cycle2 = LogTable.clone(cycle1);
      cycle2.setTimestampNanos(2000);
      liveBackend.updateInputs(cycle2.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
      assertEquals(1, liveHits.get());

      // Cycle 3: remote tunes to true AGAIN (same value as cycle 1)
      pub.set(true);
      ntInst.flushLocal();
      cycle3 = LogTable.clone(cycle2);
      cycle3.setTimestampNanos(3000);
      liveBackend.updateInputs(cycle3.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
      assertEquals(2, liveHits.get());
      assertTrue(liveCmd.get());
    }

    // Replay all 3 cycles
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    AtomicInteger repHits = new AtomicInteger();
    TunableBoolean repCmd =
        TunableBoolean.createConfig(
            false, TunableConfig.of(TunableOption.onTune(repHits::incrementAndGet)));
    Tunables.publish("cmd/running", repCmd);

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(1, repHits.get());
    assertTrue(repCmd.get());

    // Local mutation during cycle 2 must NOT be overwritten by cycle 1's logged value
    repCmd.set(false);
    replayBackend.updateInputs(cycle2.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(1, repHits.get());
    assertEquals(false, repCmd.get());

    // Cycle 3 re-triggers with same value
    replayBackend.updateInputs(cycle3.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(2, repHits.get());
    assertTrue(repCmd.get());
    assertEquals(2L, TunableRegistry.getTuneRevision(repCmd));
  }

  @Test
  public void testSelectablePreStartRegistrationAndRobustInitialValue() {
    // Pre-populate NT with an existing selection BEFORE backend starts (simulates dashboard already
    // open or persistent value).
    var prePub = ntInst.getStringTopic("/Tunables/Auto/selected/tune").publish();
    prePub.set("Auto B");
    ntInst.flushLocal();

    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);

    // Publish Selectable BEFORE start() (simulates Robot field initializer before Logger.start())
    Selectable<Integer> liveChooser = new Selectable<>();
    liveChooser.addDefault("Auto A", 1);
    liveChooser.add("Auto B", 2);
    List<String> liveEvents = new ArrayList<>();
    liveChooser.onChange((name, val) -> liveEvents.add(name + ":" + val));
    Tunables.publish("Auto", liveChooser);

    // Must NOT have read NT synchronously inside publish()
    assertEquals("Auto A", liveChooser.getSelectedName());
    assertTrue(liveEvents.isEmpty());

    // Start live backend and run first input update
    liveBackend.start(false);
    LogTable cycle0 = new LogTable(1000);
    liveBackend.updateInputs(cycle0.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    TunableRegistry.update();

    assertEquals("Auto B", liveChooser.getSelectedName());
    assertEquals(2, liveChooser.getSelected());
    assertEquals(List.of("Auto B:2"), liveEvents);
    prePub.close();

    // Replay: even if NT has a completely different value, replay must ignore NT and use log
    var decoyPub = ntInst.getStringTopic("/Tunables/Auto/selected/tune").publish();
    decoyPub.set("Auto A");
    ntInst.flushLocal();

    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);

    Selectable<Integer> repChooser = new Selectable<>();
    repChooser.addDefault("Auto A", 1);
    repChooser.add("Auto B", 2);
    List<String> repEvents = new ArrayList<>();
    repChooser.onChange((name, val) -> repEvents.add(name + ":" + val));
    Tunables.publish("Auto", repChooser);

    replayBackend.start(true);
    replayBackend.updateInputs(cycle0.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    TunableRegistry.update();

    assertEquals("Auto B", repChooser.getSelectedName());
    assertEquals(2, repChooser.getSelected());
    assertEquals(List.of("Auto B:2"), repEvents);
    decoyPub.close();
  }

  @Test
  public void testPidControllerAndComplexUpdateInReplay() {
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);
    liveBackend.start(false);

    PIDController livePid = new PIDController(1.0, 0.0, 0.0);
    Tunables.publish("pid", livePid);

    try (var pubP = ntInst.getDoubleTopic("/Tunables/pid/p").publish();
        var pubD = ntInst.getDoubleTopic("/Tunables/pid/d").publish()) {
      pubP.set(4.2);
      pubD.set(0.15);
      ntInst.flushLocal();
    }

    LogTable cycle1 = new LogTable(1000);
    liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(4.2, livePid.getP());
    assertEquals(0.15, livePid.getD());

    // Replay
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    PIDController repPid = new PIDController(1.0, 0.0, 0.0);
    Tunables.publish("pid", repPid);

    AtomicInteger complexUpdates = new AtomicInteger();
    ComplexTunable countingComplex =
        new ComplexTunable() {
          @Override
          public void publishTunable(TunableTable table) {}

          @Override
          public void updateTunable() {
            complexUpdates.incrementAndGet();
          }
        };
    Tunables.publish("customComplex", countingComplex);

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    TunableRegistry.update();

    assertEquals(4.2, repPid.getP());
    assertEquals(0.15, repPid.getD());
    assertEquals(1, complexUpdates.get());
  }

  @Test
  public void testCustomNtPrefixConfiguredBeforeStart() {
    assertEquals("/Tunables", LoggedTunableBackend.normalizeNtPrefix("/Tunables"));
    assertEquals("/Tunables", LoggedTunableBackend.normalizeNtPrefix("Tunables/"));
    assertEquals("/Custom/Sub", LoggedTunableBackend.normalizeNtPrefix("//Custom//Sub//"));
    assertEquals("", LoggedTunableBackend.normalizeNtPrefix(""));
    assertEquals("", LoggedTunableBackend.normalizeNtPrefix("/"));
    assertEquals("", LoggedTunableBackend.normalizeNtPrefix(null));

    // Register backend with default prefix and publish tunables before changing prefix
    LoggedTunableBackend liveBackend = new LoggedTunableBackend(ntInst, "/Tunables");
    TunableRegistry.registerBackend("", liveBackend);

    TunableDouble liveVal = Tunables.addDouble("gain", 1.0);
    PIDController livePid = new PIDController(0.5, 0.0, 0.0);
    Tunables.publish("pid", livePid);

    // Change prefix before start(); pre-existing entries should publish under the new prefix
    liveBackend.setNtPrefix("CustomTuning/");
    liveBackend.start(false);

    // Changing prefix after start() should be ignored
    liveBackend.setNtPrefix("/IgnoredAfterStart");

    try (var subVal = ntInst.getDoubleTopic("/CustomTuning/gain").subscribe(0.0);
        var subType = ntInst.getStringTopic("/CustomTuning/pid/.type").subscribe("");
        var subDefault = ntInst.getDoubleTopic("/Tunables/gain").subscribe(-1.0);
        var pubVal = ntInst.getDoubleTopic("/CustomTuning/gain").publish();
        var pubP = ntInst.getDoubleTopic("/CustomTuning/pid/p").publish()) {
      ntInst.flushLocal();
      assertEquals(1.0, subVal.get());
      assertEquals("PIDController", subType.get());
      assertEquals(-1.0, subDefault.get());

      pubVal.set(2.5);
      pubP.set(3.0);
      ntInst.flushLocal();
    }

    LogTable cycle1 = new LogTable(1000);
    liveBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(2.5, liveVal.get());
    assertEquals(3.0, livePid.getP());

    // Replay works regardless of NT prefix because TunableInputs logs normalized paths
    TunableRegistry.reset();
    LoggedTunableBackend replayBackend = new LoggedTunableBackend(ntInst, "/DifferentPrefix");
    TunableRegistry.registerBackend("", replayBackend);
    replayBackend.start(true);

    TunableDouble repVal = Tunables.addDouble("gain", 1.0);
    PIDController repPid = new PIDController(0.5, 0.0, 0.0);
    Tunables.publish("pid", repPid);

    replayBackend.updateInputs(cycle1.getSubtable(LoggedTunableBackend.LOG_TABLE_NAME));
    assertEquals(2.5, repVal.get());
    assertEquals(3.0, repPid.getP());
  }
}
