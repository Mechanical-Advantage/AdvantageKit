// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import org.littletonrobotics.junction.LogTable.LogValue;
import org.wpilib.networktables.GenericPublisher;
import org.wpilib.networktables.GenericSubscriber;
import org.wpilib.networktables.NetworkTableEvent;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.networktables.NetworkTableListenerPoller;
import org.wpilib.networktables.NetworkTableValue;
import org.wpilib.networktables.PubSubOption;
import org.wpilib.networktables.StringPublisher;
import org.wpilib.tunable.ComplexTunable;
import org.wpilib.tunable.Tunable;
import org.wpilib.tunable.TunableBackend;
import org.wpilib.tunable.TunableBase;
import org.wpilib.tunable.TunableBoolean;
import org.wpilib.tunable.TunableConfig;
import org.wpilib.tunable.TunableDouble;
import org.wpilib.tunable.TunableFloat;
import org.wpilib.tunable.TunableInt;
import org.wpilib.tunable.TunableLong;
import org.wpilib.tunable.TunableRegistry;
import org.wpilib.tunable.util.PathUtil;
import org.wpilib.util.function.BooleanConsumer;
import org.wpilib.util.function.FloatConsumer;
import org.wpilib.util.function.FloatSupplier;
import org.wpilib.util.protobuf.Protobuf;
import org.wpilib.util.protobuf.ProtobufBuffer;
import org.wpilib.util.struct.Struct;
import org.wpilib.util.struct.StructBuffer;
import us.hebi.quickbuf.ProtoMessage;

/**
 * Deterministic {@link TunableBackend} integrated with AdvantageKit logging and replay.
 *
 * <p>In live mode (real or sim), tunables are published to NetworkTables under the configured
 * prefix (default {@code "/Tunables"}). Remote tune updates are coalesced to at most one value per
 * path per cycle, applied in canonical sorted path order during {@link #updateInputs(LogTable)},
 * and recorded to the {@code TunableInputs} log table.
 *
 * <p>In replay mode, NetworkTables is never read or written. Instead, {@link
 * #updateInputs(LogTable)} replays the recorded tune updates from {@code TunableInputs} in the same
 * canonical order, invoking setters, advancing tune revisions, and firing {@code onTune} callbacks.
 */
class LoggedTunableBackend implements TunableBackend {
  static final String LOG_TABLE_NAME = "TunableInputs";
  static final String TUNED_PATHS_KEY = ".tunedPaths";
  static final String TUNE_SEQ_KEY = ".tuneSeq";

  private static final String MUTABLE_PROPERTIES = "{\"mutable\":true}";
  private static final String[] EMPTY_STRING_ARRAY = new String[0];

  private final NetworkTableInstance inst;
  private String ntPrefix;

  // Canonical sorted map by normalized path for deterministic iteration order.
  private final TreeMap<String, StoredEntry> entries = new TreeMap<>();
  private final Map<TunableBase, List<StoredEntry>> entriesByTunable = new IdentityHashMap<>();
  private final List<StoredEntry> dirtyEntries = new ArrayList<>();
  private final List<StoredEntry> alwaysGetEntries = new ArrayList<>();
  private final List<StoredEntry> complexEntries = new ArrayList<>();
  private final List<StoredEntry> polledEntries = new ArrayList<>();
  private final Map<Integer, TunableValueEntry> subscriberMap = new HashMap<>();
  private final List<Runnable> pendingMutations = new ArrayList<>();
  private final Map<String, Boolean> pendingPathStates = new HashMap<>();
  private final IdentityHashMap<ComplexTunable, Boolean> updatedComplexEntries =
      new IdentityHashMap<>();

  private NetworkTableListenerPoller poller;
  private boolean started;
  private boolean replay;
  private boolean closed;
  private int updateDepth;
  private long tuneSeq;
  private long lastReplayedSeq;

  private static final class StoredEntry {
    StoredEntry(String path, TunableEntry entry, TunableBase tunable, ComplexTunable complex) {
      this.path = path;
      this.entry = entry;
      this.tunable = tunable;
      this.complex = complex;
    }

    private final String path;
    private final TunableEntry entry;
    private final TunableBase tunable;
    private final ComplexTunable complex;
    private boolean dirtyQueued;
    private boolean closed;
  }

  private static String getProperties(TunableConfig config) {
    String properties = config == null ? "{}" : config.getProperties();
    StringBuilder sb = new StringBuilder(properties.length() + 32);
    sb.append(properties, 0, properties.length() - 1);
    if (sb.length() > 1) {
      sb.append(',');
    }
    if (config != null && config.isRobust()) {
      sb.append("\"robust\":true,");
    }
    sb.append("\"mutable\":").append(config == null || config.isMutable()).append(',');
    sb.setCharAt(sb.length() - 1, '}');
    return sb.toString();
  }

  private static boolean isAlwaysGet(TunableBase tunable) {
    TunableConfig config = tunable.getConfig();
    return config != null && config.getPolling() == TunableConfig.Polling.ALWAYS_GET;
  }

  private static String toLogKey(String normalizedPath) {
    return normalizedPath.startsWith("/") ? normalizedPath.substring(1) : normalizedPath;
  }

  static String normalizeNtPrefix(String prefix) {
    if (prefix == null || prefix.isEmpty()) {
      return "";
    }
    String normalized = PathUtil.normalizeBackendPrefix(prefix);
    return normalized.equals("/") ? "" : normalized;
  }

  private interface TunableEntry extends AutoCloseable {
    void openNetwork();

    void updateNetwork();

    @Override
    void close();
  }

  private abstract class TunableValueEntry implements TunableEntry {
    TunableValueEntry(
        String normalizedPath, TunableBase tunable, TunableConfig config, String defaultType) {
      this.normalizedPath = normalizedPath;
      this.logKey = toLogKey(normalizedPath);
      this.tunable = tunable;
      this.config = config;
      this.typeString =
          (config != null && config.getTypeString() != null) ? config.getTypeString() : defaultType;
      this.onChange = config == null ? null : config.getOnTune();
    }

