// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.littletonrobotics.junction.inputs.LoggableInputs;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.units.Measure;
import org.wpilib.units.Unit;
import org.wpilib.units.Units;
import org.wpilib.util.WPISerializable;
import org.wpilib.util.protobuf.Protobuf;
import org.wpilib.util.protobuf.ProtobufBuffer;
import org.wpilib.util.struct.Struct;
import org.wpilib.util.struct.StructBuffer;
import org.wpilib.util.struct.StructSerializable;
import us.hebi.quickbuf.ProtoMessage;

/** A table of logged data in allowable types. Can reference another higher level table. */
public class LogTable {
  private final String prefix;
  private final int depth;
  private final SharedTimestamp timestamp;
  private final Map<String, LogValue> data;
  private final Map<String, Map<String, Object>> metadata;
  private final Map<String, StructBuffer<?>> structBuffers;
  private final Map<String, ProtobufBuffer<?, ?>> protoBuffers;
  private final Map<String, Struct<?>> structTypeCache;
  private final Map<String, Protobuf<?, ?>> protoTypeCache;
  private final Set<String> registeredStructSchemas;
  private final Set<String> registeredProtoSchemas;
  private final Map<String, String> structArrayTypeStrings;
  private final Map<String, Map<String, String>> fullKeyCache;
  private Map<String, String> fullKeys;

  private static final Map<String, Optional<Unit>> unitsByName = new ConcurrentHashMap<>();

  /** Timestamp wrapper to enable passing by reference to subtables. */
  private static class SharedTimestamp {
    public long value = 0;

    public SharedTimestamp(long value) {
      this.value = value;
    }
  }

  /** Creates a new LogTable. */
  private LogTable(
      String prefix,
      int depth,
      SharedTimestamp timestamp,
      Map<String, LogValue> data,
      Map<String, Map<String, Object>> metadata,
      Map<String, StructBuffer<?>> structBuffers,
      Map<String, ProtobufBuffer<?, ?>> protoBuffers,
      Map<String, Struct<?>> structTypeCache,
      Map<String, Protobuf<?, ?>> protoTypeCache,
      Set<String> registeredStructSchemas,
      Set<String> registeredProtoSchemas,
      Map<String, String> structArrayTypeStrings,
      Map<String, Map<String, String>> fullKeyCache) {
    this.prefix = prefix;
    this.depth = depth;
    this.timestamp = timestamp;
    this.data = data;
    this.metadata = metadata;
    this.structBuffers = structBuffers;
    this.protoBuffers = protoBuffers;
    this.structTypeCache = structTypeCache;
    this.protoTypeCache = protoTypeCache;
    this.registeredStructSchemas = registeredStructSchemas;
    this.registeredProtoSchemas = registeredProtoSchemas;
    this.structArrayTypeStrings = structArrayTypeStrings;
    this.fullKeyCache = fullKeyCache;
  }

  /**
   * Creates a new LogTable, to serve as the root table.
   *
   * @param timestamp The timestamp for the table in nanoseconds.
   */
  public LogTable(long timestamp) {
    this(
        "/",
        0,
        new SharedTimestamp(timestamp),
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashSet<>(),
        new HashSet<>(),
        new HashMap<>(),
        new HashMap<>());
  }

  /**
   * Creates a new LogTable, to reference a subtable.
   *
   * @param prefix The subtable prefix.
   * @param parent The parent table.
   */
  private LogTable(String prefix, LogTable parent) {
    this(
        prefix,
        parent.depth + 1,
        parent.timestamp,
        parent.data,
        parent.metadata,
        parent.structBuffers,
        parent.protoBuffers,
        parent.structTypeCache,
        parent.protoTypeCache,
        parent.registeredStructSchemas,
        parent.registeredProtoSchemas,
        parent.structArrayTypeStrings,
        parent.fullKeyCache);
  }

  /**
   * Creates a new LogTable, copying data from the given source. The original table can be safely
   * modified without affecting the copy.
   *
   * @param source The source table.
   * @return The new table.
   */
  public static LogTable clone(LogTable source) {
    Map<String, LogValue> data = new HashMap<String, LogValue>();
    data.putAll(source.data);
    Map<String, Map<String, Object>> metadata = new HashMap<>(source.metadata);
    return new LogTable(
        source.prefix,
        source.depth,
        new SharedTimestamp(source.timestamp.value),
        data,
        metadata,
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashMap<>(),
        new HashSet<>(),
        new HashSet<>(),
        new HashMap<>(),
        new HashMap<>());
  }

  /**
   * Updates the timestamp of the table in nanoseconds.
   *
   * @param timestamp The new timestamp in nanoseconds.
   */
  public void setTimestampNanos(long timestamp) {
    this.timestamp.value = timestamp;
  }

  /**
   * Returns the timestamp of the table in nanoseconds.
   *
   * @return The timestamp in nanoseconds.
   */
  public long getTimestampNanos() {
    return timestamp.value;
  }

  /**
   * Creates a new LogTable for referencing a single subtable. Modifications to the subtable will be
   * reflected in the original object.
   *
   * @param tableName The name of the subtable. Do not include a trailing slash.
   * @return The subtable object.
   */
  public LogTable getSubtable(String tableName) {
    return new LogTable(prefix + tableName + "/", this);
  }

  /**
   * Returns a set of all values from the table. If reading a single subtable, the data will be a
   * copy. Otherwise, it will be a reference.
   *
   * @param subtableOnly If true, include only values in the subtable (no prefix). If false, include
   *     all values.
   * @return Map of the requested data.
   */
  public Map<String, LogValue> getAll(boolean subtableOnly) {
    if (subtableOnly) {
      Map<String, LogValue> result = new HashMap<String, LogValue>();
      for (Map.Entry<String, LogValue> field : data.entrySet()) {
        if (field.getKey().startsWith(prefix)) {
          result.put(field.getKey().substring(prefix.length()), field.getValue());
        }
      }
      return result;
    } else {
      return data;
    }
  }

