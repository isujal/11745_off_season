# Part F — Setup and the small things

## 30. Which season am I writing for?

Two generations of the control system are in your repos. Mixing advice from them is the easiest way to lose a day, so this book tags everything that differs.

| | [[2026]] | [[2027]] |
|---|---|---|
| Controller | roboRIO | Systemcore. FIRST says teams are required to use it for the 2027 season |
| WPILib | 2026.2.1 stable, Java 17, packages `edu.wpi.first.*` | 2027.1-1.0-beta (19 Dec 2026), Java 25, packages `org.wpilib.*` |
| Phoenix 6 | 26.3.x (4 repos) | 27.0.0-beta-1. No roboRIO support |
| Field origin | Blue corner, +X toward red | **Field centre**, axes turned 180° (see §74) |
| Your code | `11745_off_season`, `photon_vision_v1`, `swerve_mk5n`, `FRC_Training_sujal` | `alpha_testing_2027` |

:::rule
**The rule.** Untagged advice is true for both. Code in this book is [[2026]] unless tagged, because that is what your robots run today. Part N translates it to 2027. Never open a 2026 project with 2027 WPILib or the other way round: import a copy and keep the original.
:::

Numbers in this book carry one of two labels. [[MEASURED]] means it was found on one of your robots and is in your code. [[START]] means it is only a safe place to begin and must be replaced. A number without a label is physics, or a value from official documentation.

## 31. The small things that cause big bugs

### 31.1 Units: pick one per layer and convert once

| Quantity | Phoenix 6 wants | REV default | WPILib geometry wants | Show humans |
|---|---|---|---|---|
| Angle | rotations | rotations | radians (`Rotation2d` hides it) | degrees |
| Angular speed | rotations per second (rps) | RPM | rad/s | RPM or deg/s |
| Distance | rotations of the "mechanism" | rotations | metres | metres |
| Voltage, current, time | V, A, s | V, A, s | V, A, s | V, A, s |

:::good
**Best method.** Put the conversion **inside the motor** with `SensorToMechanismRatio`, so every signal, gain and limit is already in mechanism units. Then the only conversion left in Java is degrees ÷ 360 or RPM ÷ 60, at the edge of the subsystem.
:::

```java
// One rotation of the arm = 47.25 rotations of the motor. After this, position is ARM rotations.
cfg.Feedback.SensorToMechanismRatio = 47.25;

// Elevator: make "one mechanism rotation" equal one METRE of carriage travel.
// metres per motor rotation = (pi * drum diameter * stages) / gearing
double metresPerMotorRot = Math.PI * DRUM_DIAMETER_M * STAGES / GEARING;
cfg.Feedback.SensorToMechanismRatio = 1.0 / metresPerMotorRot;
```

*Why not multiply in Java each loop?* Because gains, soft limits and Motion Magic would still be in motor rotations, and every person reading the code has to remember which is which.

**Put the unit in the name.** `TARGET_DEG`, `kDriveMps`, `heightM`. `FRC_Training_sujal` contains `setIntakeRollerRPM(300)` where the number reaches the motor as rotations per second, which is 60 times faster than the name says. A unit in the name only helps when it is true, so convert inside that method.

**If you change the unit, scale the gains.** Changing the feedback ratio by a factor *k* (new position = old ÷ *k*) means kP, kD, kV and kA all multiply by *k*. kS and kG are plain volts and do not change. Cruise, acceleration, jerk, soft limits, setpoints and tolerances all divide by *k*.

### 31.2 Signs and directions

- Positive rotation is **counter-clockwise seen from above** (heading), everywhere in WPILib.
- Robot frame: **+X forward, +Y left, +Z up**. A stick pushed forward reads **negative** Y, and pushed left reads negative X. That is why every drive line has minus signs.
- Choose positive = "up / out / shooting" for every mechanism, set it once with `MotorOutput.Inverted`, and never put a minus sign anywhere else.
- PhotonVision `getYaw()` is positive to the **right**. Limelight `tx` is positive to the right. WPILib angles are positive to the **left**. Flip exactly once, where the value enters your code.

!FIG:frames

:::warn
**Limelight is the odd one.** Limelight's robot space is X forward, **Y right**, Z up. PhotonVision and WPILib use Y **left**. In `swerve_mk5n` (`vision_application`) the comment says `CAM_SIDE_M` is positive to the left. It is harmless today only because the value is 0. If you mount the camera off-centre, enter a positive number for *right*.
:::

