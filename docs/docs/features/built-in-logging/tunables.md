---
sidebar_position: 2
---

# Tunables {#tunables}

Like the robot's hardware, **data retrieved directly from NetworkTables must be isolated and treated as input data.** For example, reading raw NetworkTables topics directly in subsystem logic will not function correctly in replay.

AdvantageKit provides two ways to handle NetworkTables inputs:

- **Coprocessor / raw NetworkTables data:** Treat the NetworkTables interaction as a hardware interface using an [IO layer](../recording-inputs/io-interfaces.md). See the [vision template project](/getting-started/template-projects/vision-template) as an example.
- **Dashboard inputs & tuning values:** Use WPILib's built-in Tunables API (`Tunables`, `TunableDouble`, `TunableBoolean`, `Selectable`, `PIDController`, `Field2d`, `Command`, etc.). AdvantageKit automatically registers a custom backend implementation for these classes, so they are logged and replayed automatically without any changes to your code.

## Examples {#examples}

### Auto Chooser (`Selectable`) {#selectable}

:::tip
In WPILib 2027, you can also select autonomous routines natively from the Driver Station using OpModes (either with [`LoggedOpModeRobot`](/features/robot-base-classes#loggedopmoderobot) or the `OpModeChooser` helper included in the AdvantageKit template projects), which are automatically logged and replayed without NetworkTables.
:::

Example use of WPILib's `Selectable` for auto routines in a command-based project:

```java
private final Selectable<Command> autoChooser = new Selectable<>();

public RobotContainer() {
    // ...
    autoChooser.addDefault("Do Nothing", new InstantCommand());
    autoChooser.add("My First Auto", new MyFirstAuto());
    autoChooser.add("My Second Auto", new MySecondAuto());
    autoChooser.add("My Third Auto", new MyThirdAuto());
    Tunables.publish("Auto Routine", autoChooser);
}

public Command getAutonomousCommand() {
    return autoChooser.getSelected();
}
```

Any library that returns a `Selectable` (such as PathPlanner's `AutoBuilder.buildAutoChooser()`) can be published directly with `Tunables.publish(...)` and will work in replay automatically:

```java
private final Selectable<Command> autoChooser;

public RobotContainer() {
    // ...
    autoChooser = AutoBuilder.buildAutoChooser();
    Tunables.publish("Auto Routine", autoChooser);
}
```

### Tuning Values & Controllers {#tuning-values}

Standard WPILib tunable primitives, values, structs, and `ComplexTunable` classes (such as `PIDController`) work out of the box, including `onTune` callbacks and `TunableTriggers.tuned(...)`:

```java
private final TunableDouble flywheelSetpoint = Tunables.addDouble("Flywheel/SetpointRPM", 3000.0);
private final PIDController flywheelPID = new PIDController(0.1, 0.0, 0.0);

public Flywheel() {
    Tunables.publish("Flywheel/PID", flywheelPID);
}
```

All tunables are published to NetworkTables under `/Tunables` by default (for live interaction) and logged to `TunableInputs` in the AdvantageKit log (read-only). To change the NetworkTables prefix, call `Logger.setTunablePrefix("/MyPrefix")` (or `""` for the root) before `Logger.start()`.

## Behavioral Notes & Limitations {#notes}

To guarantee deterministic replay, AdvantageKit's tunable backend applies a few simplifications compared to WPILib's default implementation:

- Incoming remote tune events are pulled and applied **once per cycle** at the start of each loop, before user periodic code runs (similar to built-in Driver Station logging). Local changes are pushed out to NetworkTables at the end of the loop.
- Multiple remote writes to the same tunable within a single loop cycle are coalesced to the latest value.
- For `ROBUST` tunables (such as `Selectable`), any pre-existing NetworkTables value is applied on the next periodic update rather than synchronously inside `Tunables.publish(...)`.
- **Unsupported patterns:**
  - Do not register custom backends on `TunableRegistry` (which would bypass AdvantageKit's backend).
  - Do not access or modify tunables from background threads.
  - `CommandScheduler`'s `"Cancel"` tunable identifies commands by `Object.hashCode()`, which is not deterministic across JVM runs and cannot be replayed accurately.
