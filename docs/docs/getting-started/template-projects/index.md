# 🏠 Template Projects {#template-projects}

For new projects, we highly recommend starting with one of the template projects attached to the [latest release](https://github.com/Mechanical-Advantage/AdvantageKit/releases). These projects come preconfigured with AdvantageKit and include detailed documentation and setup instructions for many common use cases:

- **[2026 KitBot Template](./kitbot-template.md)**: For robots based on the 2026 *FIRST*® KitBot and other differential drive (tank) robots.
- **[Spark Swerve Template](./spark-swerve-template.md)**: For swerve drives primarily using the Spark Max and Spark Flex, including NEO, NEO Vortex, or NEO 550 motors.
- **[TalonFX(S) Swerve Template](./talonfx-swerve-template.md)**: For swerve drives primarily using TalonFX(S)-based motors like the Falcon 500, Kraken X60, Kraken X44, and Minion.
- **[Vision Template](./vision-template.md)**: Example code for running simple vision targeting and pose estimation.
- **[Skeleton Template](./skeleton-template.md)**: Simple project with AdvantageKit installed but without subsystems or control logic.

## Commands v2 vs. Commands v3 {#commands-v2-vs-commands-v3}

All command-based templates (KitBot, Spark Swerve, TalonFX(S) Swerve, and Vision) are published for both WPILib command frameworks:

- **[Commands v2](https://docs.wpilib.org/en/stable/docs/software/commandbased/commands-v2/index.html)** (default filename, e.g. `AdvantageKit_TalonFXSwerveTemplate.zip`): Continues the 2026 command-based framework, using factories and decorator methods to compose commands. It relies on simpler Java language constructs, though effective use requires a solid understanding of the command-based architecture.
- **[Commands v3](https://docs.wpilib.org/en/stable/docs/software/commandbased/commands-v3/index.html)** (`_CommandsV3` suffix, e.g. `AdvantageKit_TalonFXSwerveTemplate_CommandsV3.zip`): A coroutine-based framework in which commands are written like standard Java methods. While coroutines are a more advanced language concept, the resulting code can be more intuitive to read and structure. As a new addition in 2027, Commands v3 is less proven in competition than Commands v2.

We recommend **Commands v2** for teams prioritizing stability and a straightforward transition from 2026, and **Commands v3** for teams not already using Commands v2 or those interested in exploring the new framework.

## Simulation Layout {#simulation-layout}

All template projects include a preconfigured WPILib Simulation GUI layout (`simgui.json`, `simgui-window.json`, and `simgui-ds.json`) designed to make testing in physics simulation quick and convenient.

:::info
Because AdvantageKit replay requires all HAL extensions to be disabled, the Simulation GUI is disabled by default in `build.gradle`. When launching physics simulation with `WPILib: Simulate Robot Code`, make sure to check the **Sim GUI** extension in the VSCode prompt. See [Replay Configuration](/workflows/replay-configuration) for more details on switching between physics simulation and log replay.
:::

The default window layout arranges the most commonly used panels into a single streamlined view, including **Robot State**, **DS**, **Display / Alerts**, **System Joysticks**, and **Joysticks / NetworkTables**:

![Simulation GUI Layout](img/sim-layout.png)

### Keyboard Gamepad Controls {#keyboard-gamepad-controls}

To make it easier to drive and test the robot in simulation without a physical controller, `Keyboard 0` is pre-assigned to `Joystick[0]` with keybindings mapped to match a standard gamepad:

![Keyboard 0 Gamepad Controls](img/sim-keyboard.png)

If you have a physical controller connected, you can drag it from **System Joysticks** onto `Joystick[0]` to override `Keyboard 0`. You can also view or customize the keyboard bindings in the Simulation GUI under **DS > Keyboard 0 Settings**.
