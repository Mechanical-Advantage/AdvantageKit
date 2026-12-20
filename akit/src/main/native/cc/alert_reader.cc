// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include "conduit/alert_reader.h"

#include <algorithm>

namespace {

std::string_view to_sv(const WPI_String &s) {
	return s.str ? std::string_view(s.str, s.len) : std::string_view();
}

bool vectors_equal(const std::vector<std::string> &cached,
		const std::vector<std::string_view> &current) {
	if (cached.size() != current.size()) {
		return false;
	}
	for (size_t i = 0; i < cached.size(); ++i) {
		if (cached[i] != current[i]) {
			return false;
		}
	}
	return true;
}

void assign_strings(std::vector<std::string> &dst,
		const std::vector<std::string_view> &src) {
	dst.resize(src.size());
	for (size_t i = 0; i < src.size(); ++i) {
		dst[i].assign(src[i].data(), src[i].size());
	}
}

void append_i32(std::vector<uint8_t> &buf, int32_t value) {
	uint32_t u = static_cast<uint32_t>(value);
	buf.push_back(static_cast<uint8_t>(u & 0xFF));
	buf.push_back(static_cast<uint8_t>((u >> 8) & 0xFF));
	buf.push_back(static_cast<uint8_t>((u >> 16) & 0xFF));
	buf.push_back(static_cast<uint8_t>((u >> 24) & 0xFF));
}

void append_string(std::vector<uint8_t> &buf, const std::string &str) {
	append_i32(buf, static_cast<int32_t>(str.size()));
	buf.insert(buf.end(), str.begin(), str.end());
}

void append_string_list(std::vector<uint8_t> &buf,
		const std::vector<std::string> &list) {
	append_i32(buf, static_cast<int32_t>(list.size()));
	for (const auto &str : list) {
		append_string(buf, str);
	}
}

}  // namespace

AlertReader::~AlertReader() {
	if (reader_ != nullptr) {
		WPI_DestroyAlertReader (reader_);
		reader_ = nullptr;
	}
}

void AlertReader::read(schema::CoreInputs *corein_view) {
	if (reader_ == nullptr) {
		if (WPI_CreateAlertReader(kReaderCapacity, &reader_) != 0
				|| reader_ == nullptr) {
			return;
		}
	}

	WPI_AlertEvents events { };
	int32_t status = WPI_ReadAlertEvents(reader_, &events);
	if (status != 0) {
		return;
	}

	if (events.reset == 0 && events.count == 0) {
		WPI_FreeAlertEvents(&events);
		return;
	}

	affected_groups_.clear();
	if (events.reset != 0) {
		for (const std::string &group : known_groups_) {
			affected_groups_.insert(group);
		}
		observed_alerts_.clear();
	}

	for (size_t i = 0; i < events.count; ++i) {
		const auto &event = events.events[i];
		const auto &alert = event.alert;
		std::string_view key = to_sv(alert.key);
		std::string_view group = to_sv(alert.group);

		if (event.kind == WPI_ALERT_EVENT_REMOVED) {
			auto it = observed_alerts_.find(key);
			if (it != observed_alerts_.end()) {
				affected_groups_.insert(it->second.group);
				observed_alerts_.erase(it);
			}
			if (!group.empty()
					&& affected_groups_.find(group) == affected_groups_.end()) {
				affected_groups_.emplace(group);
			}
		} else {
			if (known_groups_.find(group) == known_groups_.end()) {
				known_groups_.emplace(group);
			}
			if (affected_groups_.find(group) == affected_groups_.end()) {
				affected_groups_.emplace(group);
			}

			std::string_view text =
					(alert.fields & WPI_ALERT_OBSERVATION_HAS_TEXT) != 0 ?
							to_sv(alert.text) : std::string_view();
			int64_t active_start_time =
					(alert.fields & WPI_ALERT_OBSERVATION_HAS_ACTIVE) != 0 ?
							alert.activeStartTime : 0;

			auto it = observed_alerts_.find(key);
			if (it != observed_alerts_.end()) {
				if (it->second.group != group) {
					affected_groups_.insert(it->second.group);
					it->second.group.assign(group.data(), group.size());
				}
				it->second.text.assign(text.data(), text.size());
				it->second.active_start_time = active_start_time;
				it->second.level = alert.level;
			} else {
				observed_alerts_.emplace(std::string(key), ObservedAlert {
						std::string(group), std::string(text),
						active_start_time, alert.level });
			}
		}
	}

	WPI_FreeAlertEvents(&events);

	if (affected_groups_.empty()) {
		return;
	}

	dirty_groups_.clear();
	for (const std::string &group : affected_groups_) {
		tmp_active_.clear();
		tmp_errors_.clear();
		tmp_warnings_.clear();
		tmp_infos_.clear();

		for (const auto& [key, alert] : observed_alerts_) {
			if (alert.group == group && alert.active_start_time != 0) {
				tmp_active_.push_back(ActiveAlertRef { alert.active_start_time,
						alert.level, alert.text });
			}
		}

		std::sort(tmp_active_.begin(), tmp_active_.end(),
				[](const ActiveAlertRef &a, const ActiveAlertRef &b) {
					if (a.active_start_time != b.active_start_time) {
						return a.active_start_time > b.active_start_time;
					}
					return a.text < b.text;
				});

		for (const auto &alert : tmp_active_) {
			switch (alert.level) {
			case WPI_ALERT_HIGH:
				tmp_errors_.push_back(alert.text);
				break;
			case WPI_ALERT_MEDIUM:
				tmp_warnings_.push_back(alert.text);
				break;
			case WPI_ALERT_LOW:
				tmp_infos_.push_back(alert.text);
				break;
			default:
				break;
			}
		}

		auto cached_it = cached_groups_.find(group);
		bool changed = (cached_it == cached_groups_.end())
				|| !vectors_equal(cached_it->second.errors, tmp_errors_)
				|| !vectors_equal(cached_it->second.warnings, tmp_warnings_)
				|| !vectors_equal(cached_it->second.infos, tmp_infos_);
		if (changed) {
			GroupState &state = cached_groups_[group];
			assign_strings(state.errors, tmp_errors_);
			assign_strings(state.warnings, tmp_warnings_);
			assign_strings(state.infos, tmp_infos_);
			dirty_groups_.push_back(&group);
		}
	}

	if (dirty_groups_.empty()) {
		return;
	}

	alert_buf_.clear();
	append_i32(alert_buf_, static_cast<int32_t>(dirty_groups_.size()));
	for (const std::string *group_ptr : dirty_groups_) {
		const GroupState &state = cached_groups_[*group_ptr];
		append_string(alert_buf_, *group_ptr);
		append_string_list(alert_buf_, state.errors);
		append_string_list(alert_buf_, state.warnings);
		append_string_list(alert_buf_, state.infos);
	}

	if (alert_buf_.data() != last_buf_ptr_) {
		last_buf_ptr_ = alert_buf_.data();
		++buffer_version_;
		corein_view->mutate_alerts_buffer_version(buffer_version_);
	}
	corein_view->mutate_alerts_buffer_size(
			static_cast<int32_t>(alert_buf_.size()));
	++generation_;
	corein_view->mutate_alerts_generation(generation_);
}

void* AlertReader::get_buffer() {
	return alert_buf_.data();
}

size_t AlertReader::get_buffer_capacity() const {
	return alert_buf_.capacity();
}
