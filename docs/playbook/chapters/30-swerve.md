# Part H — Swerve: from generated code to fast and accurate

## 47. Bring-up: prove it before you tune it

**Best method:** Tuner X Swerve Project Generator + CTRE `SwerveDrivetrain`. It runs odometry on its own thread at 250 Hz on the CANivore, handles coupling, and all your repos already use it.
*Why not your own swerve code, YAGSL or a template?* They work, but you would have to maintain the part CTRE already does better on CTRE hardware.

1. Modules pointed forward with a straight edge, bevel gears all the same side (the generator tells you which). Run the encoder offset step.
2. **On blocks:** push the stick forward gently. All four wheels point forward and spin the same way. Then left. Then rotate: the wheels form a circle.
3. Disabled, on the floor: push the robot forward by hand 2 m. Pose X grows by about 2. Push left: Y grows. Turn counter-clockwise: heading grows.
4. Drive a slow 2 m square and return to a tape mark. Error should be a few centimetres.

| Wrong thing you see | Cause |
|---|---|
| One wheel points the wrong way, then "fixes" itself | Offset of that module |
| Wheels fight, robot shudders | One drive motor or side inverted |
| Goes sideways when you push forward | Heading not seeded, or the Pigeon mount orientation |
| Drives fine, pose turns the wrong way | Pigeon yaw sign or mount pose |
| Wheels turn correctly but pose is mirrored | Module X/Y signs in `TunerConstants` |

:::warn
**In all four 2026 repos the drive gains (kP 0.1, kV 0.124), slip current (120 A) and most wheel radii (2.000 in) are still the generator's defaults.** Teleop hides this. Autos and pose estimation do not. §48 is the single most valuable session you can do before the season: about two hours.
:::

## 48. Characterise in this order

Each step uses the result of the one before. Do it on **carpet**, at match weight with bumpers and battery.

### 48.1 Steer gains (10 min)

The defaults (kP 100, kD 0.5, kS 0.1, kV ≈ 2.3–2.7) are normally good. Plot one module's target and actual angle while flicking the stick. Raise kP until a step takes under about 0.1 s with no ringing. If it buzzes at rest, lower kS.

### 48.2 Drive feedforward: kS and kV (20 min)

1. Bind the *translation* SysId routine from `CommandSwerveDrivetrain` to a pit controller. You need about 15 m, or run each test in pieces with smaller voltage.
2. Follow §43. Load the **drive motor** signals. Gains in `TunerConstants` are in volts per **motor** rotation per second, so do not apply the gear ratio.
3. Put kS and kV into `driveGains`. Expect kV near 0.12 and kS around 0.1–0.3 V [[START]].
4. **kP:** drive a square with closed-loop velocity; raise kP until actual wheel speed follows the target within about 0.1 m/s without chatter.

### 48.3 Wheel radius (10 min, repeat every event)

Tread wears. 1 mm of radius on a 2 in wheel is 2% of every distance in every auto.

**Method:** turn the robot slowly on the spot. The gyro knows the true angle, so the wheels' travelled distance reveals the true radius.

```java
/** Spin slowly for several turns, release, read the true wheel radius from the dashboard. */
public class WheelRadiusCommand extends Command {
    private final CommandSwerveDrivetrain drivetrain;
    private final SwerveRequest.RobotCentric spin = new SwerveRequest.RobotCentric();
    private final SlewRateLimiter ramp = new SlewRateLimiter(0.5);
    private final double driveRadiusM = Math.hypot(TunerConstants.FrontLeft.LocationX, TunerConstants.FrontLeft.LocationY);
    private double startYawDeg;
    private final double[] startM = new double[4];

    public WheelRadiusCommand(CommandSwerveDrivetrain drivetrain) {
        this.drivetrain = drivetrain;
        addRequirements(drivetrain);
    }
    @Override public void initialize() {
        ramp.reset(0);
        startYawDeg = drivetrain.getPigeon2().getYaw().getValueAsDouble();        // continuous, does not wrap
        var positions = drivetrain.getState().ModulePositions;
        for (int i = 0; i < 4; i++) startM[i] = positions[i].distanceMeters;
    }
    @Override public void execute() {
        drivetrain.setControl(spin.withRotationalRate(ramp.calculate(1.0)));      // rad/s, slow = no slip
        double gyroRad = Math.toRadians(Math.abs(drivetrain.getPigeon2().getYaw().getValueAsDouble() - startYawDeg));
        double wheelM = 0;
        var positions = drivetrain.getState().ModulePositions;
        for (int i = 0; i < 4; i++) wheelM += Math.abs(positions[i].distanceMeters - startM[i]) / 4.0;
        if (gyroRad > 2 * Math.PI) {                                              // at least one full turn
            double trueRadiusM = TunerConstants.FrontLeft.WheelRadius * (gyroRad * driveRadiusM) / wheelM;
            SmartDashboard.putNumber("Char/WheelRadiusIn", Units.metersToInches(trueRadiusM));
        }
    }
    @Override public void end(boolean interrupted) { drivetrain.setControl(new SwerveRequest.Idle()); }
}
```