    protected String getNtPath() {
      return ntPrefix + normalizedPath;
    }

    @Override
    public void openNetwork() {
      if (publisher != null) {
        return;
      }
      String ntPath = getNtPath();
      if (config != null && config.isRobust()) {
        publisher =
            inst.getTopic(ntPath + "/value").genericPublishEx(typeString, getProperties(config));
        subscriber =
            inst.getTopic(ntPath + "/tune")
                .genericSubscribe(typeString, PubSubOption.excludePublisher(publisher));
      } else {
        var topic = inst.getTopic(ntPath);
        publisher = topic.genericPublishEx(typeString, getProperties(config));
        subscriber = topic.genericSubscribe(typeString, PubSubOption.excludePublisher(publisher));
      }
      subscriberMap.put(subscriber.getHandle(), this);
      if (config == null || config.isMutable()) {
        var eventKinds = EnumSet.of(NetworkTableEvent.Kind.VALUE_ALL);
        if (config != null && config.isRobust()) {
          eventKinds.add(NetworkTableEvent.Kind.IMMEDIATE);
        }
        listener = poller.addListener(subscriber, eventKinds);
      } else {
        listener = 0;
      }
      updateNetwork();
    }

    @Override
    public void close() {
      if (listener != 0 && poller != null) {
        poller.removeListener(listener);
        listener = 0;
      }
      if (subscriber != null) {
        subscriberMap.remove(subscriber.getHandle());
        subscriber.close();
        subscriber = null;
      }
      if (publisher != null) {
        publisher.close();
        publisher = null;
      }
      pendingTuneValue = null;
    }

    boolean matchesTopicType() {
      return subscriber != null && typeString.equals(subscriber.getTopic().getTypeString());
    }

    void setPendingTuneValue(NetworkTableValue value) {
      this.pendingTuneValue = value;
    }

    NetworkTableValue consumePendingTuneValue() {
      NetworkTableValue value = pendingTuneValue;
      pendingTuneValue = null;
      return value;
    }

    boolean isMutable() {
      return config == null || config.isMutable();
    }

    protected abstract boolean applyAndLogLive(NetworkTableValue value, LogTable table);

    protected abstract boolean replayFromLog(LogTable table);

    boolean applyLiveTune(
        NetworkTableValue value, LogTable table, List<Runnable> onChangeCallbacks) {
      if (!applyAndLogLive(value, table)) {
        return false;
      }
      TunableRegistry.recordTuneApplied(tunable);
      forcePublish = true;
      if (onChange != null) {
        onChangeCallbacks.add(onChange);
      }
      return true;
    }

    boolean applyReplayTune(LogTable table, List<Runnable> onChangeCallbacks) {
      if (!isMutable()) {
        return false;
      }
      if (!replayFromLog(table)) {
        return false;
      }
      TunableRegistry.recordTuneApplied(tunable);
      if (onChange != null) {
        onChangeCallbacks.add(onChange);
      }
      return true;
    }

    protected boolean shouldPublishValue(boolean changed) {
      boolean shouldPublish = forcePublish || changed;
      forcePublish = false;
      return shouldPublish;
    }

    protected void reportWarning(String msg) {
      TunableRegistry.reportWarning("AdvantageKit tunable '" + getNtPath() + "': " + msg);
    }

    protected void reportWarning(String msg, Exception e) {
      reportWarning(msg + ": " + e);
    }

    protected void reportNullValueRetained(String valueDescription, boolean hasPublishedValue) {
      if (hasPublishedValue) {
        reportWarning(
            "null " + valueDescription + " value was not published; previous value retained");
      }
    }

    protected final String normalizedPath;
    protected final String logKey;
    protected final TunableBase tunable;
    protected final TunableConfig config;
    protected final String typeString;
    protected final Runnable onChange;
    protected GenericPublisher publisher;
    protected GenericSubscriber subscriber;
    private int listener;
    private NetworkTableValue pendingTuneValue;
    private boolean forcePublish;
  }

