// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include "conduit/system_reader.h"

#include <wpi/hal/CAN.h>
#include <wpi/hal/DriverStation.h>
#include <wpi/hal/HAL.h>
#include <wpi/hal/IMU.h>
#include <wpi/hal/IMUTypes.h>
#include <wpi/hal/Ports.h>
#include <wpi/hal/Power.h>
#include <wpi/hal/PowerDistribution.h>
#include <wpi/hal/SystemServer.h>
#include <wpi/util/timestamp.h>

#include <chrono>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <mutex>
#include <wpi/nt/NetworkTableInstance.hpp>
#include <wpi/util/StackTrace.hpp>

using namespace std::chrono_literals;

void SystemReader::start() {
	const auto system_server_handle = HAL_GetSystemServerHandle();
	if (system_server_handle == 0) {
		has_system_server_ = false;
		return;
	}
	has_system_server_ = true;

	const auto inst = wpi::nt::NetworkTableInstance { system_server_handle };
	const auto sys_table = inst.GetTable("sys");
	const auto diagnostics_table = inst.GetTable("diagnostics");
	const auto canbus_table = inst.GetTable("canbus");

	ds_ip_sub = sys_table->GetIntegerTopic("dsip").Subscribe(0);

	const auto faults_table = sys_table->GetSubTable("faults");
	faults_data_sub = faults_table->GetStructTopic < IOFaults
			> ("data").Subscribe( { });
	fault_canbus_down_sub =
			faults_table->GetIntegerTopic("canbus_down").Subscribe(0);
	fault_canbus_unavail_sub =
			faults_table->GetIntegerTopic("canbus_unavail").Subscribe(0);
	fault_emmc_sub = faults_table->GetIntegerTopic("emmcstate").Subscribe(0);
	fault_undervoltage_sub = sys_table->GetIntegerTopic("undervolt").Subscribe(
			0);
	fault_undervoltage_sticky_sub =
			sys_table->GetIntegerTopic("undervolt_seen").Subscribe(0);

	const auto fault_counts_table = sys_table->GetSubTable("faultcounts");
	fault_count_canbus_down_sub = fault_counts_table->GetIntegerTopic(
			"canbus_down").Subscribe(0);
	fault_count_canbus_unavail_sub = fault_counts_table->GetIntegerTopic(
			"canbus_unavail").Subscribe(0);

	const auto network_default = std::vector<double>(10, 0.0);
	network_ethernet_sub =
			diagnostics_table->GetDoubleArrayTopic("eth0").Subscribe(
					network_default);
	network_wifi_sub =
			diagnostics_table->GetDoubleArrayTopic("wlan0").Subscribe(
					network_default);
	network_usb0_sub = diagnostics_table->GetDoubleArrayTopic("usb0").Subscribe(
			network_default);
	network_usb1_sub = diagnostics_table->GetDoubleArrayTopic("usb1").Subscribe(
			network_default);
	for (int i = 0; i < NUM_CAN_BUSES; i++) {
		network_can_subs[i] = diagnostics_table->GetDoubleArrayTopic(
				"can_s" + std::to_string(i)).Subscribe(network_default);
		network_can_owner_subs[i] = canbus_table->GetSubTable(
				"s" + std::to_string(i))->GetStringTopic("owner").Subscribe("");
	}
	network_can_info_sub = diagnostics_table->GetStructArrayTopic
			< CanBusInfoEntry > ("canbusinfo").Subscribe( { });
	network_can_util_sub =
			diagnostics_table->GetDoubleArrayTopic("canbusutil").Subscribe(
					std::vector<double>(NUM_CAN_BUSES, 0.0));
	network_can_fps_sub =
			diagnostics_table->GetDoubleArrayTopic("canbusfps").Subscribe(
					std::vector<double>(NUM_CAN_BUSES, 0.0));

	os_hash_sub = sys_table->GetStringTopic("oshash").Subscribe("");
	os_slot_sub = sys_table->GetStringTopic("osslot").Subscribe("");
	os_version_sub = sys_table->GetStringTopic("osver").Subscribe("");

	memory_usage_bytes_sub = sys_table->GetIntegerTopic("ram").Subscribe(0);
	memory_total_bytes_sub = sys_table->GetIntegerTopic("ramtotal").Subscribe(
			0);
	memory_percent_sub = sys_table->GetDoubleTopic("ramutil").Subscribe(0);

	storage_usage_bytes_sub = sys_table->GetIntegerTopic("storage").Subscribe(
			0);
	storage_total_bytes_sub =
			sys_table->GetIntegerTopic("storagetotal").Subscribe(0);
	storage_percent_sub = sys_table->GetDoubleTopic("storageutil").Subscribe(0);

	const auto emmc_table = sys_table->GetSubTable("emmc");
	emmc_status_sub = emmc_table->GetStringTopic("status").Subscribe("");
	emmc_lifetime_a_sub = emmc_table->GetIntegerTopic("lifetime_a").Subscribe(
			0);
	emmc_lifetime_b_sub = emmc_table->GetIntegerTopic("lifetime_b").Subscribe(
			0);
	emmc_pre_eol_sub = emmc_table->GetIntegerTopic("pre_eol").Subscribe(0);
}

