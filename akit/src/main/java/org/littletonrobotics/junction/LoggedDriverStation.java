// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import org.littletonrobotics.conduit.ConduitApi;
import org.wpilib.driverstation.MatchType;
import org.wpilib.driverstation.RobotState;
import org.wpilib.hardware.hal.AllianceStationID;
import org.wpilib.hardware.hal.RobotMode;
import org.wpilib.hardware.hal.simulation.DriverStationDataJNI;
import org.wpilib.simulation.DriverStationSim;

/** Manages logging and replaying data from the driver station (robot state, joysticks, etc.) */
class LoggedDriverStation {
  private LoggedDriverStation() {}

  /** Save the current DS state to the log table. */
  public static void saveToLog(LogTable table) {
    if (table.getMetadata("AllianceStation") == null) {
      initMetadata(table);
    }

    ConduitApi conduit = ConduitApi.getInstance();

    table.put("AllianceStation", conduit.getAllianceStation());
    table.put("EventName", conduit.getEventName());
    table.put("GameData", conduit.getGameData());
    table.put("MatchNumber", conduit.getMatchNumber());
    table.put("ReplayNumber", conduit.getReplayNumber());
    table.put("MatchType", conduit.getMatchType());
    table.put("MatchTime", conduit.getMatchTime(), "seconds");

    long controlWord = conduit.getControlWord();
    long opModeId =
        (controlWord & 0x00FFFFFFFFFFFFFFL) == 0
            ? 0L
            : (controlWord & (0x00FFFFFFFFFFFFFFL | 0x0300000000000000L));
    table.put("Enabled", (controlWord & (1L << 58)) != 0);
    table.put("RobotMode", RobotMode.fromInt((int) (controlWord >> 56) & 3));
    table.put("OpModeId", opModeId);
    table.put("OpMode", RobotState.getOpMode()); // Not replayed
    table.put("EmergencyStop", (controlWord & (1L << 59)) != 0);
    table.put("FMSAttached", (controlWord & (1L << 60)) != 0);
    table.put("DSAttached", (controlWord & (1L << 61)) != 0);
    table.put("DSAddress", conduit.getDriverStationIP()); // Not replayed

    for (int id = 0; id < ConduitApi.NUM_JOYSTICKS; id++) {
      LogTable joystickTable = table.getSubtable("Joystick" + Integer.toString(id));
      joystickTable.put("Name", conduit.getJoystickName(id).trim());
      joystickTable.put("Type", conduit.getJoystickType(id));
      joystickTable.put("IsGamepad", conduit.isGamepad(id));
      joystickTable.put("SupportedOutputs", conduit.getJoystickSupportedOutputs(id));

      joystickTable.put("ButtonsAvailable", conduit.getButtonsAvailable(id));
      joystickTable.put("ButtonValues", conduit.getButtonValues(id));
      joystickTable.put("POVsAvailable", conduit.getPovsAvailable(id));
      joystickTable.put("POVValues", conduit.getPovValues(id));
      joystickTable.put("AxesAvailable", conduit.getAxesAvailable(id));
      joystickTable.put("AxisValues", conduit.getAxisValues(id));
      joystickTable.put("AxisRawValues", conduit.getAxisValuesRaw(id));

      int touchpadCount = conduit.getTouchpadCount(id);
      joystickTable.put("TouchpadCount", touchpadCount);
      for (int t = 0; t < touchpadCount; t++) {
        int fingerCount = conduit.getTouchpadFingerCount(id, t);
        String fingerCountKey = "Touchpad/" + t + "/FingerCount";
        if (joystickTable.getMetadata(fingerCountKey) == null) {
          joystickTable.setMetadata(
              fingerCountKey,
              "detail",
              "Number of simultaneous touch points supported on this touchpad.");
        }
        joystickTable.put(fingerCountKey, fingerCount);
        for (int f = 0; f < fingerCount; f++) {
          String fingerPrefix = "Touchpad/" + t + "/Finger/" + f + "/";
          if (joystickTable.getMetadata(fingerPrefix + "Down") == null) {
            joystickTable.setMetadata(
                fingerPrefix + "Down",
                "detail",
                "Whether finger " + f + " is currently touching this touchpad.");
            joystickTable.setMetadata(
                fingerPrefix + "X",
                "detail",
                "Horizontal position of finger " + f + " on this touchpad.");
            joystickTable.setMetadata(
                fingerPrefix + "Y",
                "detail",
                "Vertical position of finger " + f + " on this touchpad.");
          }
          joystickTable.put(fingerPrefix + "Down", conduit.getTouchpadFingerDown(id, t, f));
          joystickTable.put(fingerPrefix + "X", conduit.getTouchpadFingerX(id, t, f));
          joystickTable.put(fingerPrefix + "Y", conduit.getTouchpadFingerY(id, t, f));
        }
      }
    }
  }

