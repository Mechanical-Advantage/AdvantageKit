// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.littletonrobotics.conduit.ConduitApi;
import org.wpilib.driverstation.DriverStationErrors;
import org.wpilib.util.Alert;
import org.wpilib.util.Alert.Level;

/** Console logging source. Users should not interact with this class directly. */
public interface ConsoleSource extends AutoCloseable {
  /**
   * Reads all console data that has been produced since the last call to this method.
   *
   * @return The console data
   */
  public String getNewData();

  /**
   * Returns whether the fault for the console source is active.
   *
   * @return The fault state.
   */
  public default boolean getFault() {
    return false;
  }

  /**
   * Reads console data while running in the simulator. Saves stdout and sterr from Java only (not
   * native code), and only includes lines logged after this class was instantiated.
   */
  class Simulator implements ConsoleSource {
    private final PrintStream originalStdout;
    private final PrintStream originalStderr;
    private final ByteArrayOutputStream customStdout = new ByteArrayOutputStream();
    private final ByteArrayOutputStream customStderr = new ByteArrayOutputStream();
    private int customStdoutPos = 0;
    private int customStderrPos = 0;

    /** Create simulator console source. */
    public Simulator() {
      originalStdout = System.out;
      originalStderr = System.err;
      System.setOut(new PrintStream(new SplitStream(originalStdout, customStdout)));
      System.setErr(new PrintStream(new SplitStream(originalStderr, customStderr)));
    }

    @Override
    public String getNewData() {
      String fullStdoutStr = customStdout.toString();
      String newStdoutStr = fullStdoutStr.substring(customStdoutPos);
      customStdoutPos = fullStdoutStr.length();

      String fullStderrStr = customStderr.toString();
      String newStderrStr = fullStderrStr.substring(customStderrPos);
      customStderrPos = fullStderrStr.length();

      return newStdoutStr + newStderrStr;
    }

    @Override
    public void close() throws Exception {
      System.setOut(originalStdout);
      System.setErr(originalStderr);
    }

    private class SplitStream extends OutputStream {
      private final OutputStream[] streams;

      public SplitStream(OutputStream... streams) {
        this.streams = streams;
      }

      @Override
      public void write(int b) throws IOException {
        for (int i = 0; i < streams.length; i++) {
          streams[i].write(b);
        }
      }
    }
  }

  /**
   * Reads console data on Systemcore. Saves stdout and sterr from both Java and native code,
   * including lines logged before this class was instantiated.
   */
  class Systemcore implements ConsoleSource {
    private boolean failedFault = false;
    private byte[] scratchBytes = new byte[256];
    private static final Alert failedAlert =
        new Alert(
            "AdvantageKit",
            "systemcore-console-failed",
            "Failed to capture console data to AdvantageKit log.",
            Level.MEDIUM);

    /** Creates a new Systemcore console source. */
    public Systemcore() {
      if (!ConduitApi.getInstance().startConsoleCapture()) {
        DriverStationErrors.reportError(
            "[AdvantageKit] Failed to start console capture, disabling.", true);
        failedFault = true;
        failedAlert.set(true);
      }
    }

    @Override
    public String getNewData() {
      if (failedFault) {
        return "";
      }

      ConduitApi conduit = ConduitApi.getInstance();
      long status = conduit.captureConsole();
      if (status < 0) {
        DriverStationErrors.reportError(
            "[AdvantageKit] Failed to read from console capture, disabling.", true);
        failedFault = true;
        failedAlert.set(true);
        return "";
      }

      int size = (int) status;
      if (size <= 0) {
        return "";
      }

      int version = (int) (status >>> 32);
      ByteBuffer buffer = conduit.getConsoleBuffer(version);
      if (buffer == null) {
        return "";
      }

      if (size > scratchBytes.length) {
        scratchBytes = new byte[size];
      }
      buffer.position(0);
      buffer.get(scratchBytes, 0, size);
      return new String(scratchBytes, 0, size, StandardCharsets.UTF_8);
    }

    @Override
    public boolean getFault() {
      return failedFault;
    }

    @Override
    public void close() throws Exception {
      ConduitApi.getInstance().stopConsoleCapture();
    }
  }
}