Run it 5 turns each direction and average. **Cross-check:** push the robot exactly 5.00 m along a tape. Reported distance ÷ 5.00 should be 1.00 ± 0.01. Your training robot's 1.8563 in [[MEASURED]] differs from the 2.000 in in the other repos by 7%, which is 36 cm over a 5 m path.

### 48.4 Slip current (10 min)

This is the most acceleration your carpet and wheels allow. Above it wheels spin, tread burns, and odometry lies.

1. Front bumper hard against a wall, on carpet, full match weight.
2. Slowly raise drive voltage. Plot drive **stator current** and **wheel velocity**.
3. Current climbs with voltage while velocity is 0. At one point the wheels break loose: velocity jumps and current drops. Read the current just **before** that.
4. Set `kSlipCurrent` a little below it. Stop as soon as it slips, or you burn a hole in the carpet.

### 48.5 Real top speed (5 min)

Drive a long straight at full stick with a normal battery. The flat part of the measured speed is the truth. Put it in `kSpeedAt12Volts` (used for scaling), and about 85–90% of it as the maximum in PathPlanner or Choreo.

### 48.6 Coupling ratio (5 min)

When the steer turns, the drive gear is dragged along. Hold the wheel from rolling, turn the azimuth 3 full turns by hand, read the drive motor rotations: coupling = drive rotations ÷ 3. The generator knows it for standard modules. Check only if odometry shifts when wheels turn on the spot. [[2027]] Phoenix 27 fixes the sign of the coupling, so re-check after migrating.

### 48.7 Write it down

| Value | Where it goes | How often |
|---|---|---|
| Steer/drive gains | `TunerConstants` | Once per robot, or after a module change |
| Wheel radius | `TunerConstants` **and** PathPlanner/Choreo config | Every event |
| Slip current | `TunerConstants.kSlipCurrent` | New tread or carpet type |
| Top speed | `kSpeedAt12Volts`, path config | Once per robot |
| Mass, MOI | PathPlanner/Choreo config (§63) | When mechanisms are added |

## 49. Driver feel

**Goal:** full speed at full stick, precise at small stick, no wheel slip, no surprises.

The best shaping in your repos is `FRC_Training_sujal`: a **circular** deadband with a squared response, then a slew limit.

```java
/** Circular deadband + squared response. Direction is kept, only the length is shaped. */
private static Translation2d shapeStick(double forward, double left) {
    double mag = Math.hypot(forward, left);
    if (mag < DEADBAND) return Translation2d.kZero;
    double scaled = Math.min(1.0, (mag - DEADBAND) / (1.0 - DEADBAND));   // no jump at the edge
    double out = scaled * scaled;                                         // gentle near the centre
    return new Translation2d(forward / mag * out, left / mag * out);
}
```

*Why not a deadband on each axis?* It makes the stick snap to exact forward or sideways and feels like driving on rails.

- **Slew limit:** begin at 12 m/s² [[START]], the training robot's value. Reset the limiter with the current stick value in `beforeStarting`, as that repo does, or the robot lurches when a drive command resumes.
- **Slow mode** on a trigger at 30–50%, and automatic slow when the elevator is up (`SLOW_DRIVE` in the Superstructure branch).
- **Heading hold:** when the rotation stick is centred, hold the last heading with `FieldCentricFacingAngle`. Bumps and defence no longer turn the robot.
- **Zero heading** on one button, and also set it from vision (§58), so drivers rarely need it.
- **Rumble** when a piece is acquired and when a shot is ready.

:::warn
`swerve_mk5n` (`pp_choreo` and `vision_application`) limits teleop to 10% speed (`MaxSpeed = 0.1 * …`) and 15% rotation. Good for first tests, but keep such factors in a named `TEST_SPEED_SCALE` constant with an `Alert`, so nobody meets it in a match.
:::

## 50. Heading and path control

**Heading PID** (`FieldCentricFacingAngle.HeadingController`). Input is radians, output rad/s, so kP 5 means 5 rad/s per radian of error.

1. Use `TurnStepTestCommand` from `photon_vision_v1`. It turns by a fixed step using **only** the gyro, so you tune the drivetrain without vision noise.
2. Raise kP from 3 until a 45° step just overshoots, then back off 20%. Add kD if it still swings. Your repos use 5 (vision robots) and 8 with kD 0.2 (training robot) as working values.
3. Limit the rate with `withMaxAbsRotationalRate`. Too high saturates the wheels while driving.
4. Target perspective: when the target angle comes from field coordinates, set `withTargetDirectionPerspective(TargetDirectionPerspectiveValue.BlueAlliance)`. With the default, aiming is 180° wrong on red. The sticks keep the driver's perspective. [[2027]] `RedAlliance` replaces it.

**Path-following PID** (translation 10, rotation 7 in your repos). These only correct errors; the path's own speeds do the driving. Tune them **after** §48:

1. Set both to 0 and run a straight 3 m path. End error above 10 cm means §48 is not finished. Do not hide it with kP.
2. Translation kP: raise from 3 until corrections are quick without wobble. Rotation the same way.
3. Judge in AdvantageScope with real pose against target pose (§67), never by eye.
