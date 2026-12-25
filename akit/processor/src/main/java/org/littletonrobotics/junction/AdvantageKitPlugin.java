// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD
// license that can be found in the LICENSE file
// at the root directory of this project.

package org.littletonrobotics.junction;

import com.sun.source.util.JavacTask;
import com.sun.source.util.Plugin;

/**
 * A javac compiler plugin that adds compiler warnings for incorrect usage of AdvantageKit types.
 */
public class AdvantageKitPlugin implements Plugin {
  @Override
  public String getName() {
    return "AdvantageKit";
  }

  @Override
  public void init(JavacTask task, String... args) {
    task.addTaskListener(new LoggedUsageChecker(task));
  }

  @Override
  public boolean autoStart() {
    // autoStart means we don't need to manually pass -Xplugin:AdvantageKit to the javac compiler
    // args
    // for the plugin to run
    return true;
  }
}
