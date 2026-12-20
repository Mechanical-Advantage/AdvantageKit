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

void AlertReader::read(schema::CoreInputs *corein_view) {
	int32_t alloc_len = WPI_GetNumAlerts();
	if (alloc_len < 0) {
		return;
	}
	int32_t count = 0;
	if (alloc_len > 0) {
		raw_alerts_.resize(static_cast<size_t>(alloc_len));
		int32_t len = WPI_GetAlerts(raw_alerts_.data(), alloc_len);
		if (len < 0) {
			return;
		}
		if (len > alloc_len) {
			WPI_FreeAlerts(raw_alerts_.data(), alloc_len);
			raw_alerts_.resize(static_cast<size_t>(len));
			int32_t retry_len = WPI_GetAlerts(raw_alerts_.data(), len);
			if (retry_len < 0) {
				return;
			}
			count = std::min(retry_len, len);
		} else {
			count = len;
		}
	}

	if (count == 0 && known_groups_.empty()) {
		return;
	}

	active_by_group_.clear();
	for (int32_t i = 0; i < count; ++i) {
		const auto &info = raw_alerts_[static_cast<size_t>(i)];
		std::string_view group = to_sv(info.group);
		if (known_groups_.find(group) == known_groups_.end()) {
			known_groups_.emplace(group);
		}
		if (info.activeStartTime != 0) {
			active_by_group_[group].push_back(
					ActiveAlertRef { info.activeStartTime, info.level, to_sv(
							info.text) });
		}
	}

	dirty_groups_.clear();
	for (const std::string &group : known_groups_) {
		tmp_errors_.clear();
		tmp_warnings_.clear();
		tmp_infos_.clear();

		auto active_it = active_by_group_.find(std::string_view(group));
		if (active_it != active_by_group_.end()) {
			auto &group_alerts = active_it->second;
			std::sort(group_alerts.begin(), group_alerts.end(),
					[](const ActiveAlertRef &a, const ActiveAlertRef &b) {
						if (a.active_start_time != b.active_start_time) {
							return a.active_start_time > b.active_start_time;
						}
						return a.text < b.text;
					});

			for (const auto &alert : group_alerts) {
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

	if (count > 0) {
		WPI_FreeAlerts(raw_alerts_.data(), count);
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
