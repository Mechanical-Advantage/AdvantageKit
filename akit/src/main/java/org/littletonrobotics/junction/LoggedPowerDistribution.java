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
    ConduitApi conduit = ConduitApi.getInstance();
    table.put("Temperature", conduit.getPDPTemperature());
    table.put("Voltage", conduit.getPDPVoltage());
    double[] currents = new double[24];
    for (int i = 0; i < 24; i++) {
      currents[i] = conduit.getPDPChannelCurrent(i);
    }
    table.put("ChannelCurrent", currents);
    table.put("TotalCurrent", conduit.getPDPTotalCurrent());
    table.put("TotalPower", conduit.getPDPTotalPower());
    table.put("TotalEnergy", conduit.getPDPTotalEnergy());

    table.put("ChannelCount", conduit.getPDPChannelCount());
    table.put("Faults", conduit.getPDPFaults());
    table.put("StickyFaults", conduit.getPDPStickyFaults());
  }
}
