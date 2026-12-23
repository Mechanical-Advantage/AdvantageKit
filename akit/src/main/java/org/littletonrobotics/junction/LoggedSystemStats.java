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
    if (table.getMetadata("BatteryVoltage") == null) {
      initMetadata(table);
    }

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
    table.put("CPU/Temperature", conduit.getCPUTempCelcius(), "celsius");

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
        if (ntClientTable.getMetadata("Connected") == null) {
          ntClientTable.setMetadata(
              "Connected", "detail", "Whether this NetworkTables client is currently connected.");
          ntClientTable.setMetadata(
              "IPAddress", "detail", "IP address of this NetworkTables client.");
          ntClientTable.setMetadata(
              "RemotePort", "detail", "TCP port number of this NetworkTables client.");
          ntClientTable.setMetadata(
              "ProtocolVersion", "detail", "NetworkTables protocol version used by this client.");
        }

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

  private static void initMetadata(LogTable table) {
    table.setMetadata("BatteryVoltage", "detail", "Main input voltage measured by Systemcore.");
    table.setMetadata(
        "3v3Current", "detail", "Current drawn from Systemcore's regulated 3.3 V user rail.");
    table.setMetadata(
        "SystemActive",
        "detail",
        "Whether Systemcore's hardware outputs are enabled (robot enabled, not e-stopped, not browned out, watchdog active).");
    table.setMetadata("TeamNumber", "detail", "Configured FIRST team number on Systemcore.");
    table.setMetadata(
        "SerialNumber", "detail", "Hardware serial number of Systemcore (empty in simulation).");
    table.setMetadata(
        "RuntimeType", "detail", "HAL runtime environment (\"Systemcore\" or \"Simulation\").");
    table.setMetadata(
        "CommsDisableCount",
        "detail",
        "Cumulative number of times outputs were disabled due to Driver Station communication loss.");
    table.setMetadata("EpochTime", "detail", "Wall-clock Unix timestamp reported by Systemcore.");
    table.setMetadata(
        "EpochTimeValid",
        "detail",
        "Whether EpochTime is synchronized to a valid date/time (used by WPILOGWriter for log filenames).");

    table.setMetadata(
        "Faults/Brownout",
        "detail",
        "Whether input voltage is currently below Systemcore's brownout threshold.");
    table.setMetadata(
        "Faults/CANBusDown",
        "detail",
        "Whether one or more CAN bus interfaces are currently down.");
    table.setMetadata(
        "Faults/CANBusUnavail", "detail", "Whether a CAN bus interface is currently unavailable.");
    table.setMetadata(
        "Faults/Display",
        "detail",
        "Whether Systemcore's onboard status display is not responding.");
    table.setMetadata(
        "Faults/IMU", "detail", "Whether a fault is active when reading Systemcore's onboard IMU.");
    table.setMetadata(
        "Faults/IO", "detail", "Whether a short is detected on Systemcore's Smart IO or I2C pins.");
    table.setMetadata(
        "Faults/RSL", "detail", "Whether a fault is active driving the Robot Signal Light output.");
    table.setMetadata(
        "Faults/USB",
        "detail",
        "Whether a fault is active on Systemcore's USB controller or port power (e.g., overcurrent).");
    table.setMetadata(
        "Faults/Undervoltage",
        "detail",
        "Whether the Systemcore SoC is currently experiencing undervoltage.");
    table.setMetadata(
        "Faults/UndervoltageSticky",
        "detail",
        "Whether the Systemcore SoC has experienced undervoltage at any point since boot.");
    table.setMetadata(
        "Faults/eMMC",
        "detail",
        "Whether a fault is reported by Systemcore's internal eMMC flash storage.");

    table.setMetadata(
        "FaultCounts/Brownout",
        "detail",
        "Cumulative count of brownout faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/CANBusDown",
        "detail",
        "Cumulative count of CAN bus down faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/CANBusUnavail",
        "detail",
        "Cumulative count of CAN bus unavailable faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/Display",
        "detail",
        "Cumulative count of onboard status display non-responsive faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/IMU",
        "detail",
        "Cumulative count of onboard IMU faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/IO",
        "detail",
        "Cumulative count of Smart IO or I2C short faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/RSL",
        "detail",
        "Cumulative count of Robot Signal Light faults since Systemcore boot.");
    table.setMetadata(
        "FaultCounts/USB",
        "detail",
        "Cumulative count of USB controller/power faults since Systemcore boot.");

    initNetworkMetadata(table.getSubtable("Network/Ethernet"));
    initNetworkMetadata(table.getSubtable("Network/WiFi"));
    initNetworkMetadata(table.getSubtable("Network/USBTether"));
    for (int bus = 0; bus < ConduitApi.NUM_CAN_BUSES; bus++) {
      LogTable canTable = table.getSubtable("Network/CAN" + bus);
      initNetworkMetadata(canTable);
      initCANMetadata(canTable);
    }

    table.setMetadata(
        "CPU/Utilization", "detail", "Overall Systemcore CPU utilization across all cores.");
    table.setMetadata("CPU/Temperature", "detail", "Systemcore processor temperature.");

    table.setMetadata("Memory/Usage", "detail", "Systemcore RAM currently in use.");
    table.setMetadata("Memory/Total", "detail", "Total available RAM on Systemcore.");
    table.setMetadata(
        "Memory/Utilization", "detail", "Percentage of total Systemcore RAM currently in use.");

    table.setMetadata("Storage/Usage", "detail", "Internal Systemcore storage currently used.");
    table.setMetadata("Storage/Total", "detail", "Total internal Systemcore storage capacity.");
    table.setMetadata(
        "Storage/Utilization",
        "detail",
        "Percentage of internal Systemcore storage currently used.");
    table.setMetadata(
        "Storage/eMMC/Status",
        "detail",
        "Overall eMMC flash health status reported by Systemcore (e.g., \"good\").");
    table.setMetadata(
        "Storage/eMMC/WearTypeA",
        "detail",
        "Estimated write endurance used for the eMMC type A (boot/SLC) area (JEDEC 10% bands).");
    table.setMetadata(
        "Storage/eMMC/WearTypeB",
        "detail",
        "Estimated write endurance used for the eMMC type B (main storage) area (JEDEC 10% bands).");
    table.setMetadata(
        "Storage/eMMC/SpareBlockHealth",
        "detail",
        "Reserved eMMC spare-block health (\"Normal\" <80% used, \"Warning\" 80%, \"Urgent\" 90%).");

    table.setMetadata("Versions/OS/Version", "detail", "Systemcore OS image version string.");
    table.setMetadata("Versions/OS/Hash", "detail", "Git/build hash of the Systemcore OS image.");
    table.setMetadata("Versions/OS/Slot", "detail", "Active A/B boot slot on Systemcore.");
    table.setMetadata(
        "Versions/WPILib", "detail", "WPILib version compiled into the robot program.");
    table.setMetadata(
        "Versions/AdvantageKit", "detail", "AdvantageKit version compiled into the robot program.");

    initAccelMetadata(table.getSubtable("IMU/AccelRaw"));
    initGyroRatesMetadata(table.getSubtable("IMU/GyroRates"));
    initGyroEulerMetadata(table.getSubtable("IMU/GyroEuler/Flat"), "Flat");
    initGyroEulerMetadata(table.getSubtable("IMU/GyroEuler/Landscape"), "Landscape");
    initGyroEulerMetadata(table.getSubtable("IMU/GyroEuler/Portrait"), "Portrait");
    table.setMetadata(
        "IMU/Gyro3d",
        "detail",
        "Full 3D orientation (Rotation3d) from Systemcore's onboard IMU (diagnostics only).");
    table.setMetadata(
        "IMU/GyroYaw/Flat",
        "detail",
        "Single-axis yaw heading (Rotation2d) from Systemcore's onboard IMU assuming Flat mounting (diagnostics only).");
    table.setMetadata(
        "IMU/GyroYaw/Landscape",
        "detail",
        "Single-axis yaw heading (Rotation2d) from Systemcore's onboard IMU assuming Landscape mounting (diagnostics only).");
    table.setMetadata(
        "IMU/GyroYaw/Portrait",
        "detail",
        "Single-axis yaw heading (Rotation2d) from Systemcore's onboard IMU assuming Portrait mounting (diagnostics only).");
  }

  private static void initNetworkMetadata(LogTable table) {
    LogTable rx = table.getSubtable("RX");
    rx.setMetadata("Bandwidth", "detail", "Current receive throughput on this interface.");
    rx.setMetadata("Kilobytes", "detail", "Cumulative data received on this interface since boot.");
    rx.setMetadata(
        "Packets", "detail", "Cumulative packets/frames received on this interface since boot.");
    rx.setMetadata("Errors", "detail", "Cumulative receive errors on this interface since boot.");
    rx.setMetadata(
        "Dropped",
        "detail",
        "Cumulative received packets/frames dropped due to full buffers or driver congestion.");

    LogTable tx = table.getSubtable("TX");
    tx.setMetadata("Bandwidth", "detail", "Current transmit throughput on this interface.");
    tx.setMetadata(
        "Kilobytes", "detail", "Cumulative data transmitted on this interface since boot.");
    tx.setMetadata(
        "Packets", "detail", "Cumulative packets/frames transmitted on this interface since boot.");
    tx.setMetadata("Errors", "detail", "Cumulative transmit errors on this interface since boot.");
    tx.setMetadata(
        "Dropped",
        "detail",
        "Cumulative transmitted packets/frames dropped due to full buffers or driver congestion.");
  }

  private static void initCANMetadata(LogTable table) {
    table.setMetadata("Utilization", "detail", "Estimated CAN bus load.");
    table.setMetadata(
        "Framerate", "detail", "Current CAN frame rate on this bus (frames per second).");
    table.setMetadata("MaxBandwidth", "detail", "Configured maximum bitrate of this CAN bus.");
    table.setMetadata(
        "FD",
        "detail",
        "Whether this CAN bus is operating in CAN FD mode (true) or standard CAN 2.0 (false).");
    table.setMetadata(
        "Available", "detail", "Whether this CAN hardware interface is available to the system.");
    table.setMetadata(
        "InterfaceUp",
        "detail",
        "Whether this CAN interface is currently up and active (false if bus-off or brought down).");
    table.setMetadata(
        "Mode",
        "detail",
        "Configured CAN bus mode (\"Classic\", \"FD_5M\", \"Other\", or \"Unknown\").");
    table.setMetadata(
        "Owner",
        "detail",
        "Name of the device or vendor library currently owning this CAN bus (empty if unowned).");
  }

  private static void initAccelMetadata(LogTable table) {
    for (String axis : new String[] {"X", "Y", "Z"}) {
      table.setMetadata(
          axis,
          "detail",
          "Raw "
              + axis
              + "-axis linear acceleration from Systemcore's onboard accelerometer (diagnostics only; use an IO layer for replay).");
    }
  }

  private static void initGyroRatesMetadata(LogTable table) {
    for (String axis : new String[] {"X", "Y", "Z"}) {
      table.setMetadata(
          axis,
          "detail",
          "Angular velocity around the "
              + axis
              + " axis from Systemcore's onboard gyroscope (diagnostics only).");
    }
  }

  private static void initGyroEulerMetadata(LogTable table, String orientation) {
    for (String axis : new String[] {"X", "Y", "Z"}) {
      table.setMetadata(
          axis,
          "detail",
          axis
              + "-axis Euler angle from Systemcore's onboard IMU assuming "
              + orientation
              + " mounting (diagnostics only).");
    }
  }
}
