// Copyright (c) 2021-2026 Littleton Robotics
// http://github.com/Mechanical-Advantage
//
// Use of this source code is governed by a BSD license
// that can be found in the AdvantageKit-License.md file
// at the root directory of this project.

package first.robot.subsystems.vision;

import com.limelightvision.Limelight;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Transform3d;

/** IO implementation for real Limelight hardware using LimelightLib 2. */
public class VisionIOLimelight implements VisionIO {
  private final Limelight camera;
  private final Supplier<Rotation2d> rotationSupplier;

  /**
   * Creates a new VisionIOLimelight.
   *
   * @param name The configured name of the Limelight (or {@link Limelight#SYSTEMCORE_USB0}, etc.).
   * @param robotToCamera The 3D position of the camera relative to the robot.
   * @param rotationSupplier Supplier for the current estimated rotation, used for MegaTag 2.
   */
  public VisionIOLimelight(
      String name, Transform3d robotToCamera, Supplier<Rotation2d> rotationSupplier) {
    camera =
        new Limelight(
            name, new Pose3d(robotToCamera.getTranslation(), robotToCamera.getRotation()));
    camera.withTelemetry(false);
    this.rotationSupplier = rotationSupplier;
  }

  @Override
  public void updateInputs(VisionIOInputs inputs) {
    // Update orientation for MegaTag 2
    camera.setRobotOrientation(rotationSupplier.get().getDegrees(), true);

    // Read all unread frames atomically from LimelightLib 2
    var resultsQueue = camera.readResultsQueue();
    inputs.connected = camera.isConnected();

    Set<Integer> tagIds = new HashSet<>();
    List<PoseObservation> poseObservations = new LinkedList<>();
    for (var results : resultsQueue) {
      // Update latest target observation
      if (results.valid) {
        inputs.latestTargetObservation =
            new TargetObservation(
                Rotation2d.fromDegrees(results.txDegrees),
                Rotation2d.fromDegrees(results.tyDegrees));
      } else {
        inputs.latestTargetObservation = new TargetObservation(Rotation2d.ZERO, Rotation2d.ZERO);
      }

      // Collect fielded tag IDs and single-tag ambiguity
      int fieldedTagCount = 0;
      double singleTagAmbiguity = 0.0;
      for (var fiducial : results.fiducialTargets) {
        if (fiducial.fielded) {
          tagIds.add(fiducial.fiducialId);
          if (fieldedTagCount == 0) {
            singleTagAmbiguity = fiducial.ambiguity;
          }
          fieldedTagCount++;
        }
      }
      if (fieldedTagCount == 0) {
        continue;
      }

      // Compute latency-compensated capture timestamp
      double timestamp =
          results.receiveTimestampSeconds
              - (results.captureLatencyMillis + results.targetingLatencyMillis) / 1000.0;

      // Add MegaTag 1 observation
      if (isNonZeroPose(results.robotPoseMT1)) {
        poseObservations.add(
            new PoseObservation(
                timestamp,
                results.getRobotPose_MT1(),
                fieldedTagCount == 1 ? singleTagAmbiguity : 0.0,
                fieldedTagCount,
                results.avgTagDistanceMeters,
                PoseObservationType.MEGATAG_1));
      }

      // Add MegaTag 2 observation
      if (isNonZeroPose(results.robotPoseMT2)) {
        poseObservations.add(
            new PoseObservation(
                timestamp,
                results.getRobotPose_MT2(),
                0.0, // Already disambiguated
                fieldedTagCount,
                results.avgTagDistanceMeters,
                PoseObservationType.MEGATAG_2));
      }
    }

    // Save pose observations to inputs object
    inputs.poseObservations = new PoseObservation[poseObservations.size()];
    for (int i = 0; i < poseObservations.size(); i++) {
      inputs.poseObservations[i] = poseObservations.get(i);
    }

    // Save tag IDs to inputs object
    inputs.tagIds = new int[tagIds.size()];
    int i = 0;
    for (int id : tagIds) {
      inputs.tagIds[i++] = id;
    }
  }

  /** Checks that a raw Limelight pose array is valid and not the all-zero sentinel. */
  private static boolean isNonZeroPose(double[] rawPose) {
    if (rawPose.length < Limelight.POSE_ARRAY_LENGTH) {
      return false;
    }
    for (int i = 0; i < Limelight.POSE_ARRAY_LENGTH; i++) {
      if (rawPose[i] != 0.0) {
        return true;
      }
    }
    return false;
  }
}