### 31.3 Angles wrap

`179°` and `-179°` are 2° apart, but subtraction says 358°.

```java
double error = target.minus(current).getDegrees();               // Rotation2d wraps for you: best
double err2  = MathUtil.angleModulus(targetRad - currentRad);     // raw radians -> -pi..pi
headingPid.enableContinuousInput(-Math.PI, Math.PI);              // any heading PID needs this
cfg.ClosedLoopGeneral.ContinuousWrap = true;                      // TalonFX: only for things that spin freely
```

Use `ContinuousWrap` on steer motors only. An arm, hood or a turret with cables must **not** wrap: it would take the short way through its hard stop.

### 31.4 Field coordinates [[2026]]

Everything on the field is stored in **blue-origin** coordinates: (0, 0) is the blue-side corner, +X runs toward the red wall. Heading 0° faces red. Store blue poses only and flip at the moment of use.

```java
public static boolean isRed() {
    return DriverStation.getAlliance().orElse(Alliance.Blue) == Alliance.Red;   // empty until DS/FMS connects
}
public static Pose2d allianceFlip(Pose2d bluePose) {
    return isRed() ? FlippingUtil.flipFieldPose(bluePose) : bluePose;
}
```

- Read the alliance **when the command starts**, never in a constructor. At boot it is empty and you silently get blue forever.
- Get the field size from `AprilTagFieldLayout.getFieldLength()` and `getFieldWidth()`. `FRC_Training_sujal` has 16.54 × 8.07 typed in by hand with a "verify" note; `FieldConstants.LAYOUT` in `swerve_mk5n` is the version to copy.
- In some games the red half is a **mirror** of the blue half, in others it is **rotated** by 180°. Let PathPlanner's `FlippingUtil` handle it; do not hand-write `16.54 - x`.

### 31.5 Java you need, and the traps

| Pattern | Use it for | Trap |
|---|---|---|
| `() -> arm.getDeg()` (supplier) | A value read **later**, every time | `arm.moveTo(getDeg())` reads it once at boot |
| `private final` | Every motor, request and sensor | A `new` inside `periodic()` creates garbage each loop |
| `enum` with fields | Poses, modes, levels | Comparing strings instead |
| `record` | Small bundles of results (`VisionPose`, `ShotSolution`) | — |
| `Optional` | "Camera may see nothing", alliance | Calling `.get()` without `isPresent()` crashes the robot |
| Reused control request | `private final VelocityVoltage req = …;` then `req.withVelocity(x)` | Sharing one request object between two motors |

An uncaught exception restarts the robot code: about 10–30 seconds dead in a match. Guard anything that reads files, NetworkTables or `Optional`.

### 31.6 Which language feature for which delay

| I want… | Write | Never |
|---|---|---|
| Wait for something to be true | `Commands.waitUntil(cond)` | `while (!cond) {}` |
| Ignore flicker | `trigger.debounce(0.05)` | a counter in `periodic()` |
| Limit how fast a number changes | `SlewRateLimiter` | your own maths |
| Time a thing | `Timer` | `System.currentTimeMillis()` |

## 32. New project from zero [[2026]]

**When:** kickoff day, or a test robot. **Time:** about an hour the first time.

1. **Install the WPILib release for the season** (not only VS Code). It brings its own VS Code, JDK, AdvantageScope, Elastic and Glass. Install the FRC Game Tools (Driver Station) and Phoenix Tuner X.
2. **Update hardware first.** roboRIO image, radio firmware, then every CTRE/REV device to the season's firmware with Tuner X / REV Hardware Client. Code and firmware from different years is the most common "nothing moves".
3. **Generate the swerve project** in Tuner X → *Swerve Project Generator*. Let it create the project; it produces `TunerConstants.java`, `CommandSwerveDrivetrain.java` and `Telemetry.java`. Never edit gains elsewhere: those files are the single source.
4. **Set the team number** in `.wpilib/wpilib_preferences.json`. Your repos currently hold three different numbers (11745, 7762, 9609). A wrong number gives "robot not found" at deploy.
5. **Add vendor libraries** from the WPILib panel → *Manage Vendor Libraries → Install new (online)*: Phoenix 6, PathPlannerLib **or** ChoreoLib, PhotonLib if used, REVLib if used. Commit the `vendordeps/*.json` files.
6. **Copy the team skeleton:** Superstructure, `HardStopHomingCommand`, `RobotHealth`, `FieldConstants`, `Vision`, tuning classes, `AutoFilesTest` (Appendix C says where each lives).
7. **First build:** `./gradlew build`. Fix everything before touching the robot.
8. **First deploy** over USB: `./gradlew deploy`. Open the Driver Station and check *Robot Code* is green and the console is clean.
9. **Commit, tag `v0-skeleton`, push.**

