// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.littletonrobotics.conduit.ConduitApi;
import org.littletonrobotics.conduit.schema.CANInfo;
import org.littletonrobotics.conduit.schema.NetworkDirStatus;
import org.littletonrobotics.conduit.schema.NetworkStatus;
import org.littletonrobotics.conduit.schema.Vector3;
import org.wpilib.hardware.bus.CANBusMode;
import org.wpilib.hardware.hal.HALUtil;
import org.wpilib.networktables.ConnectionInfo;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.system.WPILibVersion;

/** Manages logging general system data. */
class LoggedSystemStats {
  private static Set<String> lastNTRemoteIds = new HashSet<>();
  private static ByteBuffer ntIntBuffer = ByteBuffer.allocate(4);
  private static final AtomicBoolean ntClientsDirty = new AtomicBoolean(true);
  private static boolean ntConnectionListenerAdded = false;

  private LoggedSystemStats() {}

  public static void saveToLog(LogTable table) {
    // Update inputs from conduit
    ConduitApi conduit = ConduitApi.getInstance();

    table.put("BatteryVoltage", conduit.getBatteryVoltage(), "volts");
    table.put("SystemActive", conduit.getSystemActive());
    table.put("TeamNumber", conduit.getTeamNumber());
    table.put("SerialNumber", conduit.getSerialNumber());
    table.put("RuntimeType", formatRuntimeType(conduit.getRuntimeType()));
    table.put("CommsDisableCount", conduit.getCommsDisableCount());
    table.put("EpochTime", (double) (conduit.getEpochTime() / 1000), "microseconds");
    table.put("EpochTimeValid", conduit.getEpochTimeValid());

    table.put("Faults/Brownout", conduit.getFaultBrownout());
    table.put("Faults/CANBusDown", conduit.getFaultCanbusDown());
    table.put("Faults/CANBusUnavail", conduit.getFaultCanbusUnavail());
    table.put("Faults/Display", conduit.getFaultDisplay());
    table.put("Faults/IMU", conduit.getFaultIMU());
    table.put("Faults/IO", conduit.getFaultIO());
    table.put("Faults/RSL", conduit.getFaultRSL());
    table.put("Faults/USB", conduit.getFaultUSB());
    table.put("Faults/Undervoltage", conduit.getFaultUndervoltage());
    table.put("Faults/UndervoltageSticky", conduit.getFaultUndervoltageSticky());
    table.put("Faults/eMMC", conduit.getFaultEMMC());

    table.put("FaultCounts/Brownout", conduit.getFaultCountBrownout());
    table.put("FaultCounts/CANBusDown", conduit.getFaultCountCanbusDown());
    table.put("FaultCounts/CANBusUnavail", conduit.getFaultCountCanbusUnavail());
    table.put("FaultCounts/Display", conduit.getFaultCountDisplay());
    table.put("FaultCounts/IMU", conduit.getFaultCountIMU());
    table.put("FaultCounts/IO", conduit.getFaultCountIO());
    table.put("FaultCounts/RSL", conduit.getFaultCountRSL());
    table.put("FaultCounts/USB", conduit.getFaultCountUSB());

    logNetworkStatus(table.getSubtable("Network/Ethernet"), conduit.getNetworkEthernet());
    logNetworkStatus(table.getSubtable("Network/WiFi"), conduit.getNetworkWiFi());
    logNetworkStatus(table.getSubtable("Network/USBTether"), conduit.getNetworkUSBTether());
    for (int bus = 0; bus < ConduitApi.NUM_CAN_BUSES; bus++) {
      logNetworkStatus(table.getSubtable("Network/CAN" + bus), conduit.getNetworkCAN(bus));
      logCANInfo(
          table.getSubtable("Network/CAN" + bus),
          conduit.getNetworkCANInfo(bus),
          conduit.getNetworkCANOwner(bus));
    }

    table.put("CPU/Utilization", conduit.getCPUPercent(), "percent");
    table.put("CPU/Temperature", conduit.getCPUTempCelcius(), "celcius");

    table.put("Memory/Usage", conduit.getMemoryUsageBytes() * 1.0e-6, "megabytes");
    table.put("Memory/Total", conduit.getMemoryTotalBytes() * 1.0e-6, "megabytes");
    table.put("Memory/Utilization", conduit.getMemoryPercent(), "percent");

    table.put("Storage/Usage", conduit.getStorageUsageBytes() * 1.0e-6, "megabytes");
    table.put("Storage/Total", conduit.getStorageTotalBytes() * 1.0e-6, "megabytes");
    table.put("Storage/Utilization", conduit.getStoragePercent(), "percent");
    table.put("Storage/eMMC/Status", conduit.getEMMCStatus());
    table.put("Storage/eMMC/WearTypeA", formatEMMCWear(conduit.getEMMCLifetimeA()));
    table.put("Storage/eMMC/WearTypeB", formatEMMCWear(conduit.getEMMCLifetimeB()));
    table.put("Storage/eMMC/SpareBlockHealth", formatEMMCSpareBlockHealth(conduit.getEMMCPreEOL()));

    table.put("3v3Current", conduit.getCurrent3V3(), "amps");
    table.put("Versions/OS/Hash", conduit.getOSHash());
    table.put("Versions/OS/Slot", conduit.getOSSlot());
    table.put("Versions/OS/Version", conduit.getOSVersion());
    table.put("Versions/WPILib", WPILibVersion.Version);
    table.put("Versions/AdvantageKit", AdvantageKitVersion.version);

    logVector3(table.getSubtable("IMU/AccelRaw"), conduit.getIMUAccelRaw(), "mps2");
    logVector3(table.getSubtable("IMU/GyroRates"), conduit.getIMUGyroRates(), "radians per second");
    logVector3(table.getSubtable("IMU/GyroEuler/Flat"), conduit.getIMUGyroEulerFlat(), "radians");
    logVector3(
        table.getSubtable("IMU/GyroEuler/Landscape"),
        conduit.getIMUGyroEulerLandscape(),
        "radians");
    logVector3(
        table.getSubtable("IMU/GyroEuler/Portrait"), conduit.getIMUGyroEulerPortrait(), "radians");
    table.put("IMU/Gyro3d", conduit.getIMUGyroRotation3d());
    table.put("IMU/GyroYaw/Flat", conduit.getIMUGyroYawFlat());
    table.put("IMU/GyroYaw/Landscape", conduit.getIMUGyroYawLandscape());
    table.put("IMU/GyroYaw/Portrait", conduit.getIMUGyroYawPortrait());

    // Log NT client list when connections change
    if (!ntConnectionListenerAdded) {
      NetworkTableInstance.getDefault()
          .addConnectionListener(true, event -> ntClientsDirty.set(true));
      ntConnectionListenerAdded = true;
    }
    if (ntClientsDirty.getAndSet(false)) {
      final var ntClientsTable = table.getSubtable("NTClients");
      ConnectionInfo[] ntConnections = NetworkTableInstance.getDefault().getConnections();
      Set<String> ntRemoteIds = new HashSet<>();

      for (int i = 0; i < ntConnections.length; i++) {
        lastNTRemoteIds.remove(ntConnections[i].remoteId);
        ntRemoteIds.add(ntConnections[i].remoteId);
        final var ntClientTable = ntClientsTable.getSubtable(ntConnections[i].remoteId);

        ntClientTable.put("Connected", true);
        ntClientTable.put("IPAddress", ntConnections[i].remoteIp);
        ntClientTable.put("RemotePort", ntConnections[i].remotePort);
        ntIntBuffer.rewind();
        ntClientTable.put(
            "ProtocolVersion", ntIntBuffer.putInt(ntConnections[i].protocolVersion).array());
      }

      for (var remoteId : lastNTRemoteIds) {
        ntClientsTable.put(remoteId + "/Connected", false);
      }
      lastNTRemoteIds = ntRemoteIds;
    }
  }

