// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#include <jni.h>

#include "conduit/wpilibio.h"
#include "org_littletonrobotics_conduit_ConduitJni.h"

JNIEXPORT jobject JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_getBuffer(JNIEnv* env,
		jclass clazz) {
	if (akit::conduit::wpilibio::shared_buf == 0) {
		akit::conduit::wpilibio::make_buffer();
	}
	return env->NewDirectByteBuffer(akit::conduit::wpilibio::shared_buf,
			akit::conduit::wpilibio::BUF_SIZE);
}

JNIEXPORT jobject JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_getAlertBuffer(JNIEnv* env,
		jclass clazz) {
	void* buf = akit::conduit::wpilibio::get_alert_buffer();
	size_t cap = akit::conduit::wpilibio::get_alert_buffer_capacity();
	if (buf == nullptr || cap == 0) {
		return nullptr;
	}
	return env->NewDirectByteBuffer(buf, static_cast<jlong>(cap));
}

JNIEXPORT void JNICALL Java_org_littletonrobotics_conduit_ConduitJni_capture(
		JNIEnv* env, jclass clazz) {
	akit::conduit::wpilibio::capture_data();
}

JNIEXPORT void JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_start(JNIEnv* env, jclass clazz) {
	akit::conduit::wpilibio::start();
}

JNIEXPORT void JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_configurePowerDistribution(
		JNIEnv* env, jclass clazz, jobject powerDistribution) {
	akit::conduit::wpilibio::configurePDP(env, powerDistribution);
}

JNIEXPORT jboolean JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_startConsoleCapture(
		JNIEnv* env, jclass clazz) {
	return akit::conduit::wpilibio::start_console_capture() ? JNI_TRUE
	: JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_stopConsoleCapture(
		JNIEnv* env, jclass clazz) {
	akit::conduit::wpilibio::stop_console_capture();
}

JNIEXPORT jlong JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_captureConsole(
		JNIEnv* env, jclass clazz) {
	return static_cast<jlong>(akit::conduit::wpilibio::capture_console());
}

JNIEXPORT jobject JNICALL
Java_org_littletonrobotics_conduit_ConduitJni_getConsoleBuffer(
		JNIEnv* env, jclass clazz) {
	void* buf = akit::conduit::wpilibio::get_console_buffer();
	size_t cap = akit::conduit::wpilibio::get_console_buffer_capacity();
	if (buf == nullptr || cap == 0) {
		return nullptr;
	}
	return env->NewDirectByteBuffer(buf, static_cast<jlong>(cap));
}
