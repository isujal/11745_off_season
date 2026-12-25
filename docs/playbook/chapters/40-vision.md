# Part I — Vision and pose estimation

## 51. Choose the system once

:::good
**Recommendation.** One localisation system for the whole robot, built like this: **gyro + wheels at 250 Hz for smoothness, AprilTags to remove drift, one pose that everything uses.** All aiming, alignment and autos read `drivetrain.getState().Pose`. No command talks to a camera directly.
:::

| Question | Answer |
|---|---|
| Limelight or PhotonVision? | Use what you own; both are good enough to win. Limelight 4: quickest to set up, support in one box. PhotonVision: cheapest per camera, and best when you want 2–4 cameras. Do not run both on one robot |
| How many cameras? | **Two** is the sweet spot: one looking at where you score, one covering the opposite or side direction. The first gives accuracy, the second stops you from being lost |
| 2D `tx` steering or pose? | **Pose.** `tx` needs the tag in view, breaks when blocked, and cannot aim from an angle. Keep `tx`-style aiming (§59.3) as the backup when the pose is wrong |

*Why not vision only, without odometry?* 30–60 slightly noisy poses per second with 30–60 ms delay cannot steer a robot. Wheels are smooth but drift. The mix has neither problem.

## 52. Hardware and mounting

1. **Camera:** global shutter, about 100° diagonal field of view or less, mono is fine for tags. Rolling shutter smears when the robot turns.
2. **Mount stiff.** 1° of camera pitch at 4 m is 7 cm of error. 3D-printed plastic that flexes is not enough. Mount to the frame, not to a bumper or a moving mechanism.
3. **Placement:** height different from tag height, tilted 15–25° up, and yawed so two or more tags stay visible from scoring positions. Seeing a tag at a slight angle is *better* than perfectly face-on, because the two possible solutions differ more.
4. **Power:** a regulated supply of its own. Coprocessors draw 5–10 A at peak, and undervoltage causes silent reboots mid-match.
5. **Network:** wired Ethernet through a switch, static IP. `10.TE.AM.11` for a Limelight is the common choice. Secure the plug: it is the most common vision failure at events.
6. **Lens:** lock the focus ring with glue *after* focusing and *before* calibrating.

## 53. Calibrate each camera (30 minutes, then never touch the lens)

Calibration tells the solver how the lens bends light. Without it every distance is wrong.

1. Print the ChArUco board at **100% scale** (8×8, 1 in squares, 0.75 in markers, 4×4 dictionary for PhotonVision). Glue it to something perfectly flat. **Measure a square with calipers** and enter the real value.
2. Choose the resolution you will compete with. One calibration belongs to one camera at one resolution.
3. Hold the camera still. Take at least 12 images: fill all corners of the picture, vary distance, tilt the board up to about 45°. Include corners: that is where distortion lives.
4. Accept only if mean error is under about 1 pixel and the reported field of view is within 10° of the lens data sheet.
5. **Test it.** Put a tag at exactly 1.00, 2.00, 3.00 and 4.00 m. Reported distance should be within 2%. If every distance is wrong by the same percentage, the tag size or board size is wrong.
6. Export the settings and commit them to the repo, so a dead coprocessor is a 10-minute swap.

## 54. Pipeline settings

| Setting | PhotonVision | Limelight | Rule |
|---|---|---|---|
| Family | 36h11 | 36h11 | FRC standard since 2024 |
| Exposure | As low as still detects at your maximum range | Same | Low exposure = sharp when moving. Raise **gain**, not exposure |
| Resolution | Highest that keeps about 30 fps or more | Same, with downscale 2 | Range needs pixels |
| Decimate / downscale | 2 | 2 | 1 only if range is short of what you need |
| 3D mode | On, after calibration | Full 3D on | Required for pose |
| Multi-tag | Output tab → *Do Multi-Target Estimation* on | Automatic | Biggest accuracy gain of all |
| Field map | Settings → AprilTag layout | Upload the field map | **Must equal the robot code** |

