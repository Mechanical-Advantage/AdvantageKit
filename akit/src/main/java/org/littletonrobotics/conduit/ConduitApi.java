// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.conduit;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import org.littletonrobotics.conduit.schema.CANInfo;
import org.littletonrobotics.conduit.schema.CoreInputs;
import org.littletonrobotics.conduit.schema.DSData;
import org.littletonrobotics.conduit.schema.Joystick;
import org.littletonrobotics.conduit.schema.NetworkStatus;
import org.littletonrobotics.conduit.schema.PDPData;
import org.littletonrobotics.conduit.schema.SystemData;
import org.littletonrobotics.conduit.schema.Vector3;
import org.wpilib.hardware.power.PowerDistribution;
import org.wpilib.math.geometry.Quaternion;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;

public class ConduitApi {
  // Length constants
  public static final int NUM_JOYSTICKS = 6;
  public static final int NUM_CAN_BUSES = 5;

  private static final byte[] eventNameBytes = new byte[65];
  private static final byte[] gameDataBytes = new byte[65];
  private static final byte[] joystickNameBytes = new byte[256];
  private static final byte[] osHashBytes = new byte[65];
  private static final byte[] osSlotBytes = new byte[65];
  private static final byte[] osVersionBytes = new byte[65];
  private static final byte[] serialNumberBytes = new byte[32];
  private static final byte[] canOwnerBytes = new byte[16];
  private static final byte[] emmcStatusBytes = new byte[32];

  private static ConduitApi instance = null;

  private static final Charset utf8Charset = Charset.forName("UTF-8");

  public static ConduitApi getInstance() {
    if (instance == null) {
      instance = new ConduitApi();
    }
    return instance;
  }

  private final CoreInputs inputs = new CoreInputs();
  private final DSData ds;
  private final PDPData pdp;
  private final SystemData sys;
  private final Joystick[] joysticks = new Joystick[NUM_JOYSTICKS];
  private ByteBuffer alertBuffer = null;
  private int lastAlertBufferVersion = 0;
  private ByteBuffer consoleBuffer = null;
  private int lastConsoleBufferVersion = 0;

  private ConduitApi() {
    ConduitJni.start();
    ByteBuffer buffer = ConduitJni.getBuffer();
    buffer.order(ByteOrder.LITTLE_ENDIAN);

    inputs.__init(0, buffer);
    ds = inputs.ds();
    pdp = inputs.pdp();
    sys = inputs.sys();
    for (int i = 0; i < NUM_JOYSTICKS; i++) {
      joysticks[i] = ds.joysticks(new Joystick(), i);
    }
  }

  public void captureData() {
    ConduitJni.capture();
  }

  public long getTimestamp() {
    return inputs.timestamp();
  }

  public int getAllianceStation() {
    return ds.allianceStation();
  }

  public String getEventName() {
    int i;
    for (i = 0; i < eventNameBytes.length; i++) {
      eventNameBytes[i] = (byte) ds.eventName(i);
      if (eventNameBytes[i] == 0) {
        break;
      }
    }
    return new String(eventNameBytes, 0, i, utf8Charset);
  }

  public String getGameData() {
    int i;
    for (i = 0; i < gameDataBytes.length; i++) {
      gameDataBytes[i] = (byte) ds.gameData(i);
      if (gameDataBytes[i] == 0) {
        break;
      }
    }
    return new String(gameDataBytes, 0, i, utf8Charset);
  }

  public int getMatchNumber() {
    return ds.matchNumber();
  }

  public int getReplayNumber() {
    return ds.replayNumber();
  }

  public int getMatchType() {
    return ds.matchType();
  }

  public long getControlWord() {
    return ds.controlWord();
  }

  public double getMatchTime() {
    return ds.matchTime();
  }

  public String getJoystickName(int joystickId) {
    int i;
    for (i = 0; i < joystickNameBytes.length; i++) {
      joystickNameBytes[i] = (byte) joysticks[joystickId].name(i);
      if (joystickNameBytes[i] == 0) break;
    }

    return new String(joystickNameBytes, 0, i, utf8Charset);
  }

