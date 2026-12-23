---
sidebar_position: 3
---

# 🔀 Replay Configuration {#replay-configuration}

When running robot code on a desktop computer, teams often switch between two simulation modes:

- **Physics simulation**: Runs simulated hardware models (and optionally the WPILib Simulation GUI / Driver Station).
- **Log replay**: Feeds recorded inputs from a `.wpilog` or `.wpilogxz` file back into your robot code (no GUI).

AdvantageKit gives you the freedom to switch between physics sim and replay modes using any method. Several common approaches are described below, but this list is not comprehensive.

## Option 1: Single-Robot Constants (Simplest) {#constants}

For a single-robot codebase, the model used by the AdvantageKit template projects is a good starting point. The simulation mode is configured in `Constants.java`:

```java
public static final Mode simMode = Mode.SIM; // Change to Mode.REPLAY for log replay
public static final Mode currentMode = RobotBase.isReal() ? Mode.REAL : simMode;
```

- **Pros:** Zero Gradle configuration required, easy to understand, and works identically from VSCode ("WPILib: Simulate Robot Code") and `./gradlew run`.
- **Trade-offs:** Requires editing a source file when switching modes (be careful not to accidentally commit `Mode.REPLAY`).

AdvantageKit replay requires that **all HAL simulation extensions be disabled**, including the [simulation GUI](https://docs.wpilib.org/en/stable/docs/software/wpilib-tools/robot-simulation/simulation-gui.html). For this reason, the GUI is disabled by default in the `build.gradle` file of the AdvantageKit template projects:

```groovy
wpi.sim.addGui().defaultEnabled = false
wpi.sim.addDriverstation()
```

To enable the GUI by default when running physics simulation, change `defaultEnabled` to `true`. The value of `defaultEnabled` controls both `./gradlew run` and the checkboxes pre-selected in the VSCode simulation prompt. All template projects also include a [preconfigured sim GUI layout](/getting-started/template-projects#simulation-layout).

:::warning
If the GUI is enabled by default, **you must disable all HAL extensions before running replay**. When launching from VSCode, uncheck every extension in the prompt before starting the simulation.
:::

## Option 2: Multi-Robot Configuration (`RobotType`) {#multi-robot}

If your team maintains multiple robots in the same codebase (for example, a competition robot and a practice robot), separating the selected robot from `simMode` creates extra configuration to keep in sync. Instead, you can treat physics simulation (e.g. `SIMBOT`) as one of your robot options alongside any real robots:

```java
public final class Constants {
  public static final RobotType robot = RobotType.COMPBOT;

  public static Mode getMode() {
    return switch (getRobot()) {
      case COMPBOT, PRACTICEBOT -> RobotBase.isReal() ? Mode.REAL : Mode.REPLAY;
      case SIMBOT -> Mode.SIM;
    };
  }

  public enum RobotType {
    COMPBOT,
    PRACTICEBOT,
    SIMBOT
  }
}
```

With this structure:

- When `robot` is set to a **real robot**, deploying to hardware runs `Mode.REAL`, while running on a desktop automatically runs **Mode.REPLAY** using that robot's matching constants and subsystems.
- When you want **physics simulation**, you can either temporarily set `robot = RobotType.SIMBOT`. This pattern can be extended to enable configuration from the command-line, similar to the approach described in the next section.

:::tip
Consider adding a small Gradle check before deploying (or in CI) that fails if `SIMBOT` is selected so it cannot be accidentally deployed to a real robot. See [here](https://github.com/Mechanical-Advantage/RobotCode2026Public/blob/5f53c922f3bac7607c73b57f71a4e3fa2c1c95f3/src/main/java/org/littletonrobotics/frc2026/Constants.java#L56-L64) and [here](https://github.com/Mechanical-Advantage/RobotCode2026Public/blob/5f53c922f3bac7607c73b57f71a4e3fa2c1c95f3/build.gradle#L318-L323) for reference.
:::

## Option 3: Gradle Properties (CLI) {#gradle-properties}

If you primarily launch simulation from the command line, you can configure the simulation mode from the command-line. This works with a single-robot `simMode` constant (shown below) or can be adapted to override the selected robot for multi-robot projects.

First, replace the `wpi.sim` lines in `build.gradle` with the following:

```groovy
def akitLogPath = findProperty("akit.log.path") ?: System.getProperty("akit.log.path") ?: System.getenv("AKIT_LOG_PATH")
def isReplay = akitLogPath != null || System.getProperty("simMode") == "REPLAY"

wpi.sim.addGui().defaultEnabled = !isReplay
wpi.sim.addDriverstation().defaultEnabled = !isReplay

tasks.withType(JavaExec).configureEach {
    standardInput = System.in
    systemProperty "simMode", isReplay ? "REPLAY" : "SIM"
    if (akitLogPath != null) {
        environment "AKIT_LOG_PATH", akitLogPath
    }
}
```

Next, update `simMode` in `Constants.java` to read the system property forwarded by Gradle:

```java
public static final Mode simMode = Mode.valueOf(System.getProperty("simMode", "SIM"));
```

You can now switch modes directly from the command line:

```bash
./gradlew run                                     # Physics simulation (GUI & DS enabled)
./gradlew run -Dakit.log.path=/path/to/log.wpilog # Replay a specific log file (extensions disabled)
./gradlew run -DsimMode=REPLAY                    # Replay the log open in AdvantageScope, or prompt
```

When running from Windows PowerShell, wrap each `-D` argument in quotes (e.g. `"-Dakit.log.path=C:\path\to\log.wpilog"`). [Replay watch](./replay-watch.md) also supports `-Dakit.log.path=...` and the `AKIT_LOG_PATH` environment variable.

:::info
Gradle CLI arguments are not passed when launching from VSCode's "Simulate Robot Code" command, which always uses the default (`SIM`) with this configuration. To run replay from VSCode with this setup, uncheck all HAL extensions in the VSCode prompt and temporarily set the default in `Constants.java` to `"REPLAY"`.
:::