```bash
./gradlew build            # compile + unit tests. Run before every push
./gradlew deploy           # build and send to the robot
./gradlew simulateJava     # run on the laptop
./gradlew test             # only the tests
./gradlew build --offline  # at an event with no internet (after one online build)
```

:::warn
**Pin the versions.** Your repos use slightly different vendordeps (`Phoenix6-frc2026-latest` in some, `26.3.0` in another). A file that says "latest" can change between two laptops. Pick one exact version, use it in all robots, and only move between events. Read the changelog first: 26.3.1, for example, fixes a rare 16-rotation position jump.
:::

**Folder and naming conventions.** Follow §4. Add: constants `UPPER_CASE` or `kName` (one style per project), commands read like verbs (`moveTo`, `spinUp`), Triggers read like facts (`atSpeed`, `hasPiece`), dashboard keys `Mechanism/ValueUnit` (`Elevator/HeightM`).

## 33. CAN, IDs and first power-on

### 33.1 ID plan (write it before wiring)

Your IDs differ in every repo, and in `swerve_mk5n` the comments in `Shooter.java` (54, 53, 55, 56) no longer match the code (49, 48, 50, 51). Use one plan for every robot from now on:

| Range | Devices | Pattern |
|---|---|---|
| 1–4 | Front-left drive, steer, CANcoder | x1 drive, x2 steer, x3 encoder |
| 11–13 / 21–23 / 31–33 | Front-right / back-left / back-right | same last digit = same job |
| 2 on another device type | Pigeon | IDs may repeat across **different** device types, but avoid it |
| 40–49 | First mechanism group (shooter) | leader ends in 0 |
| 50–59 | Second group (intake, indexer) | leader ends in 0 |
| 60–69 | Climber, extras | leader ends in 0 |

**Name every device** in Tuner X with its job ("FL Drive"), put a printed label on it, and keep the table in `Constants.java`.

### 33.2 Wiring rules that software people must check

1. **One line, no star.** CAN runs in and out of each device. Keep branches short.
2. **120 Ω at both ends only.** With power off, measure between CAN-H and CAN-L: about **60 Ω** is right. About 120 Ω means one terminator or a break. Much below 60 Ω means too many terminators or a short.
3. Swerve and Pigeon go on the **CANivore**. It is CAN FD, and it gives CTRE's swerve 250 Hz odometry instead of 100 Hz on normal CAN 2.0.
4. Tug every connector. An intermittent CAN crimp looks exactly like a software bug.

### 33.3 First power-on of any motor (do it in this order)

:::rule
Robot on blocks, one hand on the disable key, `Enter` = disable, `Space` = E-stop.
:::

1. Tuner X: device appears, right ID, right firmware, right name. *Blink* it and look at the actual motor.
2. **Set current limits before motion** (§42).
3. Disabled: turn the mechanism **by hand** in the direction you call positive. The position must increase. If not, flip `Inverted`.
4. Enable with **1 V** (`VoltageOut`). It must move in the positive direction. If position and voltage disagree, stop: closed loop would run away at full power.
5. Followers: command 1 V and read stator current of leader and follower. They should be similar. One at zero, or both high with no motion, means they fight: flip `MotorAlignmentValue`.
6. Check the ratio: turn the mechanism exactly one rotation (or lift exactly 0.500 m) and read the position. Fix the ratio until it agrees within 1%.
7. Set soft limits and test them at 1 V by driving into each.
8. Only now start tuning (Part G).

### 33.4 Config that always sticks

A config call can fail when the bus is busy at boot, and it fails quietly. `Arm.java` and `Elevator.java` already retry; make it a shared helper.