:::warn
**2026 has two official fields:** welded and AndyMark, with tags 1–2 cm apart. PhotonVision ships with welded. Your code uses `k2026RebuiltAndymark`. Check three places before every event: `FieldConstants.LAYOUT`, the camera's web page, and what the event says it uses.
:::

**Tune exposure while moving:** drive past the tags at normal speed, look at the picture, lower exposure until edges are sharp. Repeat at the venue on practice day, because lighting changes.

## 55. How pose estimation works

!FIG:posepipe

The estimator keeps one pose. 250 times per second it moves that pose by what wheels and gyro say. When a camera frame arrives, it goes **back** to the time the photo was taken, moves the pose part of the way toward the vision answer, then replays the wheel motion since then.

How big is "part of the way"? It depends only on the two standard deviations. For WPILib's estimator, the share of the difference taken from one frame is:

```text
share = odometry_std / (odometry_std + vision_std)
```

| Vision std dev (odometry 0.1 m) | Share per frame | Feeling |
|---|---|---|
| 0.05 m | 67% | Jumps to vision; noise becomes visible |
| 0.2 m | 33% | Fixes an error in a few frames |
| 0.5 m | 17% | Smooth, fixes in under half a second |
| 1.0 m | 9% | Gentle |
| 2.0 m | 5% | Nearly ignores vision |
| 9999999 | 0% | Ignored: this is how you say "never use the heading" |

Three consequences worth remembering:

1. **Timestamps matter as much as poses.** At 3 m/s, a 50 ms mistake is 15 cm. Always pass the capture time.
2. **Many mediocre frames beat one good one.** At 30 fps a 10% share still removes almost all error in a second.
3. **Bad frames must be rejected, not down-weighted.** A pose 3 m away with a "low" 10% share still moves you 30 cm.

### 55.1 One filter for all your robots

Your three vision classes use three different rules. This is the one standard, taking the best part of each:

| Check | Reject when | From |
|---|---|---|
| No tags or no solution | tag count 0 | all |
| Too far | average distance above 4 m [[START]] | all three agree |
| Ambiguous single tag | ambiguity above 0.3 (single-tag solve without gyro only) | `jetson_vision` |
| Not on the floor | height above 0.5 m [[START]]; tighten to 0.2 m once the mount is measured | `jetson_vision` |
| Outside the field | more than 0.5 m outside | `jetson_vision` |
| Turning fast | above 3 rad/s (≈170°/s) [[START]] | `jetson_vision`; Limelight's own page rejects above 360°/s |
| Vision in auto is off | dashboard switch | `jetson_vision` |

Trust: **`xyStd = base × (1 + d² ÷ 6)`**, with base **0.2** for two or more tags and **0.6** for one tag [[START]]. Heading std: **9999999 while enabled**, because the gyro is better than any camera, and 0.3 rad while disabled with two or more tags.

**Replace the START values with measured ones:** park at 1, 2, 3 and 4 m, log 10 seconds of raw vision poses, and look at the *Statistics* tab in AdvantageScope. The measured standard deviation is the lowest honest number. Use about 2–3 times it, because a moving robot is worse than a parked one.

## 56. PhotonVision: the complete class

Based on `photon_vision_v1`, branch `jetson_vision` (`subsystems/Vision.java`), shortened and changed to support several cameras. One instance per robot, a list of cameras inside.

