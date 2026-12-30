// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

#pragma once

#include "conduit_schema_generated.h"
using namespace org::littletonrobotics::conduit;

#include <wpi/hal/HAL.h>
#include <wpi/hal/PowerDistribution.h>
#include <jni.h>

// Reads data from the power distribution module via WPILib HAL.
class PDPReader {
public:
	void read(schema::PDPData *pdp_buf);
	void configure(JNIEnv *env, jobject powerDistribution,
			schema::PDPData *pdp_buf);

private:
	HAL_PowerDistributionHandle pd_handle = HAL_INVALID_HANDLE;
	HAL_PowerDistributionType pd_type = HAL_POWER_DISTRIBUTION_AUTOMATIC;

	HAL_RuntimeType runtime = HAL_RUNTIME_SIMULATION;
};
