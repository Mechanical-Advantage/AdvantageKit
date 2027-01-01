---
sidebar_position: 1
---

import Tabs from "@theme/Tabs";
import TabItem from "@theme/TabItem";

# IO Interfaces {#io-interfaces}

By necessity, any interaction with external hardware must be isolated such that all input data is logged and can be replayed in the simulator where that hardware is not present. Most hardware interaction occurs in subsystem classes (read [this section](/features/built-in-logging/tunables) for information on using WPILib Tunables and NetworkTables as inputs). Traditionally, a subsystem has three main components:

![Diagram of traditional subsystem](img/subsystem-1.png)

- The **public interface** consists of methods used by the rest of the robot code to control the subsystem.

- The **control logic** is the internal code used to follow those commands or analyze sensor data.

- The **hardware interface** is the code used to read sensors and directly control hardware like motors or pneumatics.

Data logging of inputs should occur between the control logic and hardware interface - this ensures that any control logic can be replayed in the simulator. We suggest restructuring the subsystem such that hardware interfacing occurs in a separate object (we call this the "IO" layer). The IO layer includes an interface defining all methods used for interacting with the hardware along with one or more implementations that make use of vendor libraries to carry out commands and read data.

![Diagram of restructured subsystem](img/subsystem-2.png)

:::tip
Refer to the [AdvantageKit templates](/getting-started/template-projects) for some reference IO interfaces and implementations.
:::

:::note
Alternatively, you may also use an IO abstract class. For most general use cases, IO interfaces and abstract classes are functionally identical; however, every class can only have one superclass, meaning that IO interfaces are desirable when a separate superclass is required.
:::

Outputs (setting voltage, setpoint, PID constants, etc.) make use of simple methods for each command. Input data is more controlled such that it can be logged and replayed. Each IO interface defines a class with public attributes for all input data, along with methods for saving and replaying that data from a log (`toLog` and `fromLog`). We recommend using the [`@AutoLog`](/features/recording-inputs/annotation-logging) annotation to generate these methods automatically.

The IO layer includes a single method (`updateInputs`) for updating all of the input data. The subsystem class contains an instance of both the current IO implementation and the "inputs" object. Once per cycle, it updates the input data and sends it to the logging framework:

```java
io.updateInputs(inputs); // Update input data from the IO layer
Logger.processInputs("ExampleSubsystem", inputs); // Send input data to the logging framework (or update from the log during replay)
```

The rest of the subsystem then reads data from this inputs object rather than directly from the IO layer. This structure ensures that:

- The logging framework has access to all of the data being logged and can insert data from the log during replay.
- Throughout each cycle, all code making use of the input data reads the same values - the cache is never updated _during a cycle_. This means that the data replayed from the log appears identical to the data read on the real robot.

During replay (or when stubbing out unused hardware in simulation), subsystems need a blank no-op IO implementation. We recommend annotating each IO interface with [`@GenerateBlank`](/features/recording-inputs/annotation-logging#generate-blank) to automatically generate a `<InterfaceName>Blank` class. This ensures that real and simulated IO implementations fail to compile if a method is left unimplemented. We suggest setting up each subsystem to accept the IO object as a constructor argument, so that the central robot class (like `RobotContainer`) can decide whether or not to use real hardware:

```java
public RobotContainer() {
    if (isReal()) {
        // Instantiate IO implementations to talk to real hardware
        driveTrain = new DriveTrain(new DriveTrainIOReal());
        elevator = new Elevator(new ElevatorIOReal());
        intake = new Intake(new IntakeIOReal());
    } else {
        // Use generated blank IO implementations
        driveTrain = new DriveTrain(new DriveTrainIOBlank());
        elevator = new Elevator(new ElevatorIOBlank());
        intake = new Intake(new IntakeIOBlank());
    }
}
```

:::tip
We suggest the use of an IO layer to minimize the chance of interacting with hardware that doesn't exist. However, any structure will work where all input data flows through an inputs object implementing `LoggableInputs` and the two methods `fromLog` and `toLog`. Feel free to make use of whatever structure best fits your own requirements.
:::

## Periodic Methods for Command-Based Projects {#periodic-command-based}

Each subsystem must call `io.updateInputs(inputs)` and `Logger.processInputs(...)` once per loop cycle. How you register that periodic method depends on which version of WPILib's Command-Based library you use:

<Tabs groupId="commands">
<TabItem value="v2" label="Commands v2" default>

Subsystems extending `SubsystemBase` automatically register their `periodic()` method with `CommandScheduler`:

```java
public class ExampleSubsystem extends SubsystemBase {
  private final ExampleIO io;
  private final ExampleIOInputsAutoLogged inputs = new ExampleIOInputsAutoLogged();

  public ExampleSubsystem(ExampleIO io) {
    this.io = io;
  }

  @Override
  public void periodic() {
    io.updateInputs(inputs);
    Logger.processInputs("ExampleSubsystem", inputs);
  }
}
```

</TabItem>
<TabItem value="v3" label="Commands v3">

In Commands v3, mechanisms implement `Mechanism` rather than extending `SubsystemBase`, so there is no built-in `periodic()` override. Register your periodic method with `Scheduler.getDefault().addPeriodic(...)` in the constructor:

```java
public class ExampleSubsystem implements Mechanism {
  private final ExampleIO io;
  private final ExampleIOInputsAutoLogged inputs = new ExampleIOInputsAutoLogged();

  public ExampleSubsystem(ExampleIO io) {
    this.io = io;
    Scheduler.getDefault().addPeriodic(this::periodic);
  }

  public void periodic() {
    io.updateInputs(inputs);
    Logger.processInputs("ExampleSubsystem", inputs);
  }
}
```

</TabItem>
</Tabs>
