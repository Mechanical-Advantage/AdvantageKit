// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction.wpilog;

import io.avaje.json.JsonException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import org.littletonrobotics.junction.LogMetadataUtil;

/** Receiver-owned cache for immutable metadata snapshots. */
final class MetadataJsonCache {
  private static final String defaultJson =
      LogMetadataUtil.toJson(Map.of("source", "AdvantageKit"));
  private final Map<Map<String, Object>, Encoding> cache = new WeakHashMap<>();
  private final Map<String, String> defaults = new WeakHashMap<>();

  // Values must not reference metadata keys, their property values, or serialization exceptions.
  private record Encoding(String unit, String json) {}

  /**
   * Returns cached JSON, or null for an already reported failure. New failures are thrown once.
   *
   * <p>The metadata map and all nested values must remain immutable after being supplied. Cache
   * lookup relies on stable map equality and hash codes; updates must use a new immutable snapshot.
   *
   * @param metadata The immutable metadata snapshot, or null.
   * @param unit The fallback unit, or null.
   * @return Encoded metadata, or null for an already reported failure.
   */
  String get(Map<String, Object> metadata, String unit) {
    if (metadata == null || metadata.isEmpty()) {
      return getDefault(unit);
    }
    String effectiveUnit = metadata.get("unit") != null ? null : unit;
    Encoding cached = cache.get(metadata);
    if (cached != null && Objects.equals(cached.unit(), effectiveUnit)) {
      return cached.json();
    }
    try {
      String json = encode(metadata, effectiveUnit);
      cache.put(metadata, new Encoding(effectiveUnit, json));
      return json;
    } catch (JsonException exception) {
      cache.put(metadata, new Encoding(effectiveUnit, null));
      throw exception;
    }
  }

  void clear() {
    cache.clear();
    defaults.clear();
  }

  String getDefault(String unit) {
    return unit == null ? defaultJson : defaults.computeIfAbsent(unit, key -> encode(null, key));
  }

  private static String encode(Map<String, Object> metadata, String unit) {
    if ((metadata == null || metadata.isEmpty()) && unit == null) {
      return defaultJson;
    }
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("source", "AdvantageKit");
    if (metadata != null) {
      for (var property : metadata.entrySet()) {
        if (!"source".equals(property.getKey())) {
          properties.put(property.getKey(), property.getValue());
        }
      }
    }
    if (unit != null) {
      properties.putIfAbsent("unit", unit);
    }
    return LogMetadataUtil.toJson(properties);
  }
}
