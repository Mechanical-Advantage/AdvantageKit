// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import io.avaje.json.JsonException;
import io.avaje.jsonb.JsonType;
import io.avaje.jsonb.Jsonb;
import io.avaje.jsonb.Types;
import java.util.Collections;
import java.util.Map;

/** Utilities for serializing and parsing JSON field metadata. */
public class LogMetadataUtil {
  private static final Jsonb jsonb = Jsonb.instance();
  private static final JsonType<Object> valueType = jsonb.type(Object.class);
  private static final JsonType<Map<String, Object>> mapType =
      jsonb.type(Types.mapOf(Object.class));

  private LogMetadataUtil() {}

  /**
   * Serializes a metadata map or property value to a JSON string.
   *
   * @param value The metadata map or property value to serialize.
   * @return The serialized JSON string.
   */
  public static String toJson(Object value) {
    return valueType.toJson(value);
  }

  /**
   * Parses a JSON metadata object string into a map, or returns an empty map if invalid.
   *
   * @param json The JSON metadata object string to parse.
   * @return The parsed metadata map, or an empty map if null, empty, or invalid.
   */
  public static Map<String, Object> fromJson(String json) {
    if (json == null || json.isEmpty()) {
      return Collections.emptyMap();
    }
    try {
      Map<String, Object> parsed = mapType.fromJson(json);
      return parsed != null ? parsed : Collections.emptyMap();
    } catch (JsonException e) {
      return Collections.emptyMap();
    }
  }
}