```java
public class Vision extends SubsystemBase {
    private record Cam(String name, PhotonCamera camera, PhotonPoseEstimator estimator, Alert offline) {}

    private final CommandSwerveDrivetrain drivetrain;
    private final List<Cam> cams = new ArrayList<>();
    private double lastUsedTime = -1;

    public Vision(CommandSwerveDrivetrain drivetrain) {
        this.drivetrain = drivetrain;
        // name in the PhotonVision page, then robot centre (on the floor) -> camera: x fwd, y LEFT, z up.
        // Pitch is NEGATIVE when the camera looks up.
        add("front", new Transform3d(new Translation3d(0.30, 0.10, 0.25),
                                     new Rotation3d(0, Math.toRadians(-20), 0)));
        add("rear",  new Transform3d(new Translation3d(-0.30, 0.00, 0.25),
                                     new Rotation3d(0, Math.toRadians(-20), Math.PI)));
    }

    private void add(String name, Transform3d robotToCam) {
        cams.add(new Cam(name, new PhotonCamera(name),
            new PhotonPoseEstimator(FieldConstants.LAYOUT, robotToCam),
            new Alert("Camera '" + name + "' offline", AlertType.kError)));
    }

    @Override
    public void periodic() {
        double now = Timer.getFPGATimestamp();
        Rotation2d heading = drivetrain.getState().Pose.getRotation();
        for (Cam cam : cams) {
            cam.offline().set(!cam.camera().isConnected());
            cam.estimator().addHeadingData(now, heading);              // needed by the trig solve, every loop
            for (PhotonPipelineResult r : cam.camera().getAllUnreadResults()) {   // call ONCE per loop per camera
                process(cam, r);
            }
        }
        SmartDashboard.putNumber("Vision/SecondsSinceUsed", lastUsedTime < 0 ? 999 : now - lastUsedTime);
    }

    private void process(Cam cam, PhotonPipelineResult r) {
        if (!r.hasTargets()) return;

        // 1. Best answer first: all tags together, solved on the coprocessor.
        Optional<EstimatedRobotPose> est = cam.estimator().estimateCoprocMultiTagPose(r);
        boolean multi = est.isPresent();
        // 2. One tag: use our gyro heading (enabled), or the classic solve (disabled, heading not known yet).
        boolean trig = !multi && DriverStation.isEnabled();
        if (!multi) {
            est = trig ? cam.estimator().estimatePnpDistanceTrigSolvePose(r)
                       : cam.estimator().estimateLowestAmbiguityPose(r);
        }
        if (est.isEmpty()) { reject(cam, "no solution"); return; }

        Pose3d pose = est.get().estimatedPose;
        double dist = r.getTargets().stream()
            .mapToDouble(t -> t.getBestCameraToTarget().getTranslation().getNorm()).average().orElse(99);

        // 3. Throw away the impossible.
        String why = null;
        double ambiguity = r.getTargets().stream().mapToDouble(PhotonTrackedTarget::getPoseAmbiguity)
            .filter(a -> a >= 0).min().orElse(1);
        if (!multi && !trig && ambiguity > 0.3) why = "ambiguous";
        else if (dist > 4.0)                        why = "too far";
        else if (Math.abs(pose.getZ()) > 0.5)       why = "not on the floor: check the camera mount numbers";
        else if (!onField(pose.toPose2d()))         why = "outside the field";
        else if (Math.abs(drivetrain.getState().Speeds.omegaRadiansPerSecond) > 3.0) why = "turning fast";
        if (why != null) { reject(cam, why); return; }

        // 4. Decide how much to trust it.
        double xy = (multi ? 0.2 : 0.6) * (1.0 + dist * dist / 6.0);
        double theta = (DriverStation.isDisabled() && multi) ? 0.3 : 9_999_999;

        // 5. Hand it over with the time the PHOTO was taken.
        drivetrain.addVisionMeasurement(pose.toPose2d(), est.get().timestampSeconds, VecBuilder.fill(xy, xy, theta));
        lastUsedTime = Timer.getFPGATimestamp();
        SmartDashboard.putString("Vision/" + cam.name() + "/Status", (multi ? "multi-tag" : trig ? "trig" : "single"));
    }

    private void reject(Cam cam, String why) {
        SmartDashboard.putString("Vision/" + cam.name() + "/Status", "rejected: " + why);
    }

    private static boolean onField(Pose2d p) {
        double m = 0.5;
        return p.getX() > -m && p.getX() < FieldConstants.LAYOUT.getFieldLength() + m
            && p.getY() > -m && p.getY() < FieldConstants.LAYOUT.getFieldWidth() + m;
    }
}
```

