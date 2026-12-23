// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#pragma once

#include <wpi/util/Alert.h>
#include <wpi/util/AlertReader.h>

#include <cstddef>
#include <cstdint>
#include <functional>
#include <map>
#include <set>
#include <string>
#include <string_view>
#include <vector>

#include "conduit_schema_generated.h"
using namespace org::littletonrobotics::conduit;

// Reads active alerts incrementally from the WPILib/mrclib alert backend via
// WPI_AlertReaderHandle, diffs against the previous cycle in native code, and
// serializes only changed groups into a reusable shared byte buffer.
//
// Shared Alert Buffer Binary Format (little-endian):
//   int32  num_groups               // Number of changed groups in this update
//   Group[num_groups]:
//     String      group_name        // Alert group name (e.g., "Alerts")
//     StringList  errors            // Active HIGH alerts (newest first, then text asc)
//     StringList  warnings          // Active MEDIUM alerts (newest first, then text asc)
//     StringList  infos             // Active LOW alerts (newest first, then text asc)
//
//   Where:
//     StringList := int32 count, String[count]
//     String     := int32 byte_len, uint8[byte_len] (UTF-8, not null-terminated)
class AlertReader {
public:
	AlertReader() = default;
	~AlertReader();

	AlertReader(const AlertReader&) = delete;
	AlertReader& operator=(const AlertReader&) = delete;

	void read(schema::CoreInputs *corein_view);

	void* get_buffer();
	size_t get_buffer_capacity() const;

private:
	static constexpr size_t kReaderCapacity = 256;

	struct ObservedAlert {
		std::string group;
		std::string text;
		int64_t active_start_time = 0;
		int32_t level = 0;
	};

	struct ActiveAlertRef {
		int64_t active_start_time;
		int32_t level;
		std::string_view text;
	};

	struct GroupState {
		std::vector<std::string> errors;
		std::vector<std::string> warnings;
		std::vector<std::string> infos;
	};

	WPI_AlertReaderHandle reader_ = nullptr;
	std::map<std::string, ObservedAlert, std::less<>> observed_alerts_;
	std::set<std::string, std::less<>> known_groups_;
	std::set<std::string, std::less<>> affected_groups_;
	std::map<std::string, GroupState, std::less<>> cached_groups_;
	std::vector<ActiveAlertRef> tmp_active_;
	std::vector<std::string_view> tmp_errors_;
	std::vector<std::string_view> tmp_warnings_;
	std::vector<std::string_view> tmp_infos_;
	std::vector<const std::string*> dirty_groups_;

	std::vector<uint8_t> alert_buf_;
	const uint8_t *last_buf_ptr_ = nullptr;
	int64_t generation_ = 0;
	int32_t buffer_version_ = 0;
};