  private static void initMetadata(LogTable table) {
    table.setMetadata(
        "AllianceStation",
        "detail",
        "Assigned alliance station ID (0 = Unknown, 1-3 = Red 1-3, 4-6 = Blue 1-3).");
    table.setMetadata(
        "EventName",
        "detail",
        "Name of the current FMS competition event (empty when not connected to FMS).");
    table.setMetadata(
        "GameData",
        "detail",
        "Game-specific message sent by the FMS or Driver Station for the current match.");
    table.setMetadata(
        "MatchNumber", "detail", "Current match number reported by the FMS or Driver Station.");
    table.setMetadata(
        "ReplayNumber",
        "detail",
        "Match replay counter reported by the FMS (0 for the initial play of a match).");
    table.setMetadata(
        "MatchType",
        "detail",
        "Current match type (0 = None, 1 = Practice, 2 = Qualification, 3 = Elimination).");
    table.setMetadata(
        "MatchTime",
        "detail",
        "Approximate time remaining in the current match period (-1 when not in a match or disconnected).");
    table.setMetadata(
        "Enabled", "detail", "Whether the robot is currently enabled by the Driver Station.");
    table.setMetadata(
        "RobotMode",
        "detail",
        "Current operating mode of the robot (Disabled, Autonomous, Teleop, Test, etc.).");
    table.setMetadata(
        "OpModeId",
        "detail",
        "Hashed numeric identifier of the selected OpMode (derived from its robot mode and name; used for replay).");
    table.setMetadata(
        "OpMode",
        "detail",
        "Name of the currently selected OpMode (diagnostics only; OpModeId is used for replay).");
    table.setMetadata(
        "EmergencyStop", "detail", "Whether the robot is currently emergency-stopped (E-stopped).");
    table.setMetadata(
        "FMSAttached",
        "detail",
        "Whether the Driver Station is connected to a Field Management System (FMS).");
    table.setMetadata(
        "DSAttached", "detail", "Whether the robot is connected to a Driver Station.");
    table.setMetadata(
        "DSAddress", "detail", "IP address of the connected Driver Station (not replayed).");

    for (int id = 0; id < ConduitApi.NUM_JOYSTICKS; id++) {
      LogTable joystickTable = table.getSubtable("Joystick" + Integer.toString(id));
      joystickTable.setMetadata(
          "Name", "detail", "USB device name reported for this joystick port.");
      joystickTable.setMetadata(
          "Type", "detail", "WPILib HID/gamepad type identifier for this joystick.");
      joystickTable.setMetadata(
          "IsGamepad",
          "detail",
          "Whether the Driver Station recognizes this controller as a standard gamepad.");
      joystickTable.setMetadata(
          "SupportedOutputs",
          "detail",
          "Bitmask of feedback outputs (rumble, LEDs, etc.) supported by this controller.");
      joystickTable.setMetadata(
          "ButtonsAvailable",
          "detail",
          "Bitmask indicating which button indices are present on this controller.");
      joystickTable.setMetadata(
          "ButtonValues",
          "detail",
          "Bitmask of currently pressed button states on this controller.");
      joystickTable.setMetadata(
          "POVsAvailable",
          "detail",
          "Bitmask indicating which POV (D-pad) indices are present on this controller.");
      joystickTable.setMetadata(
          "POVValues",
          "detail",
          "Current direction value for each POV (D-pad) on this controller.");
      joystickTable.setMetadata(
          "AxesAvailable",
          "detail",
          "Bitmask indicating which analog axis indices are present on this controller.");
      joystickTable.setMetadata(
          "AxisValues",
          "detail",
          "Normalized values (-1.0 to 1.0) for each analog axis on this controller.");
      joystickTable.setMetadata(
          "AxisRawValues", "detail", "Raw integer values for each analog axis on this controller.");
      joystickTable.setMetadata(
          "TouchpadCount", "detail", "Number of touchpads present on this controller.");
    }
  }