```java
/** Applies a config up to 5 times and shouts if it never worked. Call only from constructors. */
public static void applyConfig(TalonFX motor, TalonFXConfiguration cfg, String name) {
    StatusCode status = StatusCode.StatusCodeNotInitialized;
    for (int i = 0; i < 5 && !status.isOK(); i++) {
        status = motor.getConfigurator().apply(cfg, 0.25);
    }
    if (!status.isOK()) {
        DriverStation.reportError(name + " config failed: " + status, false);
    }
}
```

Always start from a fresh `new TalonFXConfiguration()` and apply the **whole** object. That resets anything a previous code version or a Tuner X click left behind, so a swapped spare motor behaves the same.

### 33.5 CAN traffic

- Raise only what you use: `BaseStatusSignal.setUpdateFrequencyForAll(100, position, velocity, voltage, current)`, then `motor.optimizeBusUtilization()` to slow the rest.
- `refreshAll(...)` **once** per loop per subsystem, then read values. Calling `getPosition()` in ten places costs ten refreshes and gives ten slightly different numbers.
- Followers need the leader's duty-cycle, voltage and torque-current signals. Do not optimise those away on a leader.
- Keep utilisation under about 70% on each bus and log it (`RobotHealth` does).

## 34. Sensors: which one, where

| Need | Best choice | Why it wins | Runner-up |
|---|---|---|---|
| Arm, wrist, turret angle after power-up | CANcoder 1:1 on the joint + `FusedCANcoder` | Absolute, no homing, and removes gearbox backlash from the reading | Hard-stop homing (§6.3) |
| Elevator height | Motor encoder + homing at the bottom | Nothing to break; the bottom is always there | CANrange on the carriage |
| Hood with small travel | Hard-stop homing | Your measured recipe already works | CANcoder |
| Game piece in the robot | CANrange or beam break | Fast and does not depend on colour | Stator current |
| Heading | Pigeon 2 near robot centre, rigid mount | Low drift, on the CANivore with the swerve | — |

:::warn
**`FusedCANcoder` needs a Phoenix Pro licence on the motor.** Without it the device reports a licence fault and falls back to using the remote sensor directly. That works, but the mechanism may feel different. Decide deliberately: licensed → `FusedCANcoder`; unlicensed → `RemoteCANcoder`, and use lower kP because the remote signal is slower. Look for *UsingFusedCANcoderWhileUnlicensed* in Tuner X.
:::

**CANcoder setup, step by step**

1. Mount the magnet centred and at the distance in the manual. Tuner X must show magnet health green for the full travel.
2. Move the mechanism to a position you can repeat exactly. For an arm use **horizontal**, because kG depends on it (§40).
3. Read the absolute position with offset 0. Set `MagnetOffset` to minus that reading, plus the true angle in rotations.
4. Set `AbsoluteSensorDiscontinuityPoint` so the wrap happens where the arm can never be. For −30° to 210° travel use a point around 0.75 rotations.
5. In the motor: `FeedbackRemoteSensorID`, `FeedbackSensorSource`, `RotorToSensorRatio` = motor to CANcoder, `SensorToMechanismRatio` = CANcoder to mechanism (1.0 when on the joint).
6. Power-cycle three times in different positions and confirm the reading is right every time.

```java
CANcoderConfiguration enc = new CANcoderConfiguration();
enc.MagnetSensor.SensorDirection = SensorDirectionValue.CounterClockwise_Positive;
enc.MagnetSensor.MagnetOffset = ARM_OFFSET_ROT;                       // measured in step 3
enc.MagnetSensor.AbsoluteSensorDiscontinuityPoint = 0.75;
encoder.getConfigurator().apply(enc);

cfg.Feedback.FeedbackRemoteSensorID = encoder.getDeviceID();
cfg.Feedback.FeedbackSensorSource = FeedbackSensorSourceValue.FusedCANcoder;
cfg.Feedback.RotorToSensorRatio = 47.25;
cfg.Feedback.SensorToMechanismRatio = 1.0;
```

**Pigeon.** Mount flat, away from the edge, on something stiff. Do not move the robot for a few seconds after power-on. Check drift: still for 60 s, heading should change well under 1°. Then turn the robot 10 full turns by hand against a wall and see that it returns to the same heading.