  public int getJoystickType(int joystickId) {
    return joysticks[joystickId].type();
  }

  public int getJoystickSupportedOutputs(int joystickId) {
    return joysticks[joystickId].supportedOutputs();
  }

  public long getButtonsAvailable(int joystickId) {
    return joysticks[joystickId].buttonsAvailable();
  }

  public long getButtonValues(int joystickId) {
    return joysticks[joystickId].buttons();
  }

  public int getAxesAvailable(int joystickId) {
    return joysticks[joystickId].axesAvailable();
  }

  public float[] getAxisValues(int joystickId) {
    int count = availableToCount(getAxesAvailable(joystickId));
    float[] ret = new float[count];
    for (int i = 0; i < count; i++) {
      ret[i] = joysticks[joystickId].axisValues(i);
    }
    return ret;
  }

  public int[] getAxisValuesRaw(int joystickId) {
    int count = availableToCount(getAxesAvailable(joystickId));
    int[] ret = new int[count];
    for (int i = 0; i < count; i++) {
      ret[i] = (int) joysticks[joystickId].axisRaw(i);
    }
    return ret;
  }

  public int getPovsAvailable(int joystickId) {
    return joysticks[joystickId].povsAvailable();
  }

  public int[] getPovValues(int joystickId) {
    int count = availableToCount(getPovsAvailable(joystickId));
    int[] ret = new int[count];
    for (int i = 0; i < count; i++) {
      ret[i] = joysticks[joystickId].povValues(i);
    }
    return ret;
  }

  public boolean isGamepad(int joystickId) {
    return joysticks[joystickId].isGamepad();
  }

  public int getTouchpadCount(int joystickId) {
    return joysticks[joystickId].touchpadCount();
  }

  public int getTouchpadFingerCount(int joystickId, int touchpadId) {
    return joysticks[joystickId].touchpads(touchpadId).fingerCount();
  }

  public boolean getTouchpadFingerDown(int joystickId, int touchpadId, int fingerId) {
    return joysticks[joystickId].touchpads(touchpadId).fingers(fingerId).down() != 0;
  }

  public float getTouchpadFingerX(int joystickId, int touchpadId, int fingerId) {
    return joysticks[joystickId].touchpads(touchpadId).fingers(fingerId).x();
  }

  public float getTouchpadFingerY(int joystickId, int touchpadId, int fingerId) {
    return joysticks[joystickId].touchpads(touchpadId).fingers(fingerId).y();
  }

  public void configurePowerDistribution(PowerDistribution powerDistribution) {
    ConduitJni.configurePowerDistribution(powerDistribution);
  }

  public int getPDPChannelCount() {
    return pdp.channelCount();
  }

  public int getPDPHandle() {
    return pdp.handle();
  }

  public int getPDPType() {
    return pdp.type();
  }

  public int getPDPModuleId() {
    return pdp.moduleId();
  }

  public long getPDPFaults() {
    return pdp.faults();
  }

  public long getPDPStickyFaults() {
    return pdp.stickyFaults();
  }

  public double getPDPTemperature() {
    return pdp.temperature();
  }

  public double getPDPVoltage() {
    return pdp.voltage();
  }

  public double getPDPChannelCurrent(int channel) {
    return pdp.channelCurrent(channel);
  }

  public double getPDPTotalCurrent() {
    return pdp.totalCurrent();
  }

  public double getPDPTotalPower() {
    return pdp.totalPower();
  }

  public double getPDPTotalEnergy() {
    return pdp.totalEnergy();
  }

  public double getBatteryVoltage() {
    return sys.batteryVoltage();
  }

  public boolean getSystemActive() {
    return sys.systemActive();
  }

  public long getTeamNumber() {
    return sys.teamNumber();
  }

  public long getEpochTime() {
    return sys.epochTime();
  }

  public boolean getEpochTimeValid() {
    return sys.epochTimeValid();
  }

  public String getSerialNumber() {
    int i;
    for (i = 0; i < serialNumberBytes.length; i++) {
      serialNumberBytes[i] = (byte) sys.serialNumber(i);
      if (serialNumberBytes[i] == 0) break;
    }
    return new String(serialNumberBytes, 0, i, utf8Charset);
  }

