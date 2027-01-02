// Copyright (c) 2021-2027 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#pragma once

#include <wpi/nt/DoubleArrayTopic.hpp>
#include <wpi/nt/DoubleTopic.hpp>
#include <wpi/nt/IntegerTopic.hpp>
#include <wpi/nt/StringTopic.hpp>
#include <wpi/nt/StructArrayTopic.hpp>
#include <wpi/nt/StructTopic.hpp>

#include "conduit/systemcore_structs.h"
#include "conduit_schema_generated.h"
using namespace org::littletonrobotics::conduit;

// Reads system stats data from the robot controller. The data is read
// synchronously as there are no periodic updates (unlike DS and PD data).
class SystemReader {
public:
	void start();
	void read(schema::SystemData *system_buf);

private:
	static constexpr int NUM_CAN_BUSES = 5;

	void update_network_status(
			org::littletonrobotics::conduit::schema::NetworkStatus &status,
			const std::vector<double> &values);

	bool has_system_server_ = false;

	wpi::nt::IntegerSubscriber ds_ip_sub;

	wpi::nt::StructSubscriber<IOFaults> faults_data_sub;
	wpi::nt::IntegerSubscriber fault_canbus_down_sub;
	wpi::nt::IntegerSubscriber fault_canbus_unavail_sub;
	wpi::nt::IntegerSubscriber fault_count_canbus_down_sub;
	wpi::nt::IntegerSubscriber fault_count_canbus_unavail_sub;
	wpi::nt::IntegerSubscriber fault_undervoltage_sub;
	wpi::nt::IntegerSubscriber fault_undervoltage_sticky_sub;
	wpi::nt::IntegerSubscriber fault_emmc_sub;

	wpi::nt::DoubleArraySubscriber network_ethernet_sub;
	wpi::nt::DoubleArraySubscriber network_wifi_sub;
	wpi::nt::DoubleArraySubscriber network_usb0_sub;
	wpi::nt::DoubleArraySubscriber network_usb1_sub;
	wpi::nt::DoubleArraySubscriber network_can_subs[NUM_CAN_BUSES];
	wpi::nt::StringSubscriber network_can_owner_subs[NUM_CAN_BUSES];
	wpi::nt::StructArraySubscriber<CanBusInfoEntry> network_can_info_sub;
	wpi::nt::DoubleArraySubscriber network_can_util_sub;
	wpi::nt::DoubleArraySubscriber network_can_fps_sub;

	wpi::nt::StringSubscriber os_hash_sub;
	wpi::nt::StringSubscriber os_slot_sub;
	wpi::nt::StringSubscriber os_version_sub;

	wpi::nt::IntegerSubscriber memory_usage_bytes_sub;
	wpi::nt::IntegerSubscriber memory_total_bytes_sub;
	wpi::nt::DoubleSubscriber memory_percent_sub;

	wpi::nt::IntegerSubscriber storage_usage_bytes_sub;
	wpi::nt::IntegerSubscriber storage_total_bytes_sub;
	wpi::nt::DoubleSubscriber storage_percent_sub;
	wpi::nt::StringSubscriber emmc_status_sub;
	wpi::nt::IntegerSubscriber emmc_lifetime_a_sub;
	wpi::nt::IntegerSubscriber emmc_lifetime_b_sub;
	wpi::nt::IntegerSubscriber emmc_pre_eol_sub;
};