  /** Read the DS state to the log table and publish to the HAL sim. */
  public static void replayFromLog(LogTable table) {
    DriverStationSim.setAllianceStationId(
        switch (table.get("AllianceStation", 0)) {
          case 1 -> AllianceStationID.RED_1;
          case 2 -> AllianceStationID.RED_2;
          case 3 -> AllianceStationID.RED_3;
          case 4 -> AllianceStationID.BLUE_1;
          case 5 -> AllianceStationID.BLUE_2;
          case 6 -> AllianceStationID.BLUE_3;
          default -> AllianceStationID.UNKNOWN;
        });
    DriverStationSim.setEventName(table.get("EventName", ""));
    DriverStationSim.setGameData(table.get("GameData", ""));
    DriverStationSim.setMatchNumber(table.get("MatchNumber", 0));
    DriverStationSim.setReplayNumber(table.get("ReplayNumber", 0));
    DriverStationSim.setMatchType(
        switch (table.get("MatchType", 0)) {
          case 1 -> MatchType.PRACTICE;
          case 2 -> MatchType.QUALIFICATION;
          case 3 -> MatchType.ELIMINATION;
          default -> MatchType.NONE;
        });
    DriverStationSim.setMatchTime(table.get("MatchTime", -1.0));

    boolean dsAttached = table.get("DSAttached", false);
    DriverStationSim.setEnabled(table.get("Enabled", false));
    DriverStationSim.setRobotMode(table.get("RobotMode", RobotMode.UNKNOWN));
    DriverStationSim.setOpMode(table.get("OpModeId", 0L));
    DriverStationSim.setEStop(table.get("EmergencyStop", false));
    DriverStationSim.setFmsAttached(table.get("FMSAttached", false));
    DriverStationSim.setDsAttached(dsAttached);

    for (int id = 0; id < ConduitApi.NUM_JOYSTICKS; id++) {
      LogTable joystickTable = table.getSubtable("Joystick" + Integer.toString(id));
      DriverStationSim.setJoystickName(id, joystickTable.get("Name", ""));
      DriverStationSim.setJoystickGamepadType(id, joystickTable.get("Type", 0));
      DriverStationSim.setJoystickIsGamepad(id, joystickTable.get("IsGamepad", false));
      DriverStationSim.setJoystickSupportedOutputs(id, joystickTable.get("SupportedOutputs", 0));

      DriverStationSim.setJoystickButtonsAvailable(id, joystickTable.get("ButtonsAvailable", 0L));
      DriverStationDataJNI.setJoystickButtonsValue(id, joystickTable.get("ButtonValues", 0L));

      DriverStationSim.setJoystickPOVsAvailable(id, joystickTable.get("POVsAvailable", 0));
      int[] povValues = joystickTable.get("POVValues", new int[0]);
      for (int i = 0; i < povValues.length; i++) {
        DriverStationDataJNI.setJoystickPOV(id, i, (byte) povValues[i]);
      }

      DriverStationSim.setJoystickAxesAvailable(id, joystickTable.get("AxesAvailable", 0));
      float[] axisValues = joystickTable.get("AxisValues", new float[0]);
      for (int i = 0; i < axisValues.length; i++) {
        DriverStationSim.setJoystickAxis(id, i, axisValues[i]);
      }

      int touchpadCount = joystickTable.get("TouchpadCount", 0);
      int[] fingerCounts = new int[touchpadCount];
      for (int t = 0; t < touchpadCount; t++) {
        fingerCounts[t] = joystickTable.get("Touchpad/" + t + "/FingerCount", 0);
      }
      DriverStationDataJNI.setTouchpadCounts(id, touchpadCount, fingerCounts);
      for (int t = 0; t < touchpadCount; t++) {
        int fingerCount = fingerCounts[t];
        for (int f = 0; f < fingerCount; f++) {
          boolean down = joystickTable.get("Touchpad/" + t + "/Finger/" + f + "/Down", false);
          float x = joystickTable.get("Touchpad/" + t + "/Finger/" + f + "/X", 0.0f);
          float y = joystickTable.get("Touchpad/" + t + "/Finger/" + f + "/Y", 0.0f);
          DriverStationDataJNI.setTouchpadFinger(id, t, f, down, x, y);
        }
      }
    }

    if (dsAttached) {
      // https://wpilib.slack.com/archives/C05ATJ3A2TC/p1730995258684039
      DriverStationSim.notifyNewData();
    }
  }
}