  /**
   * Sets a metadata property for a field.
   *
   * @param key The field name.
   * @param property The metadata property name.
   * @param value The JSON-serializable property value.
   */
  public void setMetadata(String key, String property, Object value) {
    if (key == null || property == null || value == null) return;
    if (value instanceof Double && !Double.isFinite((Double) value)) return;
    String fullKey = prefix + key;
    Map<String, Object> existing = metadata.get(fullKey);
    if (existing != null && value.equals(existing.get(property))) {
      return;
    }

    // Copy-on-write for thread safety
    Map<String, Object> updated = existing == null ? new HashMap<>() : new HashMap<>(existing);
    updated.put(property, value);
    metadata.put(fullKey, Collections.unmodifiableMap(updated));
  }

  /**
   * Returns an unmodifiable map of metadata properties for a field, or null if none are set.
   *
   * @param key The field name.
   * @return Map of property name to value, or null.
   */
  public Map<String, Object> getMetadata(String key) {
    return metadata.get(prefix + key);
  }

  /**
   * Returns all field metadata maps from the table. If reading a single subtable, the outer map
   * will be a copy with stripped prefixes. Otherwise, it will be a reference.
   *
   * @param subtableOnly If true, include only fields in the subtable (no prefix). If false, include
   *     all fields.
   * @return Map of field key to unmodifiable property map.
   */
  public Map<String, Map<String, Object>> getAllMetadata(boolean subtableOnly) {
    if (subtableOnly) {
      Map<String, Map<String, Object>> result = new HashMap<>();
      for (Map.Entry<String, Map<String, Object>> entry : metadata.entrySet()) {
        if (entry.getKey().startsWith(prefix)) {
          result.put(entry.getKey().substring(prefix.length()), entry.getValue());
        }
      }
      return result;
    } else {
      return metadata;
    }
  }

  /** Returns the full key for a field in this table, reusing previously built keys. */
  private String fullKey(String key) {
    if (fullKeys == null) {
      fullKeys = fullKeyCache.computeIfAbsent(prefix, p -> new HashMap<>());
    }
    String fullKey = fullKeys.get(key);
    if (fullKey == null) {
      fullKey = prefix + key;
      fullKeys.put(key, fullKey);
    }
    return fullKey;
  }

  /**
   * Checks whether the field can be updated with the specified type (it doesn't exist or is already
   * the correct type). Sends a warning to the Driver Station if the existing type is different.
   */
  private boolean writeAllowed(String fullKey, LoggableType type, String customTypeStr) {
    LogValue currentValue = data.get(fullKey);
    if (currentValue == null) {
      return true;
    }
    if (!currentValue.type.equals(type)) {
      DriverStationErrors.reportWarning(
          "[AdvantageKit] Failed to write to field \""
              + fullKey
              + "\" - attempted to write "
              + type
              + " value but expected "
              + currentValue.type,
          true);
      return false;
    }
    if (currentValue.customTypeStr != customTypeStr
        && !currentValue.customTypeStr.equals(customTypeStr)) {
      DriverStationErrors.reportWarning(
          "[AdvantageKit] Failed to write to field \""
              + fullKey
              + "\" - attempted to write "
              + customTypeStr
              + " value but expected "
              + currentValue.customTypeStr,
          true);
      return false;
    }
    return true;
  }

  /**
   * Writes a new generic value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, LogValue value) {
    if (value == null) return;
    String fullKey = fullKey(key);
    if (writeAllowed(fullKey, value.type, value.customTypeStr)) {
      data.put(fullKey, value);
    }
  }

  /**
   * Writes a new Raw value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, byte[] value) {
    if (value == null) return;
    byte[] valueClone = new byte[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new 2D Raw value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, byte[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Boolean value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, boolean value) {
    put(key, new LogValue(value, null));
  }

  /**
   * Writes a new BooleanArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, boolean[] value) {
    if (value == null) return;
    boolean[] valueClone = new boolean[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new 2D BooleanArray value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, boolean[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Integer value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, int value) {
    put(key, (long) value);
  }

  /**
   * Writes a new IntegerArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, int[] value) {
    if (value == null) return;
    long[] valueClone = new long[value.length];
    for (int i = 0; i < value.length; i++) {
      valueClone[i] = value[i];
    }
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new 2D IntegerArray value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, int[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Integer value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, long value) {
    put(key, new LogValue(value, null));
  }

  /**
   * Writes a new IntegerArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, long[] value) {
    if (value == null) return;
    long[] valueClone = new long[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new 2D IntegerArray value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, long[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Float value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, float value) {
    put(key, new LogValue(value, null));
  }

  /**
   * Writes a new Float value to the table with units. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   * @param unit The unit to save as metadata.
   */
  public void put(String key, float value, String unit) {
    put(key, new LogValue(value, null, unit));
  }