  public int getRuntimeType() {
    return sys.runtimeType();
  }

  public int getCommsDisableCount() {
    return sys.commsDisableCount();
  }

  public String getDriverStationIP() {
    long ip = sys.dsIpAddress();
    if (ip == 0) {
      return "";
    }
    return ((ip >> 24) & 0xFF)
        + "."
        + ((ip >> 16) & 0xFF)
        + "."
        + ((ip >> 8) & 0xFF)
        + "."
        + (ip & 0xFF);
  }

  public boolean getFaultBrownout() {
    return sys.faultBrownout();
  }

  public boolean getFaultCanbusDown() {
    return sys.faultCanbusDown();
  }

  public boolean getFaultCanbusUnavail() {
    return sys.faultCanbusUnavail();
  }

  public boolean getFaultDisplay() {
    return sys.faultDisplay();
  }

  public boolean getFaultIMU() {
    return sys.faultImu();
  }

  public boolean getFaultIO() {
    return sys.faultIo();
  }

  public boolean getFaultRSL() {
    return sys.faultRsl();
  }

  public boolean getFaultUSB() {
    return sys.faultUsb();
  }

  public boolean getFaultUndervoltage() {
    return sys.faultUndervoltage();
  }

  public boolean getFaultUndervoltageSticky() {
    return sys.faultUndervoltageSticky();
  }

  public boolean getFaultEMMC() {
    return sys.faultEmmc();
  }

  public long getFaultCountBrownout() {
    return sys.faultCountBrownout();
  }

  public long getFaultCountCanbusDown() {
    return sys.faultCountCanbusDown();
  }

  public long getFaultCountCanbusUnavail() {
    return sys.faultCountCanbusUnavail();
  }

  public long getFaultCountDisplay() {
    return sys.faultCountDisplay();
  }

  public long getFaultCountIMU() {
    return sys.faultCountImu();
  }

  public long getFaultCountIO() {
    return sys.faultCountIo();
  }

  public long getFaultCountRSL() {
    return sys.faultCountRsl();
  }

  public long getFaultCountUSB() {
    return sys.faultCountUsb();
  }

  public NetworkStatus getNetworkEthernet() {
    return sys.networkEthernet();
  }

  public NetworkStatus getNetworkWiFi() {
    return sys.networkWifi();
  }

  public NetworkStatus getNetworkUSBTether() {
    return sys.networkUsbTether();
  }

  public NetworkStatus getNetworkCAN(int bus) {
    return sys.networkCan(bus);
  }

  public CANInfo getNetworkCANInfo(int bus) {
    return sys.networkCanInfo(bus);
  }

  public String getNetworkCANOwner(int bus) {
    CANInfo info = sys.networkCanInfo(bus);
    int i;
    for (i = 0; i < canOwnerBytes.length; i++) {
      canOwnerBytes[i] = (byte) info.owner(i);
      if (canOwnerBytes[i] == 0) break;
    }
    return new String(canOwnerBytes, 0, i, utf8Charset);
  }

  public double getCPUPercent() {
    return sys.cpuPercent();
  }

  public double getCPUTempCelcius() {
    return sys.cpuTemp();
  }

  public double getCurrent3V3() {
    return sys.current3v3();
  }

  public String getOSHash() {
    int i;
    for (i = 0; i < osHashBytes.length; i++) {
      osHashBytes[i] = (byte) sys.osHash(i);
      if (osHashBytes[i] == 0) break;
    }
    return new String(osHashBytes, 0, i, utf8Charset);
  }

  public String getOSSlot() {
    int i;
    for (i = 0; i < osSlotBytes.length; i++) {
      osSlotBytes[i] = (byte) sys.osSlot(i);
      if (osSlotBytes[i] == 0) break;
    }
    return new String(osSlotBytes, 0, i, utf8Charset);
  }

  public String getOSVersion() {
    int i;
    for (i = 0; i < osVersionBytes.length; i++) {
      osVersionBytes[i] = (byte) sys.osVersion(i);
      if (osVersionBytes[i] == 0) break;
    }
    return new String(osVersionBytes, 0, i, utf8Charset);
  }