:::warn
**The timestamp trap.** PhotonVision and Limelight give FPGA time. CTRE's drivetrain keeps its own clock. The generated `CommandSwerveDrivetrain` overrides `addVisionMeasurement` and converts with `Utils.fpgaToCurrentTime(...)`; all your 2026 repos have it. Call that override and **do not convert again**, or every measurement is ignored as "from the future" or applied at the wrong place. [[2027]] this function is removed because the clocks are shared.
:::

**Measure the camera position properly.** x and y from the robot centre, z from the floor, all to the **lens**. Then verify with a known pose (§58) and correct the last centimetre and degree from the data. `CameraMountTest` in that repo proves the sign conventions with unit tests; keep it when you change a mount.

**Single-tag methods compared**

| Method | Use | Weakness |
|---|---|---|
| Coprocessor multi-tag | Always, when 2+ tags | Needs two tags in one image |
| Distance + trig with gyro heading | One tag, enabled | Wrong if the heading is wrong |
| Lowest ambiguity | One tag, disabled | Can flip between two solutions |

## 57. Limelight: the complete recipe

From `swerve_mk5n`, branch `vision_application`.

**Set up once:** newest LimelightOS and `LimelightHelpers.java` from the same release · hostname and static IP · AprilTag pipeline, full 3D on, field map uploaded · camera mounted in landscape.

```java
@Override
public void periodic() {
    var drive = drivetrain.getState();

    // 1. Every loop, before reading: tell the Limelight our heading (blue-origin, degrees).
    LimelightHelpers.SetRobotOrientation(NAME, drive.Pose.getRotation().getDegrees(), 0, 0, 0, 0, 0);

    // 2. Disabled: MegaTag1 finds position AND heading. Enabled: MegaTag2 uses our gyro, far steadier.
    boolean mt1 = DriverStation.isDisabled();
    PoseEstimate est = mt1 ? LimelightHelpers.getBotPoseEstimate_wpiBlue(NAME)
                           : LimelightHelpers.getBotPoseEstimate_wpiBlue_MegaTag2(NAME);

    // 3. Same filter as everywhere (section 55.1).
    if (est == null || est.tagCount == 0) return;
    if (est.avgTagDist > 4.0 || !onField(est.pose)) return;
    if (Math.abs(drive.Speeds.omegaRadiansPerSecond) > 3.0) return;
    if (mt1 && est.tagCount == 1 && (est.rawFiducials.length == 0 || est.rawFiducials[0].ambiguity > 0.3)) return;

    // 4. Trust, then add. est.timestampSeconds already has the latency removed.
    double xy = (est.tagCount >= 2 ? 0.2 : 0.6) * (1.0 + est.avgTagDist * est.avgTagDist / 6.0);
    double theta = (mt1 && est.tagCount >= 2) ? 0.3 : 9_999_999;
    drivetrain.addVisionMeasurement(est.pose, est.timestampSeconds, VecBuilder.fill(xy, xy, theta));
}
```

- **Always `wpiBlue`**, on both alliances. The red version flips the origin and breaks everything built on blue coordinates. [[2027]] this changes with the new origin (§74).
- **Never give MegaTag2 heading back to the estimator.** It is your own gyro heading returning as "news", so it hides gyro errors.
- **Camera pose signs:** forward +, **right +**, up +, pitch up +. See the box in §31.2.
- **Limelight 4 IMU:** mode 1 while disabled (it copies your heading), mode 4 while enabled. Its internal gyro then fills in between your updates.
- **Heat:** `SetThrottle(name, 150)` while disabled in the pits and queue, 0 when enabled.
- **Port 5800** is used by the Limelight stream, Elastic layout server and AdvantageScope's RLOG server. They are different machines, so usually fine, but never start two of them on the roboRIO.

## 58. Prove it: four tests before you trust the pose

| Test | How | Pass |
|---|---|---|
| **1. Static** | Park at 4 taped spots with measured X, Y, heading. Compare | Within 5 cm and 2° at 2–3 m |
| **2. Spin** | Turn in place at a spot, slowly | X and Y stay inside 5–8 cm. A **circle** means the camera x/y offset is wrong |
| **3. Drive away and back** | Drive fast around the field for 60 s, return to the tape | Within 5–8 cm. Repeat with vision off to see how much it helps |
| **4. Kick** | Set a wrong pose 1 m off on purpose, look at tags | Returns within 1–2 s, no jumping |