void SystemReader::update_network_status(
		org::littletonrobotics::conduit::schema::NetworkStatus &status,
		const std::vector<double> &values) {
	if (values.size() < 10) {
		return;
	}
	status.mutable_rx().mutate_bytes(values[0]);
	status.mutable_tx().mutate_bytes(values[1]);
	status.mutable_rx().mutate_packets(values[2]);
	status.mutable_tx().mutate_packets(values[3]);
	status.mutable_rx().mutate_errors(values[4]);
	status.mutable_tx().mutate_errors(values[5]);
	status.mutable_rx().mutate_dropped(values[6]);
	status.mutable_tx().mutate_dropped(values[7]);
	status.mutable_rx().mutate_bandwidth_kbps(values[8]);
	status.mutable_tx().mutate_bandwidth_kbps(values[9]);
}

void SystemReader::read(schema::SystemData *system_buf) {
	std::int32_t status;
	int64_t timestamp;

	system_buf->mutate_battery_voltage(HAL_GetVinVoltage(&status));
	system_buf->mutate_system_active(HAL_GetSystemActive(&status));
	system_buf->mutate_team_number(HAL_GetTeamNumber());
	system_buf->mutate_epoch_time(WPI_GetSystemTime());
	system_buf->mutate_epoch_time_valid(HAL_GetSystemTimeValid(&status));

	WPI_String serial_number;
	HAL_GetSerialNumber(&serial_number);
	std::memset(system_buf->mutable_serial_number()->Data(), 0,
			system_buf->serial_number()->size());
	if (serial_number.str != nullptr) {
		std::memcpy(system_buf->mutable_serial_number()->Data(),
				serial_number.str,
				std::min < size_t
						> (system_buf->serial_number()->size() - 1, serial_number.len));
	}
	WPI_FreeString(&serial_number);

	system_buf->mutate_runtime_type(static_cast<int32_t>(HAL_GetRuntimeType()));
	system_buf->mutate_comms_disable_count(HAL_GetCommsDisableCount(&status));
	system_buf->mutate_fault_brownout(HAL_GetBrownedOut(&status));
	system_buf->mutate_fault_count_brownout(HAL_GetBrownoutCount(&status));

	for (size_t i = 0; i < NUM_CAN_BUSES; i++) {
		auto &can_info_buf = system_buf->mutable_network_can_info()->data()[i];
		can_info_buf.mutate_mode(
				static_cast<int32_t>(HAL_CAN_GetBusMode(static_cast<int32_t>(i),
						&status)));
	}

	system_buf->mutate_cpu_percent(HAL_GetCPUUtilization(&status));
	system_buf->mutate_cpu_temp(HAL_GetCPUTemp(&status));
	system_buf->mutate_current_3v3(HAL_GetUserCurrent3V3(&status));

	if (has_system_server_) {
		system_buf->mutate_ds_ip_address(
				static_cast<uint32_t>(ds_ip_sub.Get()));

		const auto faults_data = faults_data_sub.Get();
		system_buf->mutate_fault_canbus_down(fault_canbus_down_sub.Get() != 0);
		system_buf->mutate_fault_canbus_unavail(
				fault_canbus_unavail_sub.Get() != 0);
		system_buf->mutate_fault_display(faults_data.display);
		system_buf->mutate_fault_imu(faults_data.imu);
		system_buf->mutate_fault_io(faults_data.io);
		system_buf->mutate_fault_rsl(faults_data.rsl);
		system_buf->mutate_fault_usb(faults_data.usb);
		system_buf->mutate_fault_undervoltage(
				fault_undervoltage_sub.Get() != 0);
		system_buf->mutate_fault_undervoltage_sticky(
				fault_undervoltage_sticky_sub.Get() != 0);
		system_buf->mutate_fault_emmc(fault_emmc_sub.Get() != 0);

		system_buf->mutate_fault_count_canbus_down(
				fault_count_canbus_down_sub.Get());
		system_buf->mutate_fault_count_canbus_unavail(
				fault_count_canbus_unavail_sub.Get());
		system_buf->mutate_fault_count_display(faults_data.displayCount);
		system_buf->mutate_fault_count_imu(faults_data.imuCount);
		system_buf->mutate_fault_count_io(faults_data.ioCount);
		system_buf->mutate_fault_count_rsl(faults_data.rslCount);
		system_buf->mutate_fault_count_usb(faults_data.usbCount);

		update_network_status(system_buf->mutable_network_ethernet(),
				network_ethernet_sub.Get());
		update_network_status(system_buf->mutable_network_wifi(),
				network_wifi_sub.Get());
		auto usb0_status = network_usb0_sub.Get();
		auto usb1_status = network_usb1_sub.Get();
		auto usb_status = std::vector<double>(10, 0.0);
		for (size_t i = 0; i < std::min(usb0_status.size(), usb1_status.size());
				i++) {
			usb_status[i] = usb0_status[i] + usb1_status[i];
		}
		update_network_status(system_buf->mutable_network_usb_tether(),
				usb_status);
		for (int i = 0; i < NUM_CAN_BUSES; i++) {
			update_network_status(system_buf->mutable_network_can()->data()[i],
					network_can_subs[i].Get());
		}
		auto can_info = network_can_info_sub.Get();
		auto can_util = network_can_util_sub.Get();
		auto can_fps = network_can_fps_sub.Get();
		for (size_t i = 0; i < NUM_CAN_BUSES; i++) {
			auto &can_info_buf =
					system_buf->mutable_network_can_info()->data()[i];
			if (i < can_info.size()) {
				const auto &entry = can_info[i];
				can_info_buf.mutate_max_bandwidth_mbps(
						entry.fd ? entry.dataMbps : entry.nominalMbps);
				can_info_buf.mutate_is_fd(entry.fd);
				can_info_buf.mutate_is_available(entry.avail);
				can_info_buf.mutate_is_up(entry.up);
			} else {
				can_info_buf.mutate_max_bandwidth_mbps(0.0);
				can_info_buf.mutate_is_fd(false);
				can_info_buf.mutate_is_available(false);
				can_info_buf.mutate_is_up(false);
			}
			if (i < can_util.size()) {
				can_info_buf.mutate_utilization_percent(can_util[i]);
			} else {
				can_info_buf.mutate_utilization_percent(0.0);
			}
			if (i < can_fps.size()) {
				can_info_buf.mutate_fps(can_fps[i]);
			} else {
				can_info_buf.mutate_fps(0.0);
			}
			auto can_owner = network_can_owner_subs[i].Get();
			std::memset(can_info_buf.mutable_owner()->Data(), 0,
					can_info_buf.owner()->size());
			std::memcpy(can_info_buf.mutable_owner()->Data(), can_owner.data(),
					std::min < size_t
							> (can_info_buf.owner()->size() - 1, can_owner.size()));
		}

		auto os_hash = os_hash_sub.Get();
		std::memset(system_buf->mutable_os_hash()->Data(), 0,
				system_buf->os_hash()->size());
		std::memcpy(system_buf->mutable_os_hash()->Data(), os_hash.data(),
				std::min < size_t
						> (system_buf->os_hash()->size() - 1, os_hash.size()));

		auto os_slot = os_slot_sub.Get();
		std::memset(system_buf->mutable_os_slot()->Data(), 0,
				system_buf->os_slot()->size());
		std::memcpy(system_buf->mutable_os_slot()->Data(), os_slot.data(),
				std::min < size_t
						> (system_buf->os_slot()->size() - 1, os_slot.size()));

		auto os_version = os_version_sub.Get();
		std::memset(system_buf->mutable_os_version()->Data(), 0,
				system_buf->os_version()->size());
		std::memcpy(system_buf->mutable_os_version()->Data(), os_version.data(),
				std::min < size_t
						> (system_buf->os_version()->size() - 1, os_version.size()));

		system_buf->mutate_memory_usage_bytes(memory_usage_bytes_sub.Get());
		system_buf->mutate_memory_total_bytes(memory_total_bytes_sub.Get());
		system_buf->mutate_memory_percent(memory_percent_sub.Get());

		system_buf->mutate_storage_usage_bytes(storage_usage_bytes_sub.Get());
		system_buf->mutate_storage_total_bytes(storage_total_bytes_sub.Get());
		system_buf->mutate_storage_percent(storage_percent_sub.Get());

		auto emmc_status = emmc_status_sub.Get();
		std::memset(system_buf->mutable_emmc_status()->Data(), 0,
				system_buf->emmc_status()->size());
		std::memcpy(system_buf->mutable_emmc_status()->Data(),
				emmc_status.data(),
				std::min < size_t
						> (system_buf->emmc_status()->size() - 1, emmc_status.size()));
		system_buf->mutate_emmc_lifetime_a(
				static_cast<int32_t>(emmc_lifetime_a_sub.Get()));
		system_buf->mutate_emmc_lifetime_b(
				static_cast<int32_t>(emmc_lifetime_b_sub.Get()));
		system_buf->mutate_emmc_pre_eol(
				static_cast<int32_t>(emmc_pre_eol_sub.Get()));
	}

	HAL_Acceleration3d accel;
	HAL_GetIMUAcceleration(&accel, &status);
	system_buf->mutable_imu_accel_raw().mutate_x(accel.x);
	system_buf->mutable_imu_accel_raw().mutate_y(accel.y);
	system_buf->mutable_imu_accel_raw().mutate_z(accel.z);

	HAL_GyroRate3d gyro_rates;
	HAL_GetIMUGyroRates(&gyro_rates, &status);
	system_buf->mutable_imu_gyro_rates().mutate_x(gyro_rates.x);
	system_buf->mutable_imu_gyro_rates().mutate_y(gyro_rates.y);
	system_buf->mutable_imu_gyro_rates().mutate_z(gyro_rates.z);

	HAL_EulerAngles3d euler_flat;
	HAL_GetIMUEulerAnglesFlat(&euler_flat, &status);
	system_buf->mutable_imu_gyro_euler_flat().mutate_x(euler_flat.x);
	system_buf->mutable_imu_gyro_euler_flat().mutate_y(euler_flat.y);
	system_buf->mutable_imu_gyro_euler_flat().mutate_z(euler_flat.z);

	HAL_EulerAngles3d euler_landscape;
	HAL_GetIMUEulerAnglesLandscape(&euler_landscape, &status);
	system_buf->mutable_imu_gyro_euler_landscape().mutate_x(euler_landscape.x);
	system_buf->mutable_imu_gyro_euler_landscape().mutate_y(euler_landscape.y);
	system_buf->mutable_imu_gyro_euler_landscape().mutate_z(euler_landscape.z);

	HAL_EulerAngles3d euler_portrait;
	HAL_GetIMUEulerAnglesPortrait(&euler_portrait, &status);
	system_buf->mutable_imu_gyro_euler_portrait().mutate_x(euler_portrait.x);
	system_buf->mutable_imu_gyro_euler_portrait().mutate_y(euler_portrait.y);
	system_buf->mutable_imu_gyro_euler_portrait().mutate_z(euler_portrait.z);

	HAL_Quaternion gyro_quaternion;
	HAL_GetIMUQuaternion(&gyro_quaternion, &status);
	system_buf->mutable_imu_gyro_quaternion().mutate_w(gyro_quaternion.w);
	system_buf->mutable_imu_gyro_quaternion().mutate_x(gyro_quaternion.x);
	system_buf->mutable_imu_gyro_quaternion().mutate_y(gyro_quaternion.y);
	system_buf->mutable_imu_gyro_quaternion().mutate_z(gyro_quaternion.z);

	system_buf->mutate_imu_gyro_yaw_flat(HAL_GetIMUYawFlat(&timestamp));
	system_buf->mutate_imu_gyro_yaw_landscape(
			HAL_GetIMUYawLandscape(&timestamp));
	system_buf->mutate_imu_gyro_yaw_portrait(HAL_GetIMUYawPortrait(&timestamp));
}
