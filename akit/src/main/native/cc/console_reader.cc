// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include "conduit/console_reader.h"

#ifdef __FIRST_SYSTEMCORE__

#include <pthread.h>
#include <sched.h>

#include <algorithm>
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <string>

namespace {

constexpr const char kMessagePrefix[] = "MESSAGE=";
constexpr size_t kMessagePrefixLen = sizeof(kMessagePrefix) - 1;

}  // namespace

ConsoleReader::~ConsoleReader() {
	stop();
}

void ConsoleReader::cleanup_journal() {
	if (journal_ != nullptr) {
		sd_journal_close(journal_);
		journal_ = nullptr;
	}
}

bool ConsoleReader::start() {
	if (started_) {
		return !faulted_.load();
	}

	faulted_.store(false);
	{
		std::lock_guard<std::mutex> lock(staging_mutex_);
		staging_buf_.clear();
	}

	const char *invocation_id = std::getenv("INVOCATION_ID");
	if (invocation_id == nullptr || invocation_id[0] == '\0') {
		faulted_.store(true);
		return false;
	}

	if (sd_journal_open(&journal_, SD_JOURNAL_LOCAL_ONLY) < 0
			|| journal_ == nullptr) {
		cleanup_journal();
		faulted_.store(true);
		return false;
	}

	std::string inv_match = std::string("_SYSTEMD_INVOCATION_ID=")
			+ invocation_id;
	if (sd_journal_add_match(journal_, "_SYSTEMD_UNIT=robot.service", 0) < 0
			|| sd_journal_add_match(journal_, inv_match.c_str(),
					inv_match.size()) < 0
			|| sd_journal_seek_head(journal_) < 0
			|| sd_journal_get_fd(journal_) < 0) {
		cleanup_journal();
		faulted_.store(true);
		return false;
	}

	// Drain all startup lines logged before Logger started synchronously so
	// they are immediately available on the first capture() call.
	if (!drain_journal()) {
		cleanup_journal();
		faulted_.store(true);
		return false;
	}

	{
		std::lock_guard<std::mutex> lock(stop_mutex_);
		stop_requested_ = false;
	}
	started_ = true;
	thread_ = std::thread(&ConsoleReader::poll_loop, this);
	return true;
}

void ConsoleReader::stop() {
	if (started_) {
		{
			std::lock_guard<std::mutex> lock(stop_mutex_);
			stop_requested_ = true;
		}
		stop_cv_.notify_all();
		if (thread_.joinable()) {
			thread_.join();
		}
		started_ = false;
	}
	cleanup_journal();
	{
		std::lock_guard<std::mutex> lock(staging_mutex_);
		staging_buf_.clear();
	}
	local_buf_.clear();
}

bool ConsoleReader::drain_journal() {
	if (sd_journal_process(journal_) < 0) {
		return false;
	}

	local_buf_.clear();
	bool local_full = false;
	int r = 0;
	while ((r = sd_journal_next(journal_)) > 0) {
		if (local_full) {
			continue;
		}
		const void *data = nullptr;
		size_t len = 0;
		if (sd_journal_get_data(journal_, "MESSAGE", &data, &len) == 0
				&& data != nullptr) {
			const uint8_t *bytes = static_cast<const uint8_t*>(data);
			if (len >= kMessagePrefixLen
					&& std::memcmp(bytes, kMessagePrefix, kMessagePrefixLen)
							== 0) {
				bytes += kMessagePrefixLen;
				len -= kMessagePrefixLen;
			}
			size_t separator = local_buf_.empty() ? 0 : 1;
			if (local_buf_.size() + separator + len <= kMaxStagingBytes) {
				if (separator != 0) {
					local_buf_.push_back(static_cast<uint8_t>('\n'));
				}
				local_buf_.insert(local_buf_.end(), bytes, bytes + len);
			} else {
				local_full = true;
			}
		}
	}

	if (r < 0) {
		return false;
	}

	if (!local_buf_.empty()) {
		std::lock_guard<std::mutex> lock(staging_mutex_);
		if (staging_buf_.empty()) {
			staging_buf_.swap(local_buf_);
		} else if (staging_buf_.size() + 1 < kMaxStagingBytes) {
			size_t available = kMaxStagingBytes - staging_buf_.size() - 1;
			size_t to_copy = std::min(local_buf_.size(), available);
			if (to_copy < local_buf_.size()) {
				while (to_copy > 0 && local_buf_[to_copy] != '\n') {
					--to_copy;
				}
			}
			if (to_copy > 0) {
				staging_buf_.push_back(static_cast<uint8_t>('\n'));
				staging_buf_.insert(staging_buf_.end(), local_buf_.begin(),
						local_buf_.begin()
								+ static_cast<std::ptrdiff_t>(to_copy));
			}
		}
	}
	return true;
}

void ConsoleReader::poll_loop() {
	sched_param sch { };
	sch.sched_priority = 0;
	pthread_setschedparam(pthread_self(), SCHED_OTHER, &sch);

	std::unique_lock<std::mutex> lock(stop_mutex_);
	while (!stop_requested_) {
		stop_cv_.wait_for(lock, std::chrono::milliseconds(kPollIntervalMs),
				[this] {
					return stop_requested_;
				});
		if (stop_requested_) {
			break;
		}
		lock.unlock();
		if (!drain_journal()) {
			faulted_.store(true);
			return;
		}
		lock.lock();
	}
}

#else

ConsoleReader::~ConsoleReader() = default;

bool ConsoleReader::start() {
	faulted_.store(true);
	return false;
}

void ConsoleReader::stop() {
}

#endif

int64_t ConsoleReader::capture() {
	if (faulted_.load()) {
		return -1;
	}

	{
		std::unique_lock < std::mutex > lock(staging_mutex_, std::try_to_lock);
		if (!lock.owns_lock() || staging_buf_.empty()) {
			shared_buf_.clear();
			return static_cast<int64_t>(static_cast<uint32_t>(buffer_version_))
					<< 32;
		}
		shared_buf_.clear();
		shared_buf_.swap(staging_buf_);
	}

	if (shared_buf_.data() != last_buf_ptr_
			|| shared_buf_.capacity() != last_buf_capacity_) {
		last_buf_ptr_ = shared_buf_.data();
		last_buf_capacity_ = shared_buf_.capacity();
		++buffer_version_;
	}

	return (static_cast<int64_t>(static_cast<uint32_t>(buffer_version_)) << 32)
			| static_cast<int64_t>(static_cast<uint32_t>(shared_buf_.size()));
}

void* ConsoleReader::get_buffer() {
	return shared_buf_.data();
}

size_t ConsoleReader::get_buffer_capacity() const {
	return shared_buf_.capacity();
}