**Reading test 1.** Always off in the same robot direction → camera translation. Off more as you move farther → camera pitch or calibration. Correct on one side of the field and wrong on the other → heading or field map version.

**Snap button.** Give the operator a "reset pose from vision" command that only works with a good view (2+ tags, or one tag closer than 2 m and ambiguity under 0.15). `resetPoseFromVision()` in `jetson_vision` does exactly this.

**Start of match.** While disabled, vision seeds position and heading. Show `Vision/SecondsSinceUsed` and the tag count on Elastic. If no tag is seen at the start position, the auto's own reset pose is used.

## 59. Aiming

### 59.1 Best method: aim from the pose

```java
private final SwerveRequest.FieldCentricFacingAngle aim = new SwerveRequest.FieldCentricFacingAngle()
    .withTargetDirectionPerspective(TargetDirectionPerspectiveValue.BlueAlliance)  // target is a FIELD angle
    .withDriveRequestType(DriveRequestType.OpenLoopVoltage)
    .withHeadingPID(5.0, 0, 0)                                        // START value: tune with TurnStepTest
    .withMaxAbsRotationalRate(3.0);

/** Driver keeps translating, the robot keeps facing the target. */
public Command aimAt(Supplier<Translation2d> target, DoubleSupplier forward, DoubleSupplier left) {
    return drivetrain.applyRequest(() -> aim
        .withVelocityX(forward.getAsDouble())
        .withVelocityY(left.getAsDouble())
        .withTargetDirection(target.get().minus(drivetrain.getState().Pose.getTranslation()).getAngle()
            .minus(SHOOTER_FACING)))                                  // 0 if it shoots forward, 180 deg if backward
        .withName("Aim");
}
```

`TargetDirectionPerspective` (added in Phoenix 6 26.3.0; all your 2026 repos have at least that) makes only the *angle* a blue-field angle. The sticks stay in the driver's perspective, so pass the same values as normal driving and do not flip anything on red. Older code sets `ForwardPerspectiveValue.BlueAlliance` and multiplies both sticks by −1 on red: it works, but there is one more sign to get wrong. For automatic moves such as §60, where the velocities are field velocities too, `ForwardPerspective` is the right setting.

### 59.2 How accurate must it be?

Allowed heading error = atan(half the opening ÷ distance), minus the shooter's own spread. A 1.0 m opening at 3 m allows ±9.5° in theory, at 5 m ±5.7°. Your 3° tolerance is a sensible [[START]] value. Make it depend on distance rather than smaller everywhere: tighter means waiting longer.

### 59.3 Backup without a pose: gyro steers, camera corrects

`AimAndRangeCommand` in `photon_vision_v1` contains the most important aiming lesson your team has learned:

:::good
**Never put camera error directly into a turn PID.** The picture is 30–60 ms old, so the robot chases the past and wobbles. Instead, when a frame arrives, compute *heading at the moment of the photo + angle to the tag* = a field heading. Then let the gyro steer to that heading every 20 ms.
:::

It also shows: hold with two thresholds (stop at 1°, restart at 2.5°) so it does not twitch, 0.4 s of memory when the tag disappears, and a slew limit on the output.

## 60. Drive to a pose (auto-align)

**Best method:** far away (over about 2 m) use `AutoBuilder.pathfindToPose` or drive manually. For the last 2 m use this controller. It profiles the **distance**, so it approaches fast, slows smoothly, and always moves straight at the goal.

