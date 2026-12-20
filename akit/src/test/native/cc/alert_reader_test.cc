// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include <catch2/catch_test_macros.hpp>
#include <wpi/util/Alert.hpp>

#include <cstdint>
#include <string>
#include <vector>

#include "conduit/alert_reader.h"

namespace {

int32_t read_i32(const uint8_t *buf, size_t &offset) {
	uint32_t u = static_cast<uint32_t>(buf[offset])
			| (static_cast<uint32_t>(buf[offset + 1]) << 8)
			| (static_cast<uint32_t>(buf[offset + 2]) << 16)
			| (static_cast<uint32_t>(buf[offset + 3]) << 24);
	offset += 4;
	return static_cast<int32_t>(u);
}

std::string read_str(const uint8_t *buf, size_t &offset) {
	int32_t len = read_i32(buf, offset);
	std::string out(reinterpret_cast<const char*>(buf + offset),
			static_cast<size_t>(len));
	offset += static_cast<size_t>(len);
	return out;
}

std::vector<std::string> read_str_list(const uint8_t *buf, size_t &offset) {
	int32_t count = read_i32(buf, offset);
	std::vector < std::string > out;
	out.reserve(static_cast<size_t>(count));
	for (int32_t i = 0; i < count; ++i) {
		out.push_back(read_str(buf, offset));
	}
	return out;
}

struct ParsedGroup {
	std::string name;
	std::vector<std::string> errors;
	std::vector<std::string> warnings;
	std::vector<std::string> infos;
};

std::vector<ParsedGroup> parse_buffer(AlertReader &reader,
		const schema::CoreInputs &inputs) {
	const uint8_t *buf = static_cast<const uint8_t*>(reader.get_buffer());
	size_t offset = 0;
	int32_t num_groups = read_i32(buf, offset);
	std::vector<ParsedGroup> groups;
	groups.reserve(static_cast<size_t>(num_groups));
	for (int32_t i = 0; i < num_groups; ++i) {
		ParsedGroup g;
		g.name = read_str(buf, offset);
		g.errors = read_str_list(buf, offset);
		g.warnings = read_str_list(buf, offset);
		g.infos = read_str_list(buf, offset);
		groups.push_back(std::move(g));
	}
	REQUIRE(offset == static_cast<size_t>(inputs.alerts_buffer_size()));
	return groups;
}

}  // namespace

TEST_CASE("AlertReaderDiffAndSerialize", "[AlertReader]") {
	WPI_ResetAlertData();
	AlertReader reader;
	schema::CoreInputs inputs {};

	// No alerts yet: generation remains 0
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 0);
	REQUIRE(inputs.alerts_buffer_version() == 0);

	// Create inactive alerts in two groups: first discovery should emit both groups empty
	wpi::util::Alert err1 {"Alerts", "e1", "Error A",
		wpi::util::Alert::Level::HIGH};
	wpi::util::Alert warn1 {"Alerts", "w1", "Warn 1",
		wpi::util::Alert::Level::MEDIUM};
	wpi::util::Alert info1 {"Custom", "i1", "Info 1",
		wpi::util::Alert::Level::LOW};

	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 1);
	REQUIRE(inputs.alerts_buffer_version() >= 1);
	auto groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 2);
	REQUIRE(groups[0].name == "Alerts");
	REQUIRE(groups[0].errors.empty());
	REQUIRE(groups[1].name == "Custom");
	REQUIRE(groups[1].infos.empty());

	// Unchanged cycle: generation must not advance
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 1);

	// Activate alerts in only "Alerts": only "Alerts" should be serialized
	err1.Set(true);
	warn1.Set(true);
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 2);
	groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 1);
	REQUIRE(groups[0].name == "Alerts");
	REQUIRE(groups[0].errors == std::vector<std::string> {"Error A"});
	REQUIRE(groups[0].warnings == std::vector<std::string> {"Warn 1"});
	REQUIRE(groups[0].infos.empty());

	// Periodic no-op Set(true) should not dirty
	err1.Set(true);
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 2);

	// Update text and deactivate warn1
	err1.SetText("Error B");
	warn1.Set(false);
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 3);
	groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 1);
	REQUIRE(groups[0].errors == std::vector<std::string> {"Error B"});
	REQUIRE(groups[0].warnings.empty());

	// Activate Custom alert
	info1.Set(true);
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 4);
	groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 1);
	REQUIRE(groups[0].name == "Custom");
	REQUIRE(groups[0].infos == std::vector<std::string> {"Info 1"});

	// Reset clears all active alerts and notifies both groups
	WPI_ResetAlertData();
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 5);
	groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 2);
	REQUIRE(groups[0].name == "Alerts");
	REQUIRE(groups[0].errors.empty());
	REQUIRE(groups[1].name == "Custom");
	REQUIRE(groups[1].infos.empty());
}

TEST_CASE("AlertReaderRemoval", "[AlertReader]") {
	WPI_ResetAlertData();
	AlertReader reader;
	schema::CoreInputs inputs {};

	{
		wpi::util::Alert temp {"Alerts", "tmp", "Temporary",
			wpi::util::Alert::Level::HIGH};
		temp.Set(true);
		reader.read(&inputs);
		REQUIRE(inputs.alerts_generation() == 1);
		auto groups = parse_buffer(reader, inputs);
		REQUIRE(groups.size() == 1);
		REQUIRE(groups[0].errors == std::vector<std::string> {"Temporary"});
	}

	// Destroying temp emits a REMOVED event and clears "Alerts"
	reader.read(&inputs);
	REQUIRE(inputs.alerts_generation() == 2);
	auto groups = parse_buffer(reader, inputs);
	REQUIRE(groups.size() == 1);
	REQUIRE(groups[0].name == "Alerts");
	REQUIRE(groups[0].errors.empty());

	WPI_ResetAlertData();
}
