// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import org.littletonrobotics.conduit.ConduitApi;
import org.wpilib.hardware.power.PowerDistribution;

/** Manages logging power distribution data. */
class LoggedPowerDistribution {
  private static PowerDistribution powerDistribution = null;
  private static boolean configured = false;

  private LoggedPowerDistribution() {}

  static void setPowerDistribution(PowerDistribution powerDistribution) {
    LoggedPowerDistribution.powerDistribution = powerDistribution;
    configured = false;
  }

  static boolean isEnabled() {
    return powerDistribution != null;
  }

  static void start() {
    if (isEnabled() && !configured) {
      ConduitApi.getInstance().configurePowerDistribution(powerDistribution);
      configured = true;
    }
  }

  static void saveToLog(LogTable table) {
    if (table.getMetadata("Temperature") == null) {
      table.setMetadata(
          "Temperature", "detail", "Internal temperature of the power distribution board.");
      table.setMetadata(
          "Voltage", "detail", "Input bus voltage measured by the power distribution board.");
      table.setMetadata("ChannelCurrent", "unit", "amps");
      table.setMetadata(
          "ChannelCurrent", "detail", "Output current drawn on each power distribution channel.");
      table.setMetadata(
          "TotalCurrent", "detail", "Total combined output current across all channels.");
      table.setMetadata(
          "TotalPower",
          "detail",
          "Total instantaneous power delivered by the power distribution board.");
      table.setMetadata(
          "TotalEnergy",
          "detail",
          "Cumulative energy delivered by the power distribution board since reset.");
      table.setMetadata(
          "ChannelCount",
          "detail",
          "Number of output channels on the configured power distribution board.");
      table.setMetadata(
          "Faults",
          "detail",
          "Bitmask of currently active faults on the power distribution board.");
      table.setMetadata(
          "StickyFaults",
          "detail",
          "Bitmask of latched (sticky) faults on the power distribution board since last cleared.");
    }

    ConduitApi conduit = ConduitApi.getInstance();
    table.put("Temperature", conduit.getPDPTemperature(), "celsius");
    table.put("Voltage", conduit.getPDPVoltage(), "volts");
    double[] currents = new double[24];
    for (int i = 0; i < 24; i++) {
      currents[i] = conduit.getPDPChannelCurrent(i);
    }
    table.put("ChannelCurrent", currents);
    table.put("TotalCurrent", conduit.getPDPTotalCurrent(), "amps");
    table.put("TotalPower", conduit.getPDPTotalPower(), "watts");
    table.put("TotalEnergy", conduit.getPDPTotalEnergy(), "joules");

    table.put("ChannelCount", conduit.getPDPChannelCount());
    table.put("Faults", conduit.getPDPFaults());
    table.put("StickyFaults", conduit.getPDPStickyFaults());
  }
}
