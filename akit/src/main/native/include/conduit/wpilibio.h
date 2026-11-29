// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#pragma once
#include <jni.h>

#include <cstdint>

namespace akit {
namespace conduit {
namespace wpilibio {

// Size of the data exchange buffer (CoreInputs) to use
static const int BUF_SIZE = 100000;

// Shared buffer
extern void *shared_buf;

void start();

// Allocates the shared buffer
void make_buffer();

// Captures data into the shared buffer
void capture_data();

// Returns the shared buffer for serialized alert changes
void* get_alert_buffer();
size_t get_alert_buffer_capacity();

void configurePDP(JNIEnv *env, jint busId, jint moduleNumber, jint type);

}  // namespace wpilibio
}  // namespace conduit
}  // namespace akit
