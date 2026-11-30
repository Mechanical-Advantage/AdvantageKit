// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.drive;

import com.revrobotics.spark.SparkBase;
import com.revrobotics.util.Signal;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.Supplier;
import org.wpilib.system.Notifier;
import org.wpilib.system.Timer;

/**
 * Provides an interface for asynchronously reading high-frequency measurements to a set of queues.
 *
 * <p>Measurements can be provided by a supplier of either Spark signals or generic OptionalDouble
 * values.
 */
public class SparkOdometryThread {
  private final List<Supplier<OptionalDouble>> signals = new ArrayList<>();
  private final List<Queue<Double>> signalQueues = new ArrayList<>();
  private final List<Queue<Double>> timestampQueues = new ArrayList<>();

  private static SparkOdometryThread instance = null;
  private Notifier notifier = new Notifier(this::run);

  public static SparkOdometryThread getInstance() {
    if (instance == null) {
      instance = new SparkOdometryThread();
    }
    return instance;
  }

  private SparkOdometryThread() {
    notifier.setName("OdometryThread");
  }

  public void start() {
    if (timestampQueues.size() > 0) {
      notifier.startPeriodic(1.0 / DriveConstants.odometryFrequency);
    }
  }

  /** Registers a Spark signal to be read from the thread. */
  public Queue<Double> registerSignal(SparkBase spark, Supplier<Signal<Double>> signal) {
    Queue<Double> queue = new ArrayBlockingQueue<>(20);
    Drive.odometryLock.lock();
    try {
      signals.add(
          () -> {
            var value = signal.get();
            if (value.isValid()) {
              return OptionalDouble.of(value.get());
            } else {
              return OptionalDouble.empty();
            }
          });
      signalQueues.add(queue);
    } finally {
      Drive.odometryLock.unlock();
    }
    return queue;
  }

  /**
   * Registers a generic signal to be read from the thread.
   *
   * <p>The supplier should return an empty optional when the signal is not available.
   */
  public Queue<Double> registerSignal(Supplier<OptionalDouble> signal) {
    Queue<Double> queue = new ArrayBlockingQueue<>(20);
    Drive.odometryLock.lock();
    try {
      signals.add(signal);
      signalQueues.add(queue);
    } finally {
      Drive.odometryLock.unlock();
    }
    return queue;
  }

  /** Returns a new queue that returns timestamp values for each sample. */
  public Queue<Double> makeTimestampQueue() {
    Queue<Double> queue = new ArrayBlockingQueue<>(20);
    Drive.odometryLock.lock();
    try {
      timestampQueues.add(queue);
    } finally {
      Drive.odometryLock.unlock();
    }
    return queue;
  }

  private void run() {
    // Save new data to queues
    Drive.odometryLock.lock();
    try {
      // Get sample timestamp
      // TODO: Use Spark signal timestamps
      double timestamp = Timer.getMonotonicTimestamp();

      // Read signals, checking if any are invalid
      double[] signalValues = new double[signals.size()];
      boolean isValid = true;
      for (int i = 0; i < signals.size(); i++) {
        var value = signals.get(i).get();
        if (value.isPresent()) {
          signalValues[i] = value.getAsDouble();
        } else {
          isValid = false;
          break;
        }
      }

      // If valid, add values to queues
      if (isValid) {
        for (int i = 0; i < signals.size(); i++) {
          signalQueues.get(i).offer(signalValues[i]);
        }
        for (int i = 0; i < timestampQueues.size(); i++) {
          timestampQueues.get(i).offer(timestamp);
        }
      }
    } finally {
      Drive.odometryLock.unlock();
    }
  }
}
