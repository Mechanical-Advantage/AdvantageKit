// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import java.util.Map;

/** Utilities for serializing and parsing JSON field metadata. */
public class LogMetadataUtil {
  private static final ObjectMapper mapper = new ObjectMapper();
  private static final TypeReference<Map<String, Object>> mapType =
      new TypeReference<Map<String, Object>>() {};

  private LogMetadataUtil() {}

  /**
   * Serializes a metadata map or property value to a JSON string.
   *
   * @param value The metadata map or property value to serialize.
   * @return The serialized JSON string.
   */
  public static String toJson(Object value) {
    try {
      return mapper.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new RuntimeException("[AdvantageKit] Failed to serialize metadata JSON.", e);
    }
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
      Map<String, Object> parsed = mapper.readValue(json, mapType);
      return parsed != null ? parsed : Collections.emptyMap();
    } catch (JsonProcessingException e) {
      return Collections.emptyMap();
    }
  }
}