  public long getMemoryUsageBytes() {
    return sys.memoryUsageBytes();
  }

  public long getMemoryTotalBytes() {
    return sys.memoryTotalBytes();
  }

  public double getMemoryPercent() {
    return sys.memoryPercent();
  }

  public long getStorageUsageBytes() {
    return sys.storageUsageBytes();
  }

  public long getStorageTotalBytes() {
    return sys.storageTotalBytes();
  }

  public double getStoragePercent() {
    return sys.storagePercent();
  }

  public String getEMMCStatus() {
    int i;
    for (i = 0; i < emmcStatusBytes.length; i++) {
      emmcStatusBytes[i] = (byte) sys.emmcStatus(i);
      if (emmcStatusBytes[i] == 0) break;
    }
    return new String(emmcStatusBytes, 0, i, utf8Charset);
  }

  public int getEMMCLifetimeA() {
    return sys.emmcLifetimeA();
  }

  public int getEMMCLifetimeB() {
    return sys.emmcLifetimeB();
  }

  public int getEMMCPreEOL() {
    return sys.emmcPreEol();
  }

  public Vector3 getIMUAccelRaw() {
    return sys.imuAccelRaw();
  }

  public Vector3 getIMUGyroRates() {
    return sys.imuGyroRates();
  }

  public Vector3 getIMUGyroEulerFlat() {
    return sys.imuGyroEulerFlat();
  }

  public Vector3 getIMUGyroEulerLandscape() {
    return sys.imuGyroEulerLandscape();
  }

  public Vector3 getIMUGyroEulerPortrait() {
    return sys.imuGyroEulerPortrait();
  }

  public Rotation3d getIMUGyroRotation3d() {
    return new Rotation3d(
        new Quaternion(
            sys.imuGyroQuaternion().w(),
            sys.imuGyroQuaternion().x(),
            sys.imuGyroQuaternion().y(),
            sys.imuGyroQuaternion().z()));
  }

  public Rotation2d getIMUGyroYawFlat() {
    return new Rotation2d(sys.imuGyroYawFlat());
  }

  public Rotation2d getIMUGyroYawLandscape() {
    return new Rotation2d(sys.imuGyroYawLandscape());
  }

  public Rotation2d getIMUGyroYawPortrait() {
    return new Rotation2d(sys.imuGyroYawPortrait());
  }

  public long getAlertsGeneration() {
    return inputs.alertsGeneration();
  }

  public int getAlertsBufferSize() {
    return inputs.alertsBufferSize();
  }

  public ByteBuffer getAlertBuffer() {
    int version = inputs.alertsBufferVersion();
    if (version == 0) {
      return null;
    }
    if (alertBuffer == null || version != lastAlertBufferVersion) {
      alertBuffer = ConduitJni.getAlertBuffer();
      if (alertBuffer != null) {
        alertBuffer.order(ByteOrder.LITTLE_ENDIAN);
      }
      lastAlertBufferVersion = version;
    }
    return alertBuffer;
  }

  public boolean startConsoleCapture() {
    consoleBuffer = null;
    lastConsoleBufferVersion = 0;
    return ConduitJni.startConsoleCapture();
  }

  public void stopConsoleCapture() {
    ConduitJni.stopConsoleCapture();
    consoleBuffer = null;
    lastConsoleBufferVersion = 0;
  }

  public long captureConsole() {
    return ConduitJni.captureConsole();
  }

  public ByteBuffer getConsoleBuffer(int version) {
    if (version <= 0) {
      return null;
    }
    if (consoleBuffer == null || version != lastConsoleBufferVersion) {
      consoleBuffer = ConduitJni.getConsoleBuffer();
      lastConsoleBufferVersion = version;
    }
    return consoleBuffer;
  }

  private static int availableToCount(long available) {
    // Top bit has to be set
    if (available < 0) {
      return 64;
    }

    int count = 0;

    // Top bit not set, we will eventually get a 0 bit
    while ((available & 0x1) != 0) {
      count++;
      available >>= 1;
    }
    return count;
  }
}