```java
public class DriveToPose extends Command {
    private final CommandSwerveDrivetrain drivetrain;
    private final Supplier<Pose2d> goalSupplier;
    private final ProfiledPIDController distance = new ProfiledPIDController(
        3.0, 0, 0, new TrapezoidProfile.Constraints(2.5, 3.0));       // START: m/s, m/s^2
    private final SwerveRequest.FieldCentricFacingAngle request = new SwerveRequest.FieldCentricFacingAngle()
        .withForwardPerspective(ForwardPerspectiveValue.BlueAlliance)
        .withDriveRequestType(DriveRequestType.Velocity)
        .withHeadingPID(5.0, 0, 0);
    private Pose2d goal = Pose2d.kZero;

    public DriveToPose(CommandSwerveDrivetrain drivetrain, Supplier<Pose2d> goalSupplier) {
        this.drivetrain = drivetrain;
        this.goalSupplier = goalSupplier;
        addRequirements(drivetrain);
    }

    @Override public void initialize() {
        goal = goalSupplier.get();                                    // choose the target once, at the press
        var state = drivetrain.getState();
        Translation2d fromGoal = state.Pose.getTranslation().minus(goal.getTranslation());
        ChassisSpeeds field = ChassisSpeeds.fromRobotRelativeSpeeds(state.Speeds, state.Pose.getRotation());
        double dist = Math.max(fromGoal.getNorm(), 1e-6);
        // How fast the distance is changing now (negative = already approaching): start the profile from there.
        double closing = (field.vxMetersPerSecond * fromGoal.getX() + field.vyMetersPerSecond * fromGoal.getY()) / dist;
        distance.reset(dist, Math.min(0, closing));
        distance.setTolerance(0.02);
    }

    @Override public void execute() {
        Translation2d fromGoal = drivetrain.getState().Pose.getTranslation().minus(goal.getTranslation());
        double dist = fromGoal.getNorm();
        double speed = distance.calculate(dist, 0) + distance.getSetpoint().velocity;   // negative = toward goal
        if (dist < 0.02) speed = 0;                                   // stop hunting inside the tolerance
        Rotation2d direction = dist < 1e-6 ? Rotation2d.kZero : fromGoal.getAngle();
        Translation2d v = new Translation2d(speed, direction);
        drivetrain.setControl(request.withVelocityX(v.getX()).withVelocityY(v.getY())
            .withTargetDirection(goal.getRotation()));
    }

    @Override public boolean isFinished() {
        Pose2d now = drivetrain.getState().Pose;
        return now.getTranslation().getDistance(goal.getTranslation()) < 0.02
            && Math.abs(now.getRotation().minus(goal.getRotation()).getDegrees()) < 1.5;
    }

    @Override public void end(boolean interrupted) { drivetrain.setControl(new SwerveRequest.Idle()); }
}
```

**Tune:** get test 1 and 3 of §58 passing first. Then set kP 0 and check that the profile alone gets within 10 cm. Raise kP until the last centimetres are quick without wobble. Raise speed and acceleration last.

**Approach in two steps** when the target is against a wall: first a point 40 cm in front with the right heading, then straight in at reduced speed. It avoids scraping the field element sideways.

*Why not three separate PIDs on X, Y and heading?* They finish at different times, so the robot travels in a curve. *Why not a path?* Generating one for the last metre is slower, and it does not react when you get bumped.

## 61. Shooting from anywhere

### 61.1 Distance table (your method, the right one)

`ShotCalculator` holds measured pairs and interpolates between them. A physics formula needs drag, spin and compression, which you cannot measure as easily as simply shooting.

1. Vision tests passed (§58) and flywheel tuned (§37). Otherwise you are tuning to noise.
2. Tape at 0.5 m steps over the useful range. In *Tuning Mode*, adjust the hood until 5 of 5 go in. Adjust one thing at a time.
3. Record **the distance the robot reports**, not the tape. Then any constant pose error cancels itself.
4. At each distance find the lowest and highest angle that still score. Store the **middle**.
5. Add points where the curve bends. Check halfway between points.
6. Repeat three points with a low battery and with worn game pieces.

Your present table covers 1.9–3.2 m at 1500 RPM: 4.5°, 12°, 16°, 20°, 24°, 28°. The step from 1.9 to 2.17 m is 28° per metre, against 13–20° per metre elsewhere, so add a point at 2.0 m. The class comment still says "NOT TUNED YET": treat the table as [[START]] until you have repeated the steps above, then fix the comment.

### 61.2 Ready to shoot

