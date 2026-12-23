---
sidebar_position: 1
---

# Non-Deterministic Data Sources {#non-deterministic-data-sources}

AdvantageKit replay relies on all data sources being deterministic and synchronized. IO interfaces ensure this is the case for subsystems, and AdvantageKit automatically handles replay for some core WPILib classes (see [here](/features/built-in-logging) for details). However, it's easy to accidentally use data from sources that are not properly logged. **We recommend regularly testing out log replay during development to confirm that the replay outputs match the real outputs.** Spotting mistakes like this early is the key to fixing them before they become a critical issue at an event.

Some common non-deterministic data sources to watch out for include:

- Timestamp or Driver Station data used before initializing AdvantageKit. See [here](uninitialized-inputs#timestamps-driver-station).
- Use of raw timestamps, such as `Timer.getMonotonicTimestamp()`. Use `Timer.getTimestamp()` instead.
- NetworkTables data as inputs, including from driver dashboards (use WPILib's [Tunables API](/features/built-in-logging/tunables) or an IO interface instead).
- Non-deterministic usage of WPILib's [Tunables API](/features/built-in-logging/tunables), such as registering custom backends on `TunableRegistry`, accessing tunables from background threads, or canceling commands via `CommandScheduler`'s `"Cancel"` tunable (which matches commands by `Object.hashCode()`).
- Large hardware libraries like [YAGSL](https://github.com/BroncBotz3481/YAGSL) or [Phoenix 6 swerve](https://v6.docs.ctr-electronics.com/en/latest/docs/tuner/tuner-swerve/index.html), which interact with hardware directly instead of through an IO layer. Try using the AdvantageKit [swerve template project](/getting-started/template-projects) instead.
- Interactions with the Systemcore filesystem. Files can be saved and read by the robot code, but incoming data still needs to be treated as an input.
- Random number generation, which cannot be recreated in a simulator.
- Iteration over unordered collections (such as unordered maps).