  private final class TunableBooleanEntry extends TunableValueEntry {
    TunableBooleanEntry(
        String path,
        TunableBase tunable,
        TunableConfig config,
        BooleanSupplier getter,
        BooleanConsumer setter) {
      super(path, tunable, config, "boolean");
      this.getter = getter;
      this.setter = setter;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      boolean value = getter.getAsBoolean();
      if (shouldPublishValue(!hasLastValue || value != lastValue)) {
        lastValue = value;
        hasLastValue = true;
        publisher.setBoolean(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      boolean tuned = value.getBoolean();
      setter.accept(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      setter.accept(table.get(logKey, false));
      return true;
    }

    private final BooleanSupplier getter;
    private final BooleanConsumer setter;
    private boolean lastValue;
    private boolean hasLastValue;
  }

  private final class TunableIntEntry extends TunableValueEntry {
    TunableIntEntry(
        String path,
        TunableBase tunable,
        TunableConfig config,
        IntSupplier getter,
        IntConsumer setter) {
      super(path, tunable, config, "int");
      this.getter = getter;
      this.setter = setter;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      int value = getter.getAsInt();
      if (shouldPublishValue(!hasLastValue || value != lastValue)) {
        lastValue = value;
        hasLastValue = true;
        publisher.setInteger(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      int tuned = (int) value.getInteger();
      setter.accept(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      setter.accept(table.get(logKey, 0));
      return true;
    }

    private final IntSupplier getter;
    private final IntConsumer setter;
    private int lastValue;
    private boolean hasLastValue;
  }

  private final class TunableLongEntry extends TunableValueEntry {
    TunableLongEntry(
        String path,
        TunableBase tunable,
        TunableConfig config,
        LongSupplier getter,
        LongConsumer setter) {
      super(path, tunable, config, "int");
      this.getter = getter;
      this.setter = setter;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      long value = getter.getAsLong();
      if (shouldPublishValue(!hasLastValue || value != lastValue)) {
        lastValue = value;
        hasLastValue = true;
        publisher.setInteger(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      long tuned = value.getInteger();
      setter.accept(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      setter.accept(table.get(logKey, 0L));
      return true;
    }

    private final LongSupplier getter;
    private final LongConsumer setter;
    private long lastValue;
    private boolean hasLastValue;
  }

  private final class TunableFloatEntry extends TunableValueEntry {
    TunableFloatEntry(
        String path,
        TunableBase tunable,
        TunableConfig config,
        FloatSupplier getter,
        FloatConsumer setter) {
      super(path, tunable, config, "float");
      this.getter = getter;
      this.setter = setter;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      float value = getter.getAsFloat();
      if (shouldPublishValue(!hasLastValue || Float.compare(value, lastValue) != 0)) {
        lastValue = value;
        hasLastValue = true;
        publisher.setFloat(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      float tuned = value.getFloat();
      setter.accept(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      setter.accept(table.get(logKey, 0.0f));
      return true;
    }

    private final FloatSupplier getter;
    private final FloatConsumer setter;
    private float lastValue;
    private boolean hasLastValue;
  }

  private final class TunableDoubleEntry extends TunableValueEntry {
    TunableDoubleEntry(
        String path,
        TunableBase tunable,
        TunableConfig config,
        DoubleSupplier getter,
        DoubleConsumer setter) {
      super(path, tunable, config, "double");
      this.getter = getter;
      this.setter = setter;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      double value = getter.getAsDouble();
      if (shouldPublishValue(!hasLastValue || Double.compare(value, lastValue) != 0)) {
        lastValue = value;
        hasLastValue = true;
        publisher.setDouble(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      double tuned = value.getDouble();
      setter.accept(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      setter.accept(table.get(logKey, 0.0));
      return true;
    }

    private final DoubleSupplier getter;
    private final DoubleConsumer setter;
    private double lastValue;
    private boolean hasLastValue;
  }

  @FunctionalInterface
  private interface ValuePublisher<T> {
    void publish(GenericPublisher publisher, T value);
  }

  @FunctionalInterface
  private interface ValueReader<T> {
    T read(NetworkTableValue value);
  }

  @FunctionalInterface
  private interface LogWriter<T> {
    void write(LogTable table, String key, T value);
  }

  @FunctionalInterface
  private interface LogReader<T> {
    T read(LogTable table, String key);
  }

  private final class NullableTunableValueEntry<T> extends TunableValueEntry {
    NullableTunableValueEntry(
        String path,
        Tunable<T> tunable,
        String typeString,
        ValuePublisher<T> valuePublisher,
        ValueReader<T> valueReader,
        LogWriter<T> logWriter,
        LogReader<T> logReader) {
      super(path, tunable, tunable.getConfig(), typeString);
      this.tunables = tunable;
      this.valueDescription = typeString;
      this.valuePublisher = valuePublisher;
      this.valueReader = valueReader;
      this.logWriter = logWriter;
      this.logReader = logReader;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      T value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained(valueDescription, hasLastValue);
      } else if (shouldPublishValue(!hasLastValue || !value.equals(lastValue))) {
        lastValue = value;
        hasLastValue = true;
        valuePublisher.publish(publisher, value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      T tuned = valueReader.read(value);
      tunables.set(tuned);
      logWriter.write(table, logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(logReader.read(table, logKey));
      return true;
    }

    private final Tunable<T> tunables;
    private final String valueDescription;
    private final ValuePublisher<T> valuePublisher;
    private final ValueReader<T> valueReader;
    private final LogWriter<T> logWriter;
    private final LogReader<T> logReader;
    private T lastValue;
    private boolean hasLastValue;
  }

  private final class TunableRawEntry extends TunableValueEntry {
    TunableRawEntry(String path, Tunable<byte[]> tunable) {
      super(path, tunable, tunable.getConfig(), "raw");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      byte[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("raw", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setRaw(value, 0, value.length);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      byte[] tuned = value.getRaw();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new byte[0]));
      return true;
    }

    private final Tunable<byte[]> tunables;
    private byte[] lastValue;
  }

  private final class TunableBooleanArrayEntry extends TunableValueEntry {
    TunableBooleanArrayEntry(String path, Tunable<boolean[]> tunable) {
      super(path, tunable, tunable.getConfig(), "boolean[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      boolean[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("boolean array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setBooleanArray(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      boolean[] tuned = value.getBooleanArray();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new boolean[0]));
      return true;
    }

    private final Tunable<boolean[]> tunables;
    private boolean[] lastValue;
  }

  private final class TunableIntArrayEntry extends TunableValueEntry {
    TunableIntArrayEntry(String path, Tunable<int[]> tunable) {
      super(path, tunable, tunable.getConfig(), "int[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      int[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("int array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setIntegerArray(toLongArray(value));
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      int[] tuned = fromLongArray(value.getIntegerArray());
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new int[0]));
      return true;
    }

    private static long[] toLongArray(int[] arr) {
      long[] result = new long[arr.length];
      for (int i = 0; i < arr.length; i++) {
        result[i] = arr[i];
      }
      return result;
    }

    private static int[] fromLongArray(long[] arr) {
      int[] result = new int[arr.length];
      for (int i = 0; i < arr.length; i++) {
        result[i] = (int) arr[i];
      }
      return result;
    }

    private final Tunable<int[]> tunables;
    private int[] lastValue;
  }

  private final class TunableLongArrayEntry extends TunableValueEntry {
    TunableLongArrayEntry(String path, Tunable<long[]> tunable) {
      super(path, tunable, tunable.getConfig(), "int[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      long[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("long array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setIntegerArray(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      long[] tuned = value.getIntegerArray();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new long[0]));
      return true;
    }

    private final Tunable<long[]> tunables;
    private long[] lastValue;
  }

  private final class TunableFloatArrayEntry extends TunableValueEntry {
    TunableFloatArrayEntry(String path, Tunable<float[]> tunable) {
      super(path, tunable, tunable.getConfig(), "float[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      float[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("float array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setFloatArray(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      float[] tuned = value.getFloatArray();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new float[0]));
      return true;
    }

    private final Tunable<float[]> tunables;
    private float[] lastValue;
  }

  private final class TunableDoubleArrayEntry extends TunableValueEntry {
    TunableDoubleArrayEntry(String path, Tunable<double[]> tunable) {
      super(path, tunable, tunable.getConfig(), "double[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      double[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("double array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setDoubleArray(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      double[] tuned = value.getDoubleArray();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, new double[0]));
      return true;
    }

    private final Tunable<double[]> tunables;
    private double[] lastValue;
  }

  private final class TunableStringArrayEntry extends TunableValueEntry {
    TunableStringArrayEntry(String path, Tunable<String[]> tunable) {
      super(path, tunable, tunable.getConfig(), "string[]");
      this.tunables = tunable;
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      String[] value = tunables.get();
      if (value == null) {
        shouldPublishValue(false);
        reportNullValueRetained("string array", lastValue != null);
        return;
      }
      if (shouldPublishValue(!Arrays.equals(value, lastValue))) {
        lastValue = Arrays.copyOf(value, value.length);
        publisher.setStringArray(value);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      String[] tuned = value.getStringArray();
      tunables.set(tuned);
      table.put(logKey, tuned);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      if (table.get(logKey) == null) {
        return false;
      }
      tunables.set(table.get(logKey, EMPTY_STRING_ARRAY));
      return true;
    }

    private final Tunable<String[]> tunables;
    private String[] lastValue;
  }

  private final class TunableStructEntry<T> extends TunableValueEntry {
    TunableStructEntry(String path, Tunable.TunableStruct<T> tunable) {
      super(path, tunable, tunable.getConfig(), tunable.getStruct().getTypeString());
      this.tunables = tunable;
      this.struct = tunable.getStruct();
      this.buf = StructBuffer.create(struct);
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      T value = tunables.get();
      try {
        synchronized (buf) {
          if (!schemaPublished) {
            publisher.getTopic().getInstance().addSchema(buf.getStruct());
            schemaPublished = true;
          }
          if (value == null) {
            publisher.setRaw(new byte[0], 0, 0);
          } else {
            ByteBuffer bb = buf.write(value);
            publisher.setRaw(bb, 0, bb.position());
          }
        }
      } catch (RuntimeException e) {
        reportWarning("failed to publish struct value", e);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      byte[] data = value.getRaw();
      if (data.length == 0) {
        tunables.set(null);
        table.put(logKey, new LogValue(new byte[0], struct.getTypeString()));
        return true;
      }
      if (data.length != buf.getStruct().getSize()) {
        reportWarning(
            "rejected struct tune payload with "
                + data.length
                + " bytes; expected "
                + buf.getStruct().getSize());
        return false;
      }
      T tunedValue;
      try {
        synchronized (buf) {
          tunedValue = buf.read(data);
        }
      } catch (RuntimeException e) {
        reportWarning("rejected struct tune payload", e);
        return false;
      }
      tunables.set(tunedValue);
      table.put(logKey, struct, tunedValue);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      LogValue rawValue = table.get(logKey);
      if (rawValue == null) {
        return false;
      }
      byte[] data = rawValue.getRaw();
      if (data.length == 0) {
        tunables.set(null);
        return true;
      }
      if (data.length != buf.getStruct().getSize()) {
        reportWarning(
            "rejected replayed struct tune payload with "
                + data.length
                + " bytes; expected "
                + buf.getStruct().getSize());
        return false;
      }
      try {
        T tunedValue;
        synchronized (buf) {
          tunedValue = buf.read(data);
        }
        tunables.set(tunedValue);
        return true;
      } catch (RuntimeException e) {
        reportWarning("rejected replayed struct tune payload", e);
        return false;
      }
    }

    private final Tunable.TunableStruct<T> tunables;
    private final Struct<T> struct;
    private final StructBuffer<T> buf;
    private boolean schemaPublished;
  }

  private final class TunableStructArrayEntry<T> extends TunableValueEntry {
    TunableStructArrayEntry(String path, Tunable.TunableStructArray<T> tunable) {
      super(path, tunable, tunable.getConfig(), tunable.getStruct().getTypeString() + "[]");
      this.tunables = tunable;
      this.struct = tunable.getStruct();
      this.buf = StructBuffer.create(struct);
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      T[] value = tunables.get();
      if (value == null) {
        if (hasPublishedValue) {
          reportWarning("null struct array value was not published; previous value retained");
        }
        return;
      }
      try {
        synchronized (buf) {
          if (!schemaPublished) {
            publisher.getTopic().getInstance().addSchema(buf.getStruct());
            schemaPublished = true;
          }
          ByteBuffer bb = buf.writeArray(value);
          publisher.setRaw(bb, 0, bb.position());
          hasPublishedValue = true;
        }
      } catch (RuntimeException e) {
        reportWarning("failed to publish struct array value", e);
      }
    }

    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      byte[] data = value.getRaw();
      int size = buf.getStruct().getSize();
      if (size == 0 || data.length % size != 0) {
        reportWarning(
            "rejected struct array tune payload with "
                + data.length
                + " bytes; expected a multiple of "
                + size);
        return false;
      }
      T[] tunedValue;
      try {
        synchronized (buf) {
          tunedValue = buf.readArray(data);
        }
      } catch (RuntimeException e) {
        reportWarning("rejected struct array tune payload", e);
        return false;
      }
      tunables.set(tunedValue);
      table.put(logKey, struct, tunedValue);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      LogValue rawValue = table.get(logKey);
      if (rawValue == null) {
        return false;
      }
      byte[] data = rawValue.getRaw();
      int size = buf.getStruct().getSize();
      if (size == 0 || data.length % size != 0) {
        reportWarning(
            "rejected replayed struct array tune payload with "
                + data.length
                + " bytes; expected a multiple of "
                + size);
        return false;
      }
      try {
        T[] tunedValue;
        synchronized (buf) {
          tunedValue = buf.readArray(data);
        }
        tunables.set(tunedValue);
        return true;
      } catch (RuntimeException e) {
        reportWarning("rejected replayed struct array tune payload", e);
        return false;
      }
    }

    private final Tunable.TunableStructArray<T> tunables;
    private final Struct<T> struct;
    private final StructBuffer<T> buf;
    private boolean schemaPublished;
    private boolean hasPublishedValue;
  }

  private final class TunableProtobufEntry<T> extends TunableValueEntry {
    TunableProtobufEntry(String path, Tunable.TunableProtobuf<T> tunable) {
      super(path, tunable, tunable.getConfig(), tunable.getProtobuf().getTypeString());
      this.tunables = tunable;
      this.proto = tunable.getProtobuf();
      this.buf = ProtobufBuffer.create(proto);
    }

    @Override
    public void updateNetwork() {
      if (publisher == null) {
        return;
      }
      T value = tunables.get();
      if (value == null) {
        if (hasPublishedValue) {
          reportWarning("null protobuf value was not published; previous value retained");
        }
        return;
      }
      try {
        synchronized (buf) {
          if (!schemaPublished) {
            publisher.getTopic().getInstance().addSchema(buf.getProto());
            schemaPublished = true;
          }
          ByteBuffer bb = buf.write(value);
          publisher.setRaw(bb, 0, bb.position());
          hasPublishedValue = true;
        }
      } catch (IOException | RuntimeException e) {
        reportWarning("failed to publish protobuf value", e);
      }
    }

    @SuppressWarnings("unchecked")
    @Override
    protected boolean applyAndLogLive(NetworkTableValue value, LogTable table) {
      byte[] data = value.getRaw();
      T tunedValue;
      try {
        synchronized (buf) {
          tunedValue = buf.read(data);
        }
      } catch (IOException | RuntimeException e) {
        reportWarning("rejected protobuf tune payload", e);
        return false;
      }
      tunables.set(tunedValue);
      table.put(logKey, (Protobuf<T, ProtoMessage<?>>) proto, tunedValue);
      return true;
    }

    @Override
    protected boolean replayFromLog(LogTable table) {
      LogValue rawValue = table.get(logKey);
      if (rawValue == null) {
        return false;
      }
      try {
        T tunedValue;
        synchronized (buf) {
          tunedValue = buf.read(rawValue.getRaw());
        }
        tunables.set(tunedValue);
        return true;
      } catch (IOException | RuntimeException e) {
        reportWarning("rejected replayed protobuf tune payload", e);
        return false;
      }
    }

    private final Tunable.TunableProtobuf<T> tunables;
    private final Protobuf<T, ?> proto;
    private final ProtobufBuffer<T, ?> buf;
    private boolean schemaPublished;
    private boolean hasPublishedValue;
  }

  private final class ComplexTunableEntry implements TunableEntry {
    ComplexTunableEntry(String normalizedPath, ComplexTunable tunable) {
      this.normalizedPath = normalizedPath;
      this.tunables = tunable;
    }

    @Override
    public void openNetwork() {
      if (typePublisher != null) {
        return;
      }
      String type = tunables.getTunableType();
      if (type != null) {
        typePublisher =
            inst.getStringTopic(ntPrefix + normalizedPath + "/.type")
                .publishEx("string", MUTABLE_PROPERTIES);
        typePublisher.set(type);
      }
    }

    @Override
    public void updateNetwork() {
      TunableRegistry.updateComplexIfNeeded(tunables);
    }

    @Override
    public void close() {
      if (typePublisher != null) {
        typePublisher.close();
        typePublisher = null;
      }
    }

    private final String normalizedPath;
    private final ComplexTunable tunables;
    private StringPublisher typePublisher;
  }

  /**
   * Constructs a new LoggedTunableBackend.
   *
   * @param inst The NetworkTables instance to use in live mode.
   * @param ntPrefix The NetworkTables topic prefix (e.g. {@code "/Tunables"}).
   */
  LoggedTunableBackend(NetworkTableInstance inst, String ntPrefix) {
    this.inst = inst;
    this.ntPrefix = normalizeNtPrefix(ntPrefix);
  }

  /**
   * Updates the NetworkTables topic prefix before {@link #start(boolean)} is called.
   *
   * @param ntPrefix The NetworkTables topic prefix (e.g. {@code "/Tunables"} or {@code ""}).
   */
  void setNtPrefix(String ntPrefix) {
    synchronized (entries) {
      if (!started && !closed) {
        this.ntPrefix = normalizeNtPrefix(ntPrefix);
      }
    }
  }

  /**
   * Starts the backend in either live or replay mode. In live mode, opens NetworkTables publishers
   * and subscribers for all tunables already registered before {@link Logger#start()}.
   *
   * @param replayMode True if running in replay mode, false for live/simulation mode.
   */
  void start(boolean replayMode) {
    synchronized (entries) {
      if (closed || started) {
        return;
      }
      started = true;
      replay = replayMode;
      if (!replay) {
        poller = new NetworkTableListenerPoller(inst);
        for (StoredEntry entry : entries.values()) {
          if (!entry.closed) {
            entry.entry.openNetwork();
          }
        }
      }
    }
  }

  private boolean hasActiveEntry(String path) {
    StoredEntry entry = entries.get(path);
    return entry != null && !entry.closed;
  }

  private boolean hasQueuedActiveEntry(String path) {
    if (updateDepth > 0) {
      Boolean pendingState = pendingPathStates.get(path);
      if (pendingState != null) {
        return pendingState;
      }
    }
    return hasActiveEntry(path);
  }

  private void enqueueDirtyEntry(StoredEntry entry) {
    if (!entry.closed && !entry.dirtyQueued) {
      entry.dirtyQueued = true;
      dirtyEntries.add(entry);
    }
  }

  private void trackEntry(StoredEntry entry) {
    if (entry.complex != null) {
      complexEntries.add(entry);
      return;
    }
    if (isAlwaysGet(entry.tunable)) {
      alwaysGetEntries.add(entry);
    } else if (entry.tunable.supportsChangeNotification()) {
      entriesByTunable.computeIfAbsent(entry.tunable, k -> new ArrayList<>()).add(entry);
      if (entry.tunable.hasChanged()) {
        enqueueDirtyEntry(entry);
      }
    } else {
      polledEntries.add(entry);
    }
  }

  private void untrackEntry(StoredEntry entry) {
    if (entry.complex != null) {
      complexEntries.remove(entry);
      return;
    }
    if (isAlwaysGet(entry.tunable)) {
      alwaysGetEntries.remove(entry);
    } else if (entry.tunable.supportsChangeNotification()) {
      List<StoredEntry> list = entriesByTunable.get(entry.tunable);
      if (list != null) {
        list.remove(entry);
        if (list.isEmpty()) {
          entriesByTunable.remove(entry.tunable);
        }
      }
    } else {
      polledEntries.remove(entry);
    }
  }

  private void clearTrackedEntries() {
    entries.clear();
    entriesByTunable.clear();
    dirtyEntries.clear();
    alwaysGetEntries.clear();
    complexEntries.clear();
    polledEntries.clear();
  }

  private void closeEntry(StoredEntry entry) {
    entry.closed = true;
    entry.entry.close();
    if (updateDepth == 0) {
      untrackEntry(entry);
    }
  }

  private void eraseEntry(String path, StoredEntry entry) {
    if (updateDepth > 0) {
      pendingPathStates.put(path, false);
      pendingMutations.add(() -> eraseEntryNow(path, entry));
    } else {
      eraseEntryNow(path, entry);
    }
  }

  private void eraseEntryNow(String path, StoredEntry entry) {
    if (entries.get(path) == entry) {
      entries.remove(path);
      untrackEntry(entry);
    }
  }

  private void applyPendingMutations() {
    try {
      while (!pendingMutations.isEmpty()) {
        List<Runnable> mutations = new ArrayList<>(pendingMutations);
        pendingMutations.clear();
        for (Runnable mutation : mutations) {
          mutation.run();
        }
      }
    } finally {
      pendingPathStates.clear();
    }
  }

  @Override
  public void close() {
    synchronized (entries) {
      if (closed) {
        return;
      }
      closed = true;
      pendingMutations.clear();
      pendingPathStates.clear();
      for (StoredEntry entry : entries.values()) {
        closeEntry(entry);
      }
      if (updateDepth > 0) {
        pendingMutations.add(this::clearTrackedEntries);
      } else {
        clearTrackedEntries();
      }
      subscriberMap.clear();
      if (poller != null) {
        poller.close();
        poller = null;
      }
    }
  }

  @Override
  public boolean publish(String path, TunableBase tunable) {
    String normalized = PathUtil.normalizeName(path);
    synchronized (entries) {
      if (closed) {
        return false;
      }
      if (hasQueuedActiveEntry(normalized)) {
        TunableRegistry.reportWarning(
            "AdvantageKit tunable '" + ntPrefix + normalized + "' already exists");
        return false;
      }
      if (updateDepth > 0) {
        pendingPathStates.put(normalized, true);
        pendingMutations.add(() -> publish(normalized, tunable));
        return true;
      }
      TunableValueEntry entry = createValueEntry(normalized, tunable);
      if (entry == null) {
        return false;
      }
      StoredEntry storedEntry = new StoredEntry(normalized, entry, tunable, null);
      entries.put(normalized, storedEntry);
      trackEntry(storedEntry);
      if (started && !replay) {
        entry.openNetwork();
      }
    }
    return true;
  }

  @SuppressWarnings("unchecked")
  private TunableValueEntry createValueEntry(String normalizedPath, TunableBase tunable) {
    return switch (tunable) {
      case TunableBoolean v -> new TunableBooleanEntry(normalizedPath, v, v.getConfig(), v, v);
      case TunableInt v -> new TunableIntEntry(normalizedPath, v, v.getConfig(), v, v);
      case TunableLong v -> new TunableLongEntry(normalizedPath, v, v.getConfig(), v, v);
      case TunableFloat v -> new TunableFloatEntry(normalizedPath, v, v.getConfig(), v, v);
      case TunableDouble v -> new TunableDoubleEntry(normalizedPath, v, v.getConfig(), v, v);
      case Tunable.TunableStruct<?> v -> new TunableStructEntry<>(normalizedPath, v);
      case Tunable.TunableStructArray<?> v -> new TunableStructArrayEntry<>(normalizedPath, v);
      case Tunable.TunableProtobuf<?> v -> new TunableProtobufEntry<>(normalizedPath, v);
      case Tunable<?> t -> {
        Class<?> cls = t.getTypeClass();
        if (cls == null) {
          TunableRegistry.reportWarning("Tunable type <null> is not supported by AdvantageKit");
          yield null;
        }
        if (cls == String.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<String>) t,
              "string",
              GenericPublisher::setString,
              NetworkTableValue::getString,
              LogTable::put,
              (table, key) -> table.get(key, ""));
        } else if (cls == byte[].class) {
          yield new TunableRawEntry(normalizedPath, (Tunable<byte[]>) t);
        } else if (cls == boolean[].class) {
          yield new TunableBooleanArrayEntry(normalizedPath, (Tunable<boolean[]>) t);
        } else if (cls == int[].class) {
          yield new TunableIntArrayEntry(normalizedPath, (Tunable<int[]>) t);
        } else if (cls == long[].class) {
          yield new TunableLongArrayEntry(normalizedPath, (Tunable<long[]>) t);
        } else if (cls == float[].class) {
          yield new TunableFloatArrayEntry(normalizedPath, (Tunable<float[]>) t);
        } else if (cls == double[].class) {
          yield new TunableDoubleArrayEntry(normalizedPath, (Tunable<double[]>) t);
        } else if (cls == String[].class) {
          yield new TunableStringArrayEntry(normalizedPath, (Tunable<String[]>) t);
        } else if (cls == Boolean.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<Boolean>) t,
              "boolean",
              GenericPublisher::setBoolean,
              NetworkTableValue::getBoolean,
              (table, key, val) -> table.put(key, val.booleanValue()),
              (table, key) -> table.get(key, false));
        } else if (cls == Integer.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<Integer>) t,
              "int",
              GenericPublisher::setInteger,
              value -> (int) value.getInteger(),
              (table, key, val) -> table.put(key, val.intValue()),
              (table, key) -> table.get(key, 0));
        } else if (cls == Long.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<Long>) t,
              "int",
              GenericPublisher::setInteger,
              NetworkTableValue::getInteger,
              (table, key, val) -> table.put(key, val.longValue()),
              (table, key) -> table.get(key, 0L));
        } else if (cls == Float.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<Float>) t,
              "float",
              GenericPublisher::setFloat,
              NetworkTableValue::getFloat,
              (table, key, val) -> table.put(key, val.floatValue()),
              (table, key) -> table.get(key, 0.0f));
        } else if (cls == Double.class) {
          yield new NullableTunableValueEntry<>(
              normalizedPath,
              (Tunable<Double>) t,
              "double",
              GenericPublisher::setDouble,
              NetworkTableValue::getDouble,
              (table, key, val) -> table.put(key, val.doubleValue()),
              (table, key) -> table.get(key, 0.0));
        } else {
          TunableRegistry.reportWarning(
              "Tunable type " + cls.getName() + " is not supported by AdvantageKit");
          yield null;
        }
      }
      default -> {
        TunableRegistry.reportWarning(
            "Tunable implementation "
                + tunable.getClass().getName()
                + " is not supported by AdvantageKit");
        yield null;
      }
    };
  }

  @Override
  public boolean publishComplex(String path, ComplexTunable tunable) {
    String normalized = PathUtil.normalizeName(path);
    synchronized (entries) {
      if (closed) {
        return false;
      }
      if (hasQueuedActiveEntry(normalized)) {
        TunableRegistry.reportWarning(
            "AdvantageKit tunable '" + ntPrefix + normalized + "' already exists");
        return false;
      }
      if (updateDepth > 0) {
        pendingPathStates.put(normalized, true);
        pendingMutations.add(() -> publishComplex(normalized, tunable));
        return true;
      }
      ComplexTunableEntry complexEntry = new ComplexTunableEntry(normalized, tunable);
      StoredEntry storedEntry = new StoredEntry(normalized, complexEntry, null, tunable);
      entries.put(normalized, storedEntry);
      trackEntry(storedEntry);
      if (started && !replay) {
        complexEntry.openNetwork();
      }
    }

    TunableRegistry.publishComplexChildren(normalized, tunable);
    return true;
  }

  @Override
  public void remove(String path) {
    String normalized = PathUtil.normalizeName(path);
    synchronized (entries) {
      if (closed) {
        return;
      }
      StoredEntry entry = entries.get(normalized);
      if (entry != null && !entry.closed) {
        closeEntry(entry);
        eraseEntry(normalized, entry);
      } else if (updateDepth > 0 && Boolean.TRUE.equals(pendingPathStates.get(normalized))) {
        pendingPathStates.put(normalized, false);
        pendingMutations.add(() -> remove(normalized));
      }
    }
  }

  @Override
  public List<PublishedTunable> removePrefix(String prefix) {
    String normalizedPrefix = PathUtil.normalizePrefix(prefix);
    List<PublishedTunable> removed = new ArrayList<>();
    synchronized (entries) {
      var iterator = entries.entrySet().iterator();
      while (iterator.hasNext()) {
        var mapEntry = iterator.next();
        if (!PathUtil.isPathOrDescendant(mapEntry.getKey(), normalizedPrefix)) {
          continue;
        }
        StoredEntry entry = mapEntry.getValue();
        if (entry.closed) {
          continue;
        }
        removed.add(new PublishedTunable(mapEntry.getKey(), entry.tunable, entry.complex));
        closeEntry(entry);
        if (updateDepth > 0) {
          String entryPath = mapEntry.getKey();
          pendingMutations.add(() -> eraseEntryNow(entryPath, entry));
        } else {
          iterator.remove();
        }
      }
      if (updateDepth > 0) {
        List<String> pendingRemoves = new ArrayList<>();
        for (var pendingEntry : pendingPathStates.entrySet()) {
          if (pendingEntry.getValue()
              && PathUtil.isPathOrDescendant(pendingEntry.getKey(), normalizedPrefix)) {
            pendingRemoves.add(pendingEntry.getKey());
          }
        }
        for (String pendingPath : pendingRemoves) {
          pendingPathStates.put(pendingPath, false);
          pendingMutations.add(() -> remove(pendingPath));
        }
      }
    }
    return removed;
  }

  @Override
  public void markDirty(TunableBase tunable) {
    synchronized (entries) {
      if (closed || isAlwaysGet(tunable) || !tunable.supportsChangeNotification()) {
        return;
      }
      List<StoredEntry> list = entriesByTunable.get(tunable);
      if (list == null) {
        return;
      }
      for (StoredEntry entry : list) {
        enqueueDirtyEntry(entry);
      }
    }
  }

  /**
   * Pulls remote tune inputs from NetworkTables (in live mode) or replays recorded tune inputs from
   * {@code table} (in replay mode). Called once per cycle during {@link
   * Logger#periodicBeforeUser()}.
   *
   * @param table The {@code TunableInputs} subtable for the current log cycle.
   */
  void updateInputs(LogTable table) {
    TunableRegistry.withUpdateMutex(() -> updateInputsLocked(table));
  }

  private void updateInputsLocked(LogTable table) {
    List<Runnable> onChangeCallbacks = new ArrayList<>();
    synchronized (entries) {
      if (closed || !started) {
        return;
      }
      if (replay) {
        replayInputs(table, onChangeCallbacks);
      } else {
        captureLiveInputs(table, onChangeCallbacks);
      }
    }

    // Run onTune callbacks outside the entries lock so they can publish or remove tunables.
    for (Runnable callback : onChangeCallbacks) {
      callback.run();
    }
  }

  private void captureLiveInputs(LogTable table, List<Runnable> onChangeCallbacks) {
    if (poller == null) {
      return;
    }

    // Drain all NT tune events, coalescing to last-write-wins per tunable entry.
    for (NetworkTableEvent event : poller.readQueue()) {
      if (event.valueData == null || event.valueData.value == null) {
        continue;
      }
      TunableValueEntry entry = subscriberMap.get(event.valueData.subentry);
      if (entry == null) {
        continue;
      }
      if (event.is(NetworkTableEvent.Kind.IMMEDIATE) && !entry.matchesTopicType()) {
        continue;
      }
      entry.setPendingTuneValue(event.valueData.value);
    }

    // Apply coalesced tunes in canonical sorted path order (TreeMap iteration order).
    List<String> tunedPaths = new ArrayList<>();
    for (StoredEntry stored : entries.values()) {
      if (stored.closed || !(stored.entry instanceof TunableValueEntry valueEntry)) {
        continue;
      }
      NetworkTableValue pending = valueEntry.consumePendingTuneValue();
      if (pending == null) {
        continue;
      }
      if (valueEntry.applyLiveTune(pending, table, onChangeCallbacks)) {
        // Mark dirty so update() echoes the tuned value back to NT (important for ROBUST tunables).
        if (stored.tunable != null && !isAlwaysGet(stored.tunable)) {
          enqueueDirtyEntry(stored);
        }
        tunedPaths.add(stored.path);
      }
    }

    if (!tunedPaths.isEmpty()) {
      if (table.getMetadata(TUNED_PATHS_KEY) == null) {
        table.setMetadata(
            TUNED_PATHS_KEY,
            "detail",
            "Paths of WPILib Tunables that were modified remotely during this loop cycle (used for deterministic replay).");
        table.setMetadata(
            TUNE_SEQ_KEY,
            "detail",
            "Monotonically increasing sequence number incremented whenever one or more tunables are modified remotely.");
      }
      tuneSeq++;
      table.put(TUNED_PATHS_KEY, tunedPaths.toArray(EMPTY_STRING_ARRAY));
      table.put(TUNE_SEQ_KEY, tuneSeq);
    } else if (tuneSeq > 0) {
      table.put(TUNED_PATHS_KEY, EMPTY_STRING_ARRAY);
    }
  }

  private void replayInputs(LogTable table, List<Runnable> onChangeCallbacks) {
    long seq = table.get(TUNE_SEQ_KEY, 0L);
    if (seq == lastReplayedSeq) {
      return;
    }
    lastReplayedSeq = seq;
    String[] tunedPaths = table.get(TUNED_PATHS_KEY, EMPTY_STRING_ARRAY);
    for (String path : tunedPaths) {
      StoredEntry stored = entries.get(path);
      if (stored == null
          || stored.closed
          || !(stored.entry instanceof TunableValueEntry valueEntry)) {
        continue;
      }
      valueEntry.applyReplayTune(table, onChangeCallbacks);
    }
  }

  private void updateComplexEntries() {
    try {
      updatedComplexEntries.clear();
      for (StoredEntry entry : complexEntries) {
        if (!entry.closed && updatedComplexEntries.put(entry.complex, Boolean.TRUE) == null) {
          entry.entry.updateNetwork();
        }
      }
    } finally {
      updatedComplexEntries.clear();
    }
  }

  private void updateAlwaysGetEntries() {
    for (StoredEntry entry : alwaysGetEntries) {
      if (!entry.closed) {
        if (!replay) {
          entry.entry.updateNetwork();
        }
        if (entry.tunable.hasChanged()) {
          TunableRegistry.resetChangedAfterUpdate(entry.tunable);
        }
      }
    }
  }

  private void updatePolledEntries() {
    for (StoredEntry entry : polledEntries) {
      if (!entry.closed && entry.tunable.hasChanged()) {
        if (!replay) {
          entry.entry.updateNetwork();
        }
        TunableRegistry.resetChangedAfterUpdate(entry.tunable);
      }
    }
  }

  private void updateDirtyEntries() {
    for (StoredEntry entry : dirtyEntries) {
      entry.dirtyQueued = false;
      if (!entry.closed) {
        if (!replay) {
          entry.entry.updateNetwork();
        }
        if (entry.tunable.hasChanged()) {
          TunableRegistry.resetChangedAfterUpdate(entry.tunable);
        }
      }
    }
    dirtyEntries.clear();
  }

  @Override
  public void update() {
    synchronized (entries) {
      if (closed || !started) {
        return;
      }
      updateDepth++;
      try {
        updateComplexEntries();
        updateAlwaysGetEntries();
        updatePolledEntries();
        updateDirtyEntries();
      } finally {
        updateDepth--;
        if (updateDepth == 0) {
          applyPendingMutations();
        }
      }
    }
  }
}