```java
public final Trigger readyToShoot = new Trigger(() ->
        shooter.isAtSpeed(100)                                    // RPM
     && hood.isAtTarget()
     && Math.abs(shot.getAimErrorDeg()) < 3.0
     && shot.isInRange()                                          // outside the table = clamped = a miss
     && vision.getSecondsSinceVisionUsed() < 3.0)                 // the pose is recent enough to believe
    .debounce(0.04);
```

Latch the feeder once it starts, like `VisionShootCommand` does. Otherwise the RPM dip of the first shot stops the second.

### 61.3 Shooting while moving

**Add it only after standing shots are above 90%.** The piece keeps the robot's velocity, so aim at a point shifted against your motion. Flight time depends on distance and distance depends on the shift, so repeat a few times:

```java
/** Where to aim so that a shot fired while moving lands in the real target. */
public static Translation2d movingTarget(Pose2d robot, ChassisSpeeds fieldSpeeds, Translation2d target,
                                         InterpolatingDoubleTreeMap flightTimeByDistance) {
    Translation2d velocity = new Translation2d(fieldSpeeds.vxMetersPerSecond, fieldSpeeds.vyMetersPerSecond);
    Translation2d aimPoint = target;
    for (int i = 0; i < 4; i++) {                                 // settles after 3-4 rounds
        double dist = robot.getTranslation().getDistance(aimPoint);
        aimPoint = target.minus(velocity.times(flightTimeByDistance.get(dist)));
    }
    return aimPoint;                                              // use for BOTH heading and distance table
}
```

1. **Flight time table:** film shots at 240 fps, count frames from leaving the shooter to the target, at 3–4 distances.
2. Convert robot speeds to field speeds first: `ChassisSpeeds.fromRobotRelativeSpeeds(state.Speeds, state.Pose.getRotation())`.
3. Predict the pose a little ahead for the feeder delay: `robot.exp(state.Speeds.toTwist2d(FEED_DELAY_S))`. Measure the delay from the feed command to the RPM dip in the log.
4. Start at 0.5 m/s sideways, then 1.0. Consistently behind → increase flight time; ahead → decrease.
5. Limit speed while shooting. Beyond about half speed most teams lose more than they gain.

## 62. Vision troubleshooting

| Symptom | Look at | Fix |
|---|---|---|
| Camera not found | Name in code against web page, link lights | Exact spelling, static IP |
| No tags while driving, fine when parked | Motion blur | Lower exposure |
| Distance wrong by a constant percentage | Tag size, calibration | Recalibrate with a measured board |
| Pose jumps between two places | Ambiguity, single tag | Multi-tag; trig solve; stricter rejection |
| Pose jumps when tags appear | Camera transform or std too small | Test 2 in §58, then std |
| Right on blue, wrong on red | Origin or perspective | `wpiBlue`; blue target perspective, §59.1 |
| All accepted, pose does not move | Timestamp converted twice, or std enormous | Use the generated override |
| Good until the first hit | Mount moved | Stiffer mount, re-measure |
| Slowly gets worse in a match | Coprocessor hot or browning out | Regulator, cooling, FPS in log |
| "Pose not on the floor" rejections | Camera pitch or height | Correct the transform until z ≈ 0 |
| Works in the shop, not at the event | Field map version, lights | Check the map; retune exposure |

**Simulate it.** PhotonVision has a full simulator, so the filter, `DriveToPose` and aiming can be tested without a robot:

```java
VisionSystemSim sim = new VisionSystemSim("main");
sim.addAprilTags(FieldConstants.LAYOUT);
SimCameraProperties props = new SimCameraProperties();
props.setCalibration(1280, 800, Rotation2d.fromDegrees(80));
props.setCalibError(0.25, 0.08);
props.setFPS(30);
props.setAvgLatencyMs(35);
props.setLatencyStdDevMs(5);
sim.addCamera(new PhotonCameraSim(camera, props), robotToCam);
// simulationPeriodic(): give it the TRUE simulated pose, never the estimator's own answer
sim.update(trueSimPose);
```