  private static void logNetworkStatus(LogTable table, NetworkStatus status) {
    logNetworkDirectionStatus(table.getSubtable("RX"), status.rx());
    logNetworkDirectionStatus(table.getSubtable("TX"), status.tx());
  }

  private static void logNetworkDirectionStatus(LogTable table, NetworkDirStatus status) {
    table.put("Bandwidth", status.bandwidthKbps() * 1.0e-3, "megabits per second");
    table.put("Kilobytes", status.bytes() / 1024.0, "kilobytes");
    table.put("Dropped", status.dropped());
    table.put("Errors", status.errors());
    table.put("Packets", status.packets());
  }

  private static void logCANInfo(LogTable table, CANInfo info, String owner) {
    table.put("MaxBandwidth", info.maxBandwidthMbps(), "megabits per second");
    table.put("FD", info.isFd());
    table.put("Available", info.isAvailable());
    table.put("InterfaceUp", info.isUp());
    table.put("Utilization", info.utilizationPercent(), "percent");
    table.put("Framerate", info.fps());
    table.put("Mode", formatCANBusMode(info.mode()));
    table.put("Owner", owner);
  }

  private static String formatRuntimeType(int runtimeType) {
    return switch (runtimeType) {
      case HALUtil.RUNTIME_SYSTEMCORE -> "Systemcore";
      case HALUtil.RUNTIME_SIMULATION -> "Simulation";
      default -> "Unknown";
    };
  }

  private static String formatCANBusMode(int mode) {
    return switch (CANBusMode.fromValue(mode)) {
      case CLASSIC -> "Classic";
      case FD_5M -> "FD_5M";
      case OTHER -> "Other";
      case UNKNOWN -> "Unknown";
    };
  }

  private static String formatEMMCWear(int lifetime) {
    if (lifetime >= 1 && lifetime <= 10) {
      return ((lifetime - 1) * 10) + "-" + (lifetime * 10) + "%";
    } else if (lifetime == 11) {
      return ">100%";
    }
    return "Unknown";
  }

  private static String formatEMMCSpareBlockHealth(int preEol) {
    return switch (preEol) {
      case 1 -> "Normal";
      case 2 -> "Warning";
      case 3 -> "Urgent";
      default -> "Unknown";
    };
  }

  private static void logVector3(LogTable table, Vector3 vector, String unit) {
    table.put("X", vector.x(), unit);
    table.put("Y", vector.y(), unit);
    table.put("Z", vector.z(), unit);
  }
}
