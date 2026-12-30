// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#pragma once

#include <atomic>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <thread>
#include <vector>

#ifdef __FIRST_SYSTEMCORE__
#include <systemd/sd-journal.h>
#endif

// Reads robot.service console output directly from systemd-journald via
// libsystemd's sd-journal API, polling on a background thread so new entries
// are captured without waiting on journald's 250 ms inotify post-change timer.
class ConsoleReader {
public:
	ConsoleReader() = default;
	~ConsoleReader();

	ConsoleReader(const ConsoleReader&) = delete;
	ConsoleReader& operator=(const ConsoleReader&) = delete;

	// Opens the journal for the current robot.service invocation, drains all
	// startup lines logged prior to start(), and launches the background polling
	// thread. Returns false if console capture could not be initialized.
	bool start();

	// Stops the background polling thread and releases journal resources.
	void stop();

	// Moves staged console bytes into the shared buffer for Java to read.
	// Returns:
	//   -1 on fault
	//   otherwise ((uint64_t)(uint32_t)buffer_version << 32) | (uint32_t)byte_size
	int64_t capture();

	void* get_buffer();
	size_t get_buffer_capacity() const;

private:
#ifdef __FIRST_SYSTEMCORE__
	static constexpr size_t kMaxStagingBytes = 4 * 1024 * 1024;
	static constexpr int kPollIntervalMs = 2;

	bool drain_journal();
	void poll_loop();
	void cleanup_journal();

	sd_journal *journal_ = nullptr;

	std::thread thread_;
	std::mutex stop_mutex_;
	std::condition_variable stop_cv_;
	bool stop_requested_ = false;
	bool started_ = false;

	std::vector<uint8_t> local_buf_;
#endif

	std::mutex staging_mutex_;
	std::vector<uint8_t> staging_buf_;
	std::atomic<bool> faulted_ { false };

	std::vector<uint8_t> shared_buf_;
	const uint8_t *last_buf_ptr_ = nullptr;
	size_t last_buf_capacity_ = 0;
	int32_t buffer_version_ = 0;
};
