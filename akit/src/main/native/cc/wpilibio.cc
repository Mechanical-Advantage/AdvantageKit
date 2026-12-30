// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include "conduit/wpilibio.h"

#include <jni.h>
#include <stdlib.h>
#include <wpi/hal/DriverStation.h>
#include <wpi/hal/DriverStationTypes.h>
#include <wpi/hal/HAL.h>

#include <cstdint>
#include <iostream>

#include "conduit/alert_reader.h"
#include "conduit/console_reader.h"
#include "conduit/ds_reader.h"
#include "conduit/pdp_reader.h"
#include "conduit/system_reader.h"
#include "conduit_schema_generated.h"

namespace akit {
namespace conduit {
namespace wpilibio {

using namespace org::littletonrobotics::conduit;

void *shared_buf = 0;
schema::CoreInputs *corein_view;
schema::DSData *ds_view;
schema::PDPData *pdp_view;
schema::SystemData *sys_view;

DsReader ds_reader;
PDPReader pdp_reader;
SystemReader sys_reader;

// Never destroyed at exit so its destructor does not call into the alert
// backend after static teardown
AlertReader& get_alert_reader() {
	static auto *alert_reader = new AlertReader();
	return *alert_reader;
}

ConsoleReader& get_console_reader() {
	static auto *console_reader = new ConsoleReader();
	return *console_reader;
}

void start() {
	sys_reader.start();
}

void make_buffer() {
	// Allocate shared buffer
	shared_buf = calloc(1, BUF_SIZE);

	// Point view pointers at the buffer at the right offset
	corein_view = reinterpret_cast<schema::CoreInputs*>(shared_buf);
	ds_view = &corein_view->mutable_ds();
	pdp_view = &corein_view->mutable_pdp();
	sys_view = &corein_view->mutable_sys();
}

void capture_data(void) {
	corein_view->mutate_timestamp(HAL_GetMonotonicTime());
	ds_reader.read(ds_view);
	pdp_reader.read(pdp_view);
	sys_reader.read(sys_view);
	get_alert_reader().read(corein_view);
}

void* get_alert_buffer() {
	return get_alert_reader().get_buffer();
}

size_t get_alert_buffer_capacity() {
	return get_alert_reader().get_buffer_capacity();
}

bool start_console_capture() {
	return get_console_reader().start();
}

void stop_console_capture() {
	get_console_reader().stop();
}

int64_t capture_console() {
	return get_console_reader().capture();
}

void* get_console_buffer() {
	return get_console_reader().get_buffer();
}

size_t get_console_buffer_capacity() {
	return get_console_reader().get_buffer_capacity();
}

void configurePDP(JNIEnv *env, jobject powerDistribution) {
	pdp_reader.configure(env, powerDistribution, pdp_view);
}

}  // namespace wpilibio
}  // namespace conduit
}  // namespace akit
