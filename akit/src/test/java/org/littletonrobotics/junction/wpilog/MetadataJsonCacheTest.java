// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.avaje.json.JsonException;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.littletonrobotics.junction.LogMetadataUtil;

class MetadataJsonCacheTest {
  private static final class UnsupportedMetadata {}

  @Test
  void reusesJsonAndHandlesMetadataAndUnitChanges() {
    MetadataJsonCache cache = new MetadataJsonCache();
    String defaultVolts = cache.getDefault("volts");
    assertSame(defaultVolts, cache.get(null, new String("volts")));
    assertEquals(
        Map.of("source", "AdvantageKit", "unit", "amps"),
        LogMetadataUtil.fromJson(cache.getDefault("amps")));
    assertSame(defaultVolts, cache.get(Map.of(), "volts"));
    assertEquals(
        Map.of("source", "AdvantageKit", "unit", "volts"), LogMetadataUtil.fromJson(defaultVolts));
    Map<String, Object> initial = Map.of("detail", "initial");
    String json = cache.get(initial, "volts");
    assertSame(json, cache.get(initial, new String("volts")));
    assertEquals(
        Map.of("source", "AdvantageKit", "detail", "initial", "unit", "volts"),
        LogMetadataUtil.fromJson(json));
    assertEquals("amps", LogMetadataUtil.fromJson(cache.get(initial, "amps")).get("unit"));
    assertEquals(
        "updated",
        LogMetadataUtil.fromJson(cache.get(Map.of("detail", "updated"), "volts")).get("detail"));
    assertEquals("initial", LogMetadataUtil.fromJson(cache.get(initial, "volts")).get("detail"));

    Map<String, Object> explicit = Map.of("unit", "radians");
    String explicitJson = cache.get(explicit, "volts");
    assertSame(explicitJson, cache.get(explicit, "amps"));
    assertEquals("radians", LogMetadataUtil.fromJson(explicitJson).get("unit"));

    Map<String, Object> nullUnit = Collections.singletonMap("unit", null);
    String nullUnitJson = cache.get(nullUnit, "volts");
    assertEquals(
        Map.of("source", "AdvantageKit", "unit", "volts"), LogMetadataUtil.fromJson(nullUnitJson));
    assertSame(nullUnitJson, cache.get(nullUnit, new String("volts")));
    assertEquals(
        Map.of("source", "AdvantageKit", "unit", "amps"),
        LogMetadataUtil.fromJson(cache.get(nullUnit, "amps")));
    assertEquals(
        Map.of("source", "AdvantageKit"), LogMetadataUtil.fromJson(cache.get(nullUnit, null)));
  }

  @Test
  void suppressesRepeatedFailuresAndRetriesChangedInputs() {
    MetadataJsonCache cache = new MetadataJsonCache();
    Map<String, Object> invalid = Map.of("detail", new UnsupportedMetadata());
    assertThrows(JsonException.class, () -> cache.get(invalid, "volts"));
    assertNull(cache.get(invalid, "volts"));
    assertThrows(JsonException.class, () -> cache.get(invalid, "amps"));
    assertEquals(
        "recovered",
        LogMetadataUtil.fromJson(cache.get(Map.of("detail", "recovered"), "amps")).get("detail"));
    cache.clear();
    assertThrows(JsonException.class, () -> cache.get(invalid, "amps"));
  }
}
