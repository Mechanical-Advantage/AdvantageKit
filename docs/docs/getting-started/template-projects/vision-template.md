---
sidebar_position: 4
---

# Vision Template {#vision-template}

:::danger
The 2027 version of this template project is not yet available. It will be published as soon as the necessary vendor libraries are released.
:::

The vision template project provides a starting point for creating a high-performance vision or pose estimation system compatible with AdvantageKit's deterministic log replay. It includes support for the following features:

- Integration with Limelight (including Systemcore USB cameras) and PhotonVision
- Vision simulation via PhotonLib (with a [preconfigured GUI layout](./index.md#simulation-layout))
- Options for both simple targeting and full pose estimation
- High-frequency sampling to ensure that every observation is processed (and never duplicated)
- Efficient logging of observations via structs
- Advanced filtering options, including automatic scaling of standard deviations
- Detailed logging of filters, allowing for easy tuning in replay
- Command scheduler telemetry
- **Deterministic replay** with a **guarantee of accuracy**

:::info
The AdvantageKit vision template is **open-source** and **fully customizable**:

- **No black boxes:** Users can view and adjust all layers of the vision processing stack.
- **Customizable:** IO implementations can be adjusted to support any hardware configuration.
- **Replayable:** Every aspect of the vision processing and filtering logic can be replayed and logged in simulation using AdvantageKit's deterministic replay features with _guaranteed accuracy_.

:::

## ⚠️ Warning {#warning}

This project is provided as a **starting point** that will work reasonably well across a variety of situations, but **must be customized to fit your specific needs**. It is intended as a **platform** on top of which more optimized systems can be designed. The best pose estimation systems account for a wide variety of factors, including:

- Game design
- Robot design
- Strategic objectives
- Field tolerances
- ...and more!

High-quality pose estimation requires frequent iteration of all aspects of the control stack to address these factors, including **cameras, mounts, coprocessors, calibrations, pipelines, communication, and filtering**. This project provides a starting point for only one small part of a well-optimized vision stack.

## Configuration {#configuration}

Download the vision template project from the [AdvantageKit release](https://github.com/Mechanical-Advantage/AdvantageKit/releases) on GitHub. Both a Commands v2 version (`AdvantageKit_VisionTemplate.zip`) and a Commands v3 version (`AdvantageKit_VisionTemplate_CommandsV3.zip`) are provided. See [Commands v2 vs. Commands v3](./index.md#commands-v2-vs-commands-v3) for guidance on choosing between them.

The project is primarily configured via the `VisionConstants` class, with comments explaining the purpose of each field. The selected vision implementation can be changed in the constructor of `RobotContainer`.

:::tip
In addition to pose estimation, this project includes an example of simple targeting with AprilTags. For many games and robots, this is a significantly simpler method of accomplishing game objectives. Check the `getTargetX` method of `Vision` and `configureButtonBindings` method of `RobotContainer` for details.
:::

### Coordinate System {#coordinate-system}

This template uses the **Center/Red (Systemcore)** coordinate system (origin at the center of the field, with `+X` facing away from the red alliance wall). See the AdvantageScope [coordinate systems documentation](https://docs.advantagescope.org/more-features/coordinate-systems) for more details.

### Logging {#logging}

The vision subsystem logs a large set of outputs that can be used for debugging and tuning. Each camera logs the following fields:

- `CameraPose`: A 3D field-relative pose representing the position and orientation of the camera. We recommend visualizing this field using the "Camera" object on the 3D field tab in AdvantageScope (see the [Fixed Camera documentation](https://docs.advantagescope.org/tab-reference/3d-field/#fixed-camera)), which allows viewing the field from the camera's perspective and attaching camera-specific `TagPoses` as child "Vision Target" objects.
- `TagPoses`: A list of 3D poses representing the set of visible tags. We recommend visualizing this field using the "Vision Target" object on the 3D field tab in AdvantageScope (either globally or nested under the corresponding camera's `CameraPose` object).
- `RobotPoses`: A list of 3D poses representing the raw pose estimates from the last cycle. We recommend visualizing this field using the "Ghost" object on the 3D field tab in AdvantageScope.
- `RobotPosesAccepted`: A subset of the `RobotPoses` list with the set of estimates that passed all stages of filtering.
- `RobotPosesRejected`: A subset of the `RobotPoses` list with the set of estimates that were removed during filtering.

The `Summary` table includes combined `TagPoses`, `RobotPoses`, `RobotPosesAccepted`, and `RobotPosesRejected` fields with samples from every camera.

![Vision Cameras and Targets in AdvantageScope 3D Field](img/vision-cameras.jpg)

### Limelight IMU {#limelight-imu}

This project is compatible with all variants of Limelight by default (in addition to PhotonVision). Users with a Limelight that includes a built-in IMU (such as **Limelight 4**) who wish to use it for MegaTag 2 should check the [Limelight documentation](https://docs.limelightvision.io/docs/docs-limelight/pipeline-apriltag/apriltag-robot-localization-megatag2#using-limelight-4s-built-in-imu-with-imumode_set--setimumode) for details. Note that the template already publishes the robot orientation every loop cycle.

:::info
You can configure the IMU mode in `VisionIOLimelight` using `camera.setIMUMode(IMUMode...)` (and optionally `camera.setIMUAssistAlpha(...)`).
:::