  /**
   * Writes a new FloatArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, float[] value) {
    if (value == null) return;
    float[] valueClone = new float[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new FloatArray value to the table with units. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   * @param unit The unit to save as metadata.
   */
  public void put(String key, float[] value, String unit) {
    if (value == null) return;
    float[] valueClone = new float[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null, unit));
  }

  /**
   * Writes a new 2D FloatArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, float[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Double value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, double value) {
    put(key, new LogValue(value, null));
  }

  /**
   * Writes a new Double value to the table with units. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   * @param unit The unit to save as metadata.
   */
  public void put(String key, double value, String unit) {
    put(key, new LogValue(value, null, unit));
  }

  /**
   * Writes a new DoubleArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, double[] value) {
    if (value == null) return;
    double[] valueClone = new double[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new DoubleArray value to the table with units. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   * @param unit The unit to save as metadata.
   */
  public void put(String key, double[] value, String unit) {
    if (value == null) return;
    double[] valueClone = new double[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null, unit));
  }

  /**
   * Writes a new 2D DoubleArray value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, double[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new String value to the table. Skipped if the key already exists as a different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, String value) {
    if (value == null) return;
    put(key, new LogValue(value, null));
  }

  /**
   * Writes a new StringArray value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, String[] value) {
    if (value == null || Arrays.asList(value).contains(null)) return;
    String[] valueClone = new String[value.length];
    System.arraycopy(value, 0, valueClone, 0, value.length);
    put(key, new LogValue(valueClone, null));
  }

  /**
   * Writes a new 2D StringArray value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param key The field name.
   * @param value The field value.
   */
  public void put(String key, String[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new enum value to the table. Skipped if the key already exists as a different type.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param value The field value.
   */
  public <E extends Enum<E>> void put(String key, E value) {
    if (value == null) return;
    put(key, new LogValue(value.name(), null));
  }

  /**
   * Writes a new enum array value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param value The field value.
   */
  public <E extends Enum<E>> void put(String key, E[] value) {
    if (value == null || Arrays.asList(value).contains(null)) return;
    String[] stringValues = new String[value.length];
    for (int i = 0; i < value.length; i++) {
      stringValues[i] = value[i].name();
    }
    put(key, new LogValue(stringValues, null));
  }

  /**
   * Writes a new 2D enum array value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param value The field value.
   */
  public <E extends Enum<E>> void put(String key, E[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Writes a new Measure value to the table. Skipped if the key already exists as a different type.
   *
   * <p>This overload always records the value in its base unit. Use the double overload with a unit
   * string to record values with alternative units.
   *
   * @param <U> The unit type.
   * @param key The field name.
   * @param value The field value.
   */
  public <U extends Unit> void putMeasure(String key, Measure<U> value) {
    if (value == null) return;
    put(key, new LogValue(value.baseUnitMagnitude(), null, value.baseUnit().name()));
  }

  /**
   * Writes a new Measure array value to the table. Skipped if the key already exists as a different
   * type.
   *
   * <p>This overload always records the value in its base unit.
   *
   * @param <U> The unit type.
   * @param key The field name.
   * @param value The field value.
   */
  public <U extends Unit> void putMeasures(String key, Measure<U>[] value) {
    if (value == null || Arrays.asList(value).contains(null)) return;
    double[] magnitudes = new double[value.length];
    for (int i = 0; i < value.length; i++) {
      magnitudes[i] = value[i].baseUnitMagnitude();
    }
    String unitName = value.length > 0 ? value[0].baseUnit().name() : null;
    put(key, magnitudes, unitName);
  }

  /**
   * Writes a new LoggableInput subtable to the table.
   *
   * @param <T> The input type.
   * @param key The field name.
   * @param value The field value.
   */
  public <T extends LoggableInputs> void put(String key, T value) {
    if (value == null) return;
    if (this.depth > 100) {
      DriverStationErrors.reportWarning(
          "[AdvantageKit] Detected recursive table structure when logging value to field \""
              + prefix
              + key
              + "\". using LoggableInputs. Consider revising the table structure or refactoring to avoid recursion.",
          false);
      return;
    }
    value.toLog(getSubtable(key));
  }

  private void addStructSchema(Struct<?> struct, Set<String> seen) {
    String typeString = struct.getTypeString();
    if (registeredStructSchemas.contains(typeString)) {
      return;
    }
    String key = "/.schema/" + typeString;
    if (data.containsKey(key)) {
      registeredStructSchemas.add(typeString);
      return;
    }
    if (!seen.add(typeString)) {
      throw new UnsupportedOperationException(typeString + ": circular reference with " + seen);
    }
    try {
      data.put(key, new LogValue(struct.getSchema().getBytes("UTF-8"), "structschema"));
    } catch (UnsupportedEncodingException e) {
      e.printStackTrace();
    }
    for (Struct<?> inner : struct.getNested()) {
      addStructSchema(inner, seen);
    }
    seen.remove(typeString);
    registeredStructSchemas.add(typeString);
  }

  private void addStructSchema(Struct<?> struct) {
    if (!registeredStructSchemas.contains(struct.getTypeString())) {
      addStructSchema(struct, new HashSet<>());
    }
  }

  private void addProtoSchema(Protobuf<?, ?> proto) {
    String typeString = proto.getTypeString();
    if (registeredProtoSchemas.contains(typeString)) {
      return;
    }
    proto.forEachDescriptor(
        name -> data.containsKey("/.schema/" + name),
        (name, schema) ->
            data.put("/.schema/" + name, new LogValue(schema, "proto:FileDescriptorProto")));
    registeredProtoSchemas.add(typeString);
  }

  private String getStructArrayTypeString(Struct<?> struct) {
    String typeString = struct.getTypeString();
    String arrayTypeString = structArrayTypeStrings.get(typeString);
    if (arrayTypeString == null) {
      arrayTypeString = typeString + "[]";
      structArrayTypeStrings.put(typeString, arrayTypeString);
    }
    return arrayTypeString;
  }

  /**
   * Writes a new struct value to the table. Skipped if the key already exists as a different type.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <T> void put(String key, Struct<T> struct, T value) {
    if (value == null) return;
    addStructSchema(struct);
    if (!structBuffers.containsKey(struct.getTypeString())) {
      structBuffers.put(struct.getTypeString(), StructBuffer.create(struct));
    }
    StructBuffer<T> buffer = (StructBuffer<T>) structBuffers.get(struct.getTypeString());
    ByteBuffer bb = buffer.write(value);
    byte[] array = new byte[bb.position()];
    bb.position(0);
    bb.get(array);
    put(key, new LogValue(array, struct.getTypeString()));
  }

  /**
   * Writes a new struct array value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <T> void put(String key, Struct<T> struct, T... value) {
    if (value == null || Arrays.asList(value).contains(null)) return;
    addStructSchema(struct);
    if (!structBuffers.containsKey(struct.getTypeString())) {
      structBuffers.put(struct.getTypeString(), StructBuffer.create(struct));
    }
    StructBuffer<T> buffer = (StructBuffer<T>) structBuffers.get(struct.getTypeString());
    ByteBuffer bb = buffer.writeArray(value);
    byte[] array = new byte[bb.position()];
    bb.position(0);
    bb.get(array);
    put(key, new LogValue(array, getStructArrayTypeString(struct)));
  }

  /**
   * Writes a new 2D struct array value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param value The field value.
   */
  public <T> void put(String key, Struct<T> struct, T[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), struct, value[i]);
    }
  }

  /**
   * Writes a new protobuf value to the table. Skipped if the key already exists as a different
   * type.
   *
   * @param <T> The value type.
   * @param <MessageType> The protobuf message type.
   * @param key The field name.
   * @param proto The protobuf serialization object.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <T, MessageType extends ProtoMessage<?>> void put(
      String key, Protobuf<T, MessageType> proto, T value) {
    if (value == null) return;
    addProtoSchema(proto);
    if (!protoBuffers.containsKey(proto.getTypeString())) {
      protoBuffers.put(proto.getTypeString(), ProtobufBuffer.create(proto));
    }
    ProtobufBuffer<T, MessageType> buffer =
        (ProtobufBuffer<T, MessageType>) protoBuffers.get(proto.getTypeString());
    ByteBuffer bb;
    try {
      bb = buffer.write(value);
      byte[] array = new byte[bb.position()];
      bb.position(0);
      bb.get(array);
      put(key, new LogValue(array, proto.getTypeString()));
    } catch (IOException e) {
      e.printStackTrace();
    }
  }

  private Struct<?> findStructType(Class<?> classObj) {
    if (!structTypeCache.containsKey(classObj.getName())) {
      structTypeCache.put(classObj.getName(), null);
      Field field = null;
      try {
        field = classObj.getDeclaredField("struct");
      } catch (NoSuchFieldException | SecurityException e) {
      }
      if (field != null) {
        try {
          structTypeCache.put(classObj.getName(), (Struct<?>) field.get(null));
        } catch (IllegalArgumentException | IllegalAccessException e) {
        }
      }
    }
    return structTypeCache.get(classObj.getName());
  }

  private Protobuf<?, ?> findProtoType(Class<?> classObj) {
    if (!protoTypeCache.containsKey(classObj.getName())) {
      protoTypeCache.put(classObj.getName(), null);
      Field field = null;
      try {
        field = classObj.getDeclaredField("proto");
      } catch (NoSuchFieldException | SecurityException e) {
      }
      if (field != null) {
        try {
          protoTypeCache.put(classObj.getName(), (Protobuf<?, ?>) field.get(null));
        } catch (IllegalArgumentException | IllegalAccessException e) {
        }
      }
    }
    return protoTypeCache.get(classObj.getName());
  }

  /**
   * Writes a new auto serialized value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends WPISerializable> void put(String key, T value) {
    if (value == null) return;
    // If struct is supported, write as struct
    Struct<T> struct = (Struct<T>) findStructType(value.getClass());
    if (struct != null) {
      put(key, struct, value);
    } else {
      // If protobuf is supported, write as proto
      Protobuf<T, ?> proto = (Protobuf<T, ?>) findProtoType(value.getClass());
      if (proto != null) {
        put(key, proto, value);
      } else {
        DriverStationErrors.reportError(
            "[AdvantageKit] Auto serialization is not supported for type "
                + value.getClass().getSimpleName(),
            false);
      }
    }
  }

  /**
   * Writes a new auto serialized array value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends StructSerializable> void put(String key, T... value) {
    if (value == null) return;
    // If struct is supported, write as struct
    Struct<T> struct = (Struct<T>) findStructType(value.getClass().getComponentType());
    if (struct != null) {
      put(key, struct, value);
    } else {
      DriverStationErrors.reportError(
          "[AdvantageKit] Auto serialization is not supported for array type "
              + value.getClass().getComponentType().getSimpleName(),
          false);
    }
  }

  /**
   * Writes a new auto serialized 2D array value to the table. Skipped if the key already exists as
   * a different type.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param value The field value.
   */
  public <T extends StructSerializable> void put(String key, T[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  private Struct<?> findRecordStructType(Class<?> classObj) {
    if (!structTypeCache.containsKey(classObj.getName())) {
      structTypeCache.put(classObj.getName(), new RecordStruct(classObj));
    }
    return structTypeCache.get(classObj.getName());
  }

  /**
   * Writes a new auto serialized record value to the table. Skipped if the key already exists as a
   * different type.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> void put(String key, R value) {
    if (value instanceof Measure<?> measure) {
      putMeasure(key, (Measure<Unit>) measure);
      return;
    }
    if (value == null) return;
    Struct<R> struct = (Struct<R>) findRecordStructType(value.getClass());
    if (struct != null) {
      put(key, struct, value);
    }
  }

  /**
   * Writes a new auto serialized record array value to the table. Skipped if the key already exists
   * as a different type.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param value The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> void put(String key, R... value) {
    if (value instanceof Measure<?>[] measures) {
      putMeasures(key, (Measure<Unit>[]) measures);
      return;
    }
    if (value == null) return;
    // If struct is supported, write as struct
    Struct<R> struct = (Struct<R>) findRecordStructType(value.getClass().getComponentType());
    if (struct != null) {
      put(key, struct, value);
    }
  }

  /**
   * Writes a new auto serialized 2D record array value to the table. Skipped if the key already
   * exists as a different type.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param value The field value.
   */
  public <R extends Record> void put(String key, R[][] value) {
    if (value == null) return;
    put(key + "/length", value.length);
    for (int i = 0; i < value.length; i++) {
      put(key + "/" + Integer.toString(i), value[i]);
    }
  }

  /**
   * Reads a generic value from the table.
   *
   * @param key The field name.
   * @return The field value.
   */
  public LogValue get(String key) {
    return data.get(prefix + key);
  }

  /**
   * Reads a Raw value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public byte[] get(String key, byte[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getRaw(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D Raw value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public byte[][] get(String key, byte[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      byte[][] value = new byte[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new byte[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a Boolean value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public boolean get(String key, boolean defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getBoolean(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a BooleanArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public boolean[] get(String key, boolean[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getBooleanArray(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D BooleanArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public boolean[][] get(String key, boolean[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      boolean[][] value = new boolean[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new boolean[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads an Integer value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public int get(String key, int defaultValue) {
    if (data.containsKey(prefix + key)) {
      return (int) get(key).getInteger(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads an IntegerArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public int[] get(String key, int[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      long[] valueLong = get(key).getIntegerArray(null);
      if (valueLong == null) {
        return defaultValue;
      }
      int[] valueInt = new int[valueLong.length];
      for (int i = 0; i < valueLong.length; i++) {
        valueInt[i] = (int) valueLong[i];
      }
      return valueInt;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D IntegerArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public int[][] get(String key, int[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      int[][] value = new int[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new int[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads an Integer value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public long get(String key, long defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getInteger(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads an IntegerArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public long[] get(String key, long[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getIntegerArray(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D IntegerArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public long[][] get(String key, long[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      long[][] value = new long[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new long[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a Float value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public float get(String key, float defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getFloat(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a FloatArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public float[] get(String key, float[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getFloatArray(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D FloatArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public float[][] get(String key, float[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      float[][] value = new float[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new float[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a Double value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public double get(String key, double defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getDouble(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a DoubleArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public double[] get(String key, double[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getDoubleArray(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D DoubleArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public double[][] get(String key, double[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      double[][] value = new double[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new double[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a String value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public String get(String key, String defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getString(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a StringArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public String[] get(String key, String[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      return get(key).getStringArray(defaultValue);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D StringArray value from the table.
   *
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public String[][] get(String key, String[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      String[][] value = new String[get(key + "/length", 0)][];
      for (int i = 0; i < value.length; i++) {
        value[i] = get(key + "/" + Integer.toString(i), new String[0]);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  private void reportNullDefaultError(String key, String typeDescription) {
    DriverStationErrors.reportError(
        "[AdvantageKit] Cannot read "
            + typeDescription
            + " value for key \""
            + prefix
            + key
            + "\" with null default value. Initialize the field with a default value.",
        false);
  }

  /**
   * Reads an enum value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public <E extends Enum<E>> E get(String key, E defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "enum");
      }
      return null;
    }
    return get(key, defaultValue.getDeclaringClass(), defaultValue);
  }

  /**
   * Reads an enum value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param enumClass The enum class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public <E extends Enum<E>> E get(String key, Class<E> enumClass, E defaultValue) {
    if (data.containsKey(prefix + key)) {
      String name = get(key).getString(defaultValue != null ? defaultValue.name() : null);
      if (name == null) {
        return defaultValue;
      }
      return Enum.valueOf(enumClass, name);
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads an enum array value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <E extends Enum<E>> E[] get(String key, E[] defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "enum array");
      }
      return null;
    }
    return get(key, (Class<E>) defaultValue.getClass().getComponentType(), defaultValue);
  }

  /**
   * Reads an enum array value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param enumClass The enum class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <E extends Enum<E>> E[] get(String key, Class<E> enumClass, E[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      String[] names = get(key).getStringArray(null);
      if (names == null) return defaultValue;
      E[] values = (E[]) Array.newInstance(enumClass, names.length);
      for (int i = 0; i < names.length; i++) {
        values[i] = Enum.valueOf(enumClass, names[i]);
      }
      return values;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D enum array value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <E extends Enum<E>> E[][] get(String key, E[][] defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key + "/length")) {
        reportNullDefaultError(key, "2D enum array");
      }
      return null;
    }
    return get(
        key,
        (Class<E>) defaultValue.getClass().getComponentType().getComponentType(),
        defaultValue);
  }

  /**
   * Reads a 2D enum array value from the table.
   *
   * @param <E> The enum type.
   * @param key The field name.
   * @param enumClass The enum class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <E extends Enum<E>> E[][] get(String key, Class<E> enumClass, E[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      int length = get(key + "/length", 0);
      E[][] value = (E[][]) Array.newInstance(enumClass.arrayType(), length);
      for (int i = 0; i < length; i++) {
        E[] defaultItemValue = (E[]) Array.newInstance(enumClass, 0);
        value[i] = get(key + "/" + Integer.toString(i), enumClass, defaultItemValue);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a Measure value from the table.
   *
   * @param <M> The measure type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <M extends Measure<?>> M getMeasure(String key, M defaultValue) {
    if (data.containsKey(prefix + key)) {
      if (defaultValue == null) {
        reportNullDefaultError(key, "Measure");
        return null;
      }
      double value = get(key).getDouble(defaultValue.baseUnitMagnitude());
      return (M) defaultValue.unit().ofBaseUnits(value);
    } else {
      return defaultValue;
    }
  }

  /**
   * Looks through the WPILib unit API for a unit of the specified name.
   *
   * @param name The name of the unit returned from .unit().name().
   * @return The unit.
   */
  private static Optional<Unit> findUnitByName(String name) {
    if (name == null) return null;

    return unitsByName.computeIfAbsent(
        name,
        n -> {
          for (Field unitField : Units.class.getFields()) {
            if (Unit.class.isAssignableFrom(unitField.getType())) {
              try {
                Unit fieldUnit = ((Unit) unitField.get(null)).getBaseUnit();
                if (fieldUnit.name().equals(n)) {
                  return Optional.of(fieldUnit);
                }
              } catch (IllegalAccessException e) {
                e.printStackTrace();
              }
            }
          }

          return Optional.empty();
        });
  }

  /**
   * Reads a Measure array value from the table.
   *
   * @param <M> The measure type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <M extends Measure<?>> M[] getMeasures(String key, M[] defaultValue) {
    if (data.containsKey(prefix + key)) {
      LogValue logValue = get(key);
      double[] magnitudes = logValue.getDoubleArray();

      M[] values =
          (M[]) Array.newInstance(defaultValue.getClass().componentType(), magnitudes.length);
      if (magnitudes.length == 0) return values;

      String unitName = logValue.unitStr;
      Optional<Unit> unit = findUnitByName(unitName);

      if (unit.isEmpty()) return defaultValue;

      for (int i = 0; i < magnitudes.length; i++) {
        values[i] = (M) unit.orElseThrow().ofBaseUnits(magnitudes[i]);
      }

      return values;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a LoggableInput subtable from the table.
   *
   * @param <T> The input type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  public <T extends LoggableInputs> T get(String key, T defaultValue) {
    if (defaultValue == null) return null;
    defaultValue.fromLog(getSubtable(key));
    return defaultValue;
  }

  /**
   * Reads a struct value from the table.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T> T get(String key, Struct<T> struct, T defaultValue) {
    if (data.containsKey(prefix + key)) {
      if (!structBuffers.containsKey(struct.getTypeString())) {
        structBuffers.put(struct.getTypeString(), StructBuffer.create(struct));
      }
      StructBuffer<T> buffer = (StructBuffer<T>) structBuffers.get(struct.getTypeString());
      return buffer.read(get(key).getRaw());
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a struct array value from the table.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T> T[] get(String key, Struct<T> struct, T... defaultValue) {
    if (data.containsKey(prefix + key)) {
      if (!structBuffers.containsKey(struct.getTypeString())) {
        structBuffers.put(struct.getTypeString(), StructBuffer.create(struct));
      }
      StructBuffer<T> buffer = (StructBuffer<T>) structBuffers.get(struct.getTypeString());
      return buffer.readArray(get(key).getRaw());
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a 2D struct array value from the table.
   *
   * @param <T> The struct type.
   * @param key The field name.
   * @param struct The struct serialization object.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T> T[][] get(String key, Struct<T> struct, T[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      int length = get(key + "/length", 0);
      T[][] value = (T[][]) Array.newInstance(struct.getTypeClass().arrayType(), length);
      for (int i = 0; i < length; i++) {
        T[] defaultItemValue = (T[]) Array.newInstance(struct.getTypeClass(), 0);
        value[i] = get(key + "/" + Integer.toString(i), struct, defaultItemValue);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a protobuf value from the table.
   *
   * @param <T> The value type.
   * @param <MessageType> The protobuf message type.
   * @param key The field name.
   * @param proto The protobuf serialization object.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T, MessageType extends ProtoMessage<?>> T get(
      String key, Protobuf<T, MessageType> proto, T defaultValue) {
    if (data.containsKey(prefix + key)) {
      if (!protoBuffers.containsKey(proto.getTypeString())) {
        protoBuffers.put(proto.getTypeString(), ProtobufBuffer.create(proto));
      }
      ProtobufBuffer<T, MessageType> buffer =
          (ProtobufBuffer<T, MessageType>) protoBuffers.get(proto.getTypeString());
      try {
        return buffer.read(get(key).getRaw());
      } catch (IOException e) {
        e.printStackTrace();
        return defaultValue;
      }
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a serialized (struct/protobuf) value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends WPISerializable> T get(String key, T defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "struct/protobuf");
      }
      return null;
    }
    return get(key, (Class<T>) defaultValue.getClass(), defaultValue);
  }

  /**
   * Reads a serialized (struct/protobuf) value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param type The object class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends WPISerializable> T get(String key, Class<T> type, T defaultValue) {
    if (data.containsKey(prefix + key)) {
      String typeString = data.get(prefix + key).customTypeStr;
      Class<?> resolvedType = defaultValue != null ? defaultValue.getClass() : type;
      if (typeString != null && typeString.startsWith("struct:")) {
        Struct<T> struct = (Struct<T>) findStructType(resolvedType);
        if (struct != null) {
          return get(key, struct, defaultValue);
        }
      }
      if (typeString != null && typeString.startsWith("proto:")) {
        Protobuf<T, ?> proto = (Protobuf<T, ?>) findProtoType(resolvedType);
        if (proto != null) {
          return get(key, proto, defaultValue);
        }
      }
    }
    return defaultValue;
  }

  /**
   * Reads a serialized (struct) array value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends StructSerializable> T[] get(String key, T... defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "struct array");
      }
      return null;
    }
    return get(key, (Class<T>) defaultValue.getClass().getComponentType(), defaultValue);
  }

  /**
   * Reads a serialized (struct) array value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param type The object class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends StructSerializable> T[] get(String key, Class<T> type, T... defaultValue) {
    if (data.containsKey(prefix + key)) {
      String typeString = data.get(prefix + key).customTypeStr;
      Class<?> resolvedType =
          defaultValue != null ? defaultValue.getClass().getComponentType() : type;
      if (typeString != null && typeString.startsWith("struct:")) {
        Struct<T> struct = (Struct<T>) findStructType(resolvedType);
        if (struct != null) {
          return get(key, struct, defaultValue);
        }
      }
    }
    return defaultValue;
  }

  /**
   * Reads a serialized 2D (struct) array value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends StructSerializable> T[][] get(String key, T[][] defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key + "/length")) {
        reportNullDefaultError(key, "2D struct array");
      }
      return null;
    }
    return get(
        key,
        (Class<T>) defaultValue.getClass().getComponentType().getComponentType(),
        defaultValue);
  }

  /**
   * Reads a serialized 2D (struct) array value from the table.
   *
   * @param <T> The object type.
   * @param key The field name.
   * @param type The object class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <T extends StructSerializable> T[][] get(String key, Class<T> type, T[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      int length = get(key + "/length", 0);
      Class<T> resolvedType =
          defaultValue != null
              ? (Class<T>) defaultValue.getClass().getComponentType().getComponentType()
              : type;
      T[][] value = (T[][]) Array.newInstance(resolvedType.arrayType(), length);
      for (int i = 0; i < length; i++) {
        T[] defaultItemValue = (T[]) Array.newInstance(resolvedType, 0);
        value[i] = get(key + "/" + Integer.toString(i), resolvedType, defaultItemValue);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /**
   * Reads a serialized record value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R get(String key, R defaultValue) {
    if (defaultValue instanceof Measure<?> measure) {
      return (R) getMeasure(key, (Measure<?>) measure);
    }
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "record");
      }
      return null;
    }
    return get(key, (Class<R>) defaultValue.getClass(), defaultValue);
  }

  /**
   * Reads a serialized record value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param type The record class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R get(String key, Class<R> type, R defaultValue) {
    if (defaultValue instanceof Measure<?> measure) {
      return (R) getMeasure(key, (Measure<?>) measure);
    }
    if (defaultValue == null && Measure.class.isAssignableFrom(type)) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "Measure");
      }
      return null;
    }
    if (data.containsKey(prefix + key)) {
      String typeString = data.get(prefix + key).customTypeStr;
      Class<?> resolvedType = defaultValue != null ? defaultValue.getClass() : type;
      if (typeString != null && typeString.startsWith("struct:")) {
        Struct<R> struct = (Struct<R>) findRecordStructType(resolvedType);
        if (struct != null) {
          return get(key, struct, defaultValue);
        }
      }
    }
    return defaultValue;
  }

  /**
   * Reads a serialized record array value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R[] get(String key, R... defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key)) {
        reportNullDefaultError(key, "record array");
      }
      return null;
    }
    return get(key, (Class<R>) defaultValue.getClass().getComponentType(), defaultValue);
  }

  /**
   * Reads a serialized record array value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param type The record class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R[] get(String key, Class<R> type, R... defaultValue) {
    if (defaultValue instanceof Measure<?>[] measures) {
      return (R[]) getMeasures(key, (Measure<?>[]) measures);
    }
    if (data.containsKey(prefix + key)) {
      String typeString = data.get(prefix + key).customTypeStr;
      Class<?> resolvedType =
          defaultValue != null ? defaultValue.getClass().getComponentType() : type;
      if (typeString != null && typeString.startsWith("struct:")) {
        Struct<R> struct = (Struct<R>) findRecordStructType(resolvedType);
        if (struct != null) {
          return get(key, struct, defaultValue);
        }
      }
    }
    return defaultValue;
  }

  /**
   * Reads a serialized 2D record array value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R[][] get(String key, R[][] defaultValue) {
    if (defaultValue == null) {
      if (data.containsKey(prefix + key + "/length")) {
        reportNullDefaultError(key, "2D record array");
      }
      return null;
    }
    return get(
        key,
        (Class<R>) defaultValue.getClass().getComponentType().getComponentType(),
        defaultValue);
  }

  /**
   * Reads a serialized 2D record array value from the table.
   *
   * @param <R> The record type.
   * @param key The field name.
   * @param type The record class.
   * @param defaultValue The default field value.
   * @return The field value.
   */
  @SuppressWarnings("unchecked")
  public <R extends Record> R[][] get(String key, Class<R> type, R[][] defaultValue) {
    if (data.containsKey(prefix + key + "/length")) {
      int length = get(key + "/length", 0);
      Class<R> resolvedType =
          defaultValue != null
              ? (Class<R>) defaultValue.getClass().getComponentType().getComponentType()
              : type;
      R[][] value = (R[][]) Array.newInstance(resolvedType.arrayType(), length);
      for (int i = 0; i < length; i++) {
        R[] defaultItemValue = (R[]) Array.newInstance(resolvedType, 0);
        value[i] = get(key + "/" + Integer.toString(i), resolvedType, defaultItemValue);
      }
      return value;
    } else {
      return defaultValue;
    }
  }

  /** Returns a string representation of the table. */
  public String toString() {
    String output = "Timestamp=" + Long.toString(timestamp.value) + "\n";
    output += "Prefix=\"" + prefix + "\"\n";
    output += "{\n";
    for (Map.Entry<String, LogValue> field : getAll(true).entrySet()) {
      output += "\t" + field.getKey() + "[" + field.getValue().type.toString();
      if (field.getValue().customTypeStr != null) {
        output += "," + field.getValue().customTypeStr.toString();
      }
      if (field.getValue().unitStr != null) {
        output += "," + field.getValue().unitStr.toString();
      }
      output += "]=";
      LogValue value = field.getValue();
      switch (value.type) {
        case Raw:
          output += Arrays.toString(value.getRaw());
          break;
        case Boolean:
          output += value.getBoolean() ? "true" : "false";
          break;
        case Integer:
          output += Long.toString(value.getInteger());
          break;
        case Float:
          output += Float.toString(value.getFloat());
          break;
        case Double:
          output += Double.toString(value.getDouble());
          break;
        case String:
          output += "\"" + value.getString() + "\"";
          break;
        case BooleanArray:
          output += Arrays.toString(value.getBooleanArray());
          break;
        case IntegerArray:
          output += Arrays.toString(value.getIntegerArray());
          break;
        case FloatArray:
          output += Arrays.toString(value.getFloatArray());
          break;
        case DoubleArray:
          output += Arrays.toString(value.getDoubleArray());
          break;
        case StringArray:
          output += "[";
          String[] stringArray = value.getStringArray();
          for (int i = 0; i < stringArray.length; i++) {
            output += "\"" + stringArray[i] + "\"";
            output += i < stringArray.length - 1 ? "," : "";
          }
          output += "]";
          break;
      }
      output += "\n";
    }
    output += "}";
    return output;
  }

  /** Represents a value stored in a LogTable, including type and value. */
  public static class LogValue {
    private final Object value;

    /** The log value type. */
    public final LoggableType type;

    /** The custom type string. */
    public final String customTypeStr;

    /** The name of the unit. */
    public final String unitStr;

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(byte[] value, String typeStr) {
      type = LoggableType.Raw;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(boolean value, String typeStr) {
      type = LoggableType.Boolean;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(long value, String typeStr) {
      type = LoggableType.Integer;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(float value, String typeStr) {
      type = LoggableType.Float;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     * @param unitStr The unit name, or null if unitless.
     */
    public LogValue(float value, String typeStr, String unitStr) {
      type = LoggableType.Float;
      customTypeStr = typeStr;
      this.unitStr = unitStr;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(double value, String typeStr) {
      type = LoggableType.Double;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     * @param unitStr The unit name, or null if unitless.
     */
    public LogValue(double value, String typeStr, String unitStr) {
      type = LoggableType.Double;
      customTypeStr = typeStr;
      this.unitStr = unitStr;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(String value, String typeStr) {
      type = LoggableType.String;
      customTypeStr = typeStr;
      unitStr = null;
      if (value != null) {
        this.value = value;
      } else {
        this.value = "";
      }
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(boolean[] value, String typeStr) {
      type = LoggableType.BooleanArray;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(long[] value, String typeStr) {
      type = LoggableType.IntegerArray;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(float[] value, String typeStr) {
      type = LoggableType.FloatArray;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     * @param unitStr The unit name, or null if unitless.
     */
    public LogValue(float[] value, String typeStr, String unitStr) {
      type = LoggableType.FloatArray;
      customTypeStr = typeStr;
      this.unitStr = unitStr;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(double[] value, String typeStr) {
      type = LoggableType.DoubleArray;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     * @param unitStr The unit name, or null if unitless.
     */
    public LogValue(double[] value, String typeStr, String unitStr) {
      type = LoggableType.DoubleArray;
      customTypeStr = typeStr;
      this.unitStr = unitStr;
      this.value = value;
    }

    /**
     * Creates a new LogValue.
     *
     * @param value The value.
     * @param typeStr The custom type string, or null for default.
     */
    public LogValue(String[] value, String typeStr) {
      type = LoggableType.StringArray;
      customTypeStr = typeStr;
      unitStr = null;
      this.value = value;
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public byte[] getRaw() {
      return getRaw(new byte[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public boolean getBoolean() {
      return getBoolean(false);
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public long getInteger() {
      return getInteger(0);
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public float getFloat() {
      return getFloat(0.0f);
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public double getDouble() {
      return getDouble(0.0);
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public String getString() {
      return getString("");
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public boolean[] getBooleanArray() {
      return getBooleanArray(new boolean[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public long[] getIntegerArray() {
      return getIntegerArray(new long[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public float[] getFloatArray() {
      return getFloatArray(new float[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public double[] getDoubleArray() {
      return getDoubleArray(new double[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @return The value.
     */
    public String[] getStringArray() {
      return getStringArray(new String[] {});
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public byte[] getRaw(byte[] defaultValue) {
      return type == LoggableType.Raw ? (byte[]) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public boolean getBoolean(boolean defaultValue) {
      return type == LoggableType.Boolean ? (boolean) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public long getInteger(long defaultValue) {
      return type == LoggableType.Integer ? (long) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public float getFloat(float defaultValue) {
      return type == LoggableType.Float ? (float) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public double getDouble(double defaultValue) {
      return type == LoggableType.Double ? (double) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public String getString(String defaultValue) {
      return type == LoggableType.String ? (String) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public boolean[] getBooleanArray(boolean[] defaultValue) {
      return type == LoggableType.BooleanArray ? (boolean[]) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public long[] getIntegerArray(long[] defaultValue) {
      return type == LoggableType.IntegerArray ? (long[]) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public float[] getFloatArray(float[] defaultValue) {
      return type == LoggableType.FloatArray ? (float[]) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public double[] getDoubleArray(double[] defaultValue) {
      return type == LoggableType.DoubleArray ? (double[]) value : defaultValue;
    }

    /**
     * Returns the value from the object.
     *
     * @param defaultValue The default value if the type doesn't match.
     * @return The value.
     */
    public String[] getStringArray(String[] defaultValue) {
      return type == LoggableType.StringArray ? (String[]) value : defaultValue;
    }

    /**
     * Returns the standard string type for WPILOGs. Returns the custom type string if not null.
     *
     * @return The type string.
     */
    public String getWPILOGType() {
      if (customTypeStr == null) {
        return type.getWPILOGType();
      } else {
        return customTypeStr;
      }
    }

    /**
     * Returns the standard string type for NT4. Returns the custom type string if not null.
     *
     * @return The type string.
     */
    public String getNT4Type() {
      if (customTypeStr == null) {
        return type.getNT4Type();
      } else {
        return customTypeStr;
      }
    }

    @Override
    public boolean equals(Object other) {
      if (other instanceof LogValue) {
        LogValue otherValue = (LogValue) other;
        if (otherValue.type.equals(type)
            && Objects.equals(customTypeStr, otherValue.customTypeStr)
            && Objects.equals(unitStr, otherValue.unitStr)) {
          switch (type) {
            case Raw:
              return Arrays.equals(getRaw(), otherValue.getRaw());
            case Boolean:
            case Integer:
            case Float:
            case Double:
            case String:
              return value.equals(otherValue.value);
            case BooleanArray:
              return Arrays.equals(getBooleanArray(), otherValue.getBooleanArray());
            case IntegerArray:
              return Arrays.equals(getIntegerArray(), otherValue.getIntegerArray());
            case FloatArray:
              return Arrays.equals(getFloatArray(), otherValue.getFloatArray());
            case DoubleArray:
              return Arrays.equals(getDoubleArray(), otherValue.getDoubleArray());
            case StringArray:
              return Arrays.equals(getStringArray(), otherValue.getStringArray());
          }
        }
      }
      return false;
    }

    @Override
    public int hashCode() {
      return Objects.hash(type, customTypeStr, value);
    }
  }

  /** Represents all possible data types that can be logged. */
  public enum LoggableType {
    /** Raw value. */
    Raw,
    /** Boolean value. */
    Boolean,
    /** Integer (int64) value. */
    Integer,
    /** Float value. */
    Float,
    /** Double value. */
    Double,
    /** String value. */
    String,
    /** Boolean array value. */
    BooleanArray,
    /** Integer (int64) array value. */
    IntegerArray,
    /** Float array value. */
    FloatArray,
    /** Double array value. */
    DoubleArray,
    /** String array value. */
    StringArray;

    // https://github.com/wpilibsuite/allwpilib/blob/main/wpiutil/doc/datalog.adoc#data-types
    private static final List<String> wpilogTypes =
        List.of(
            "raw",
            "boolean",
            "int64",
            "float",
            "double",
            "string",
            "boolean[]",
            "int64[]",
            "float[]",
            "double[]",
            "string[]");

    // https://github.com/wpilibsuite/allwpilib/blob/main/ntcore/doc/networktables4.adoc#supported-data-types
    private static final List<String> nt4Types =
        List.of(
            "raw",
            "boolean",
            "int",
            "float",
            "double",
            "string",
            "boolean[]",
            "int[]",
            "float[]",
            "double[]",
            "string[]");

    /**
     * Returns the standard string type for WPILOGs.
     *
     * @return The type string.
     */
    public String getWPILOGType() {
      return wpilogTypes.get(this.ordinal());
    }

    /**
     * Returns the standard string type for NT4.
     *
     * @return The type string.
     */
    public String getNT4Type() {
      return nt4Types.get(this.ordinal());
    }

    /**
     * Returns the type based on a standard string type for WPILOGs.
     *
     * @param type The type string;
     * @return The log type.
     */
    public static LoggableType fromWPILOGType(String type) {
      if (wpilogTypes.contains(type)) {
        return LoggableType.values()[wpilogTypes.indexOf(type)];
      } else if (type.equals("json")) {
        return LoggableType.String;
      } else {
        return LoggableType.Raw;
      }
    }

    /**
     * Returns the type based on a standard string type for NT4.
     *
     * @param type The type string;
     * @return The log type.
     */
    public static LoggableType fromNT4Type(String type) {
      if (nt4Types.contains(type)) {
        return LoggableType.values()[nt4Types.indexOf(type)];
      } else if (type.equals("json")) {
        return LoggableType.String;
      } else {
        return LoggableType.Raw;
      }
    }
  }
}
