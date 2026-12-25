# Part G — Control and tuning, step by step

## 35. Control in plain words

### 35.1 What the motor does 1000 times per second

```text
volts = kS · direction        beat friction
      + kG (· cos θ for arms)  hold against gravity
      + kV · target speed      keep the speed
      + kA · target accel      change the speed
      + kP · error             fix what is left
      + kD · (error speed)     calm it down
```

The first four lines are **feedforward**: volts you can predict. The last two are **feedback**: a reaction to a mistake that already happened. Get the first four right and the mechanism is already 90% on target before kP does anything. That is why the order below never changes.

### 35.2 Every gain with its unit

Units are for Phoenix 6 **voltage** requests, after `SensorToMechanismRatio`. "rot" is a mechanism rotation (or a metre, if you set the ratio that way).

| Gain | Unit | Physical meaning | Too low looks like | Too high looks like |
|---|---|---|---|---|
| kS | V | Voltage that just starts motion | Stops slightly short | Buzzes around the target |
| kG | V | Voltage that holds still against gravity | Sags | Creeps up |
| kV | V per rot/s | 12 ÷ free speed | Lags behind the profile; flywheel settles low | Runs ahead; flywheel settles high |
| kA | V per rot/s² | Extra volts to accelerate | Late at the start of each move | Jumps at the start |
| kP | V per rot of error (position) or per rot/s (velocity) | Stiffness | Soft, slow to finish | Overshoot, oscillation |
| kI | — | Adds up old error | — | Slow large oscillation. **Leave at 0** |
| kD | V per rot/s of error | Damping | Overshoot stays | Buzz, hot motor |

:::good
**Why kI stays 0.** A constant leftover error means kS or kG is wrong. Fixing that is instant and safe. kI hides it, then overshoots after the mechanism has been blocked or held.
:::

### 35.3 Calculate before you measure

A calculated value tells you when a measurement is nonsense. Motor constants from WPILib's motor models:

| Motor | Free speed | Stall torque | Stall current |
|---|---|---|---|
| Kraken X60 (FOC off / on) | 6000 / 5800 RPM | 7.09 / 9.37 N·m | 366 / 483 A |
| Kraken X44 (FOC off / on) | 7758 / 7368 RPM | 4.11 / 5.01 N·m | 279 / 329 A |
| Falcon 500 (FOC off / on) | 6380 / 6080 RPM | 4.69 / 5.84 N·m | 257 / 304 A |
| Minion | 7704 RPM | 3.17 N·m | 211 A |
| NEO Vortex | 6784 RPM | 3.60 N·m | 211 A |

- **kV** = 12 ÷ (free RPM ÷ 60 ÷ gearing).
  *Your arm:* 47.25:1. With an X60 that is 5.67; with an X44, 4.38. The measured 4.387 [[MEASURED]] matches an X44 almost exactly, which is a good sanity check of both the motor and the ratio.
- **kG** (elevator) = 12 × (mass × 9.81 × drum radius ÷ gearing ÷ number of motors) ÷ stall torque.
- **kG** (arm) = 12 × (mass × 9.81 × distance to centre of mass ÷ gearing ÷ motors) ÷ stall torque, at horizontal.
- **Highest usable cruise** ≈ (10 V − kS − kG) ÷ kV. Keeping 2 V back leaves room for kP and a tired battery.
- **Does it even reach cruise?** Peak speed of a short move is √(distance × acceleration). If that is below cruise, cruise does nothing.

:::warn
**Worked example from `Arm.java`.** `CRUISE_VELOCITY = 70` arm rot/s, but the arm can do about 12 ÷ 4.387 = **2.7 rot/s**. The limit is therefore not protecting anything. For the full 0–209° move at `ACCELERATION = 12`, the profile asks for √(0.58 × 12) = 2.6 rot/s in the middle. That needs about 11.7 V with kS, so on a weak battery the arm falls behind the profile and then overshoots. Set cruise to **2.0** [[START]] and check the graph again.
:::

### 35.4 Which control request

| Mechanism | Use | Why the others lost |
|---|---|---|
| Elevator, arm, wrist, hood, turret, climber | **`MotionMagicVoltage`** | Plain `PositionVoltage` slams to the target at full power. `MotionMagicDutyCycle` changes strength with battery voltage. A profile on the roboRIO runs 20 times slower |
| Flywheel | **`VelocityVoltage`** | Duty cycle drifts with the battery. Bang-bang control wastes current |
| Rollers | **`VoltageOut`** | Simple, no tuning. Use velocity only if the feed rate must be exact |
| Swerve drive in autos | Closed-loop `Velocity` | Open loop cannot follow a path precisely |
| Swerve drive in teleop | `OpenLoopVoltage` | Feels natural, no wheel chatter |

`TorqueCurrentFOC` is technically nicer (no kV needed, and CTRE calls it the easiest to tune) but needs a Phoenix Pro licence on each motor and all gains change unit to amps. Use Voltage as the team standard, so every robot, spare motor and simulation behaves the same.

:::warn
**Fix in your code:** `Hood.java` (`swerve_mk5n`, `vision_application`) and the intake pivot use `MotionMagicDutyCycle`. With kP 0.8 in duty cycle, the hood is about 10% weaker at 10.8 V than at 12 V, exactly when four flywheels are pulling the battery down. Change to `MotionMagicVoltage` and multiply every gain by 12: kP 0.8 → **9.6** [[START]]. Then add kS and kV, which are missing.
:::

## 36. The universal tuning procedure

This is the order for **every** mechanism. The chapters after it only add what is special.

:::rule
**Before you touch a gain:** mechanism moves freely by hand · ratio verified (§33.3) · direction verified · current limits on · soft limits on · battery above 12.3 V · AdvantageScope graph open with *target*, *profile reference*, *actual*, *volts*, *stator current*.
:::

| Step | Do | Stop when | Write down |
|---|---|---|---|
| 1 | All gains 0 | — | — |
| 2 | **kG and kS together:** raise volts slowly until it just moves up (V_up), lower until it just moves down (V_down) | Motion starts, not runs | kG = (V_up + V_down) ÷ 2, kS = (V_up − V_down) ÷ 2 |
| 3 | **kV:** run at 2, 4, 6, 8 V, note steady speed | 3 or more points on a line | Slope of volts against speed |
| 4 | Profile: cruise = 50% of maximum, accel = 2 × cruise | — | — |
| 5 | Run a medium move with **kP = 0** | Actual follows the reference with only a small lag | Fix kV/kS now, not later |
| 6 | **kP:** double until it overshoots or rings, then use 60% of that | Reaches the target in one clean motion | kP |
| 7 | **kD:** only if step 6 left overshoot. Start near kP ÷ 50 | No overshoot, no buzz | kD |
| 8 | Raise cruise to 80% of maximum, then acceleration in +25% steps | Voltage peaks at about 10 V, or current hits the limit | cruise, accel |
| 9 | Jerk = 10 × accel (0 = off) | Frame stops shaking | jerk |
| 10 | Repeat with the game piece, low battery, and warm motors | Still inside tolerance | Commit with the numbers |

**kA** stays 0 for most mechanisms. Add it last, only if step 5 shows a lag exactly during acceleration.

**What good looks like:** *actual* sits on *reference* the whole way, the error is a small bump at the start and end, voltage is smooth, and the target is reached within tolerance without crossing it.

!FIG:responses

### 36.1 Make the numbers live

Redeploying for each kP takes a minute; a live value takes a second. Use the team's tuning classes (§25b) or the generic test bench (§45). The essential part is small:

```java
private void applyGainsIfChanged() {                       // call from periodic(), only in tuning mode
    double p = SmartDashboard.getNumber("Arm/kP", kP);
    double d = SmartDashboard.getNumber("Arm/kD", kD);
    if (p != liveP || d != liveD) {                        // send only when something changed
        liveP = p;
        liveD = d;
        slot0.kP = p;
        slot0.kD = d;
        motor.getConfigurator().apply(slot0);              // small group, not the whole config
    }
}
```

When finished: copy the values into the constants, turn tuning mode **off**, deploy, and test once more. A dashboard value that never reached the code disappears at the next reboot.

:::warn
On `main` in `11745_off_season`, `ELEVATOR_TUNING_MODE` and `ARM_TUNING_MODE` are both `true`. Correct in the workshop, wrong at an event. Add an `Alert` that stays on the dashboard while either is on.
:::

## 37. Flywheel

**When:** shooters, and any wheel whose speed decides where the piece goes.

**Steps**

1. Neutral mode **Coast**. `SensorToMechanismRatio` = motor rotations per wheel rotation. Gains in V per wheel rps.
2. No game piece. Run 2, 4, 6, 8, 10 V. Wait for a steady speed each time. Plot volts against rps: the slope is **kV**, the offset is **kS**.
3. Command the shot speed with only kS and kV. It should settle within about 2%. If it settles low, raise kV slightly.
4. Add **kP** until recovery after a shot is as fast as possible without overshooting by more than your tolerance.
5. Shoot ten pieces. Log rps. Look at three numbers: spin-up time, dip per shot, recovery time.
6. Set the at-speed tolerance from the **result on the target**, not from what looks neat. Widen it until shots start missing, then come back 30%.

**Values in your code** (`swerve_mk5n`, `Shooter.java`): kS 0.25, kV 0.1, kP 0.4, target 1500 RPM, tolerance 100 RPM. With FOC enabled a 1:1 X60 has kV = 12 ÷ 96.7 = 0.124, so 0.1 is about 20% low, and kP is quietly making up the difference. Redo step 2 before the season.

:::warn
**kA does nothing in a plain `VelocityVoltage` request** unless you also give it an acceleration. The `kA = 0.09` in `Shooter.java` has no effect today. If it did, a 100 rps/s ramp would add 9 V. Remove it, or switch to `MotionMagicVelocityVoltage` with a sensible measured kA.
:::

**Faster spin-up, best to worst return:** idle at 40–60% speed between shots → raise the stator limit → more inertia (smaller dip, but slower spin-up) → more motors.

**Never** brake a flywheel to a stop between shots, and never command 0 rps in closed loop: use `CoastOut` or `NeutralOut`.

## 38. Rollers, intakes and indexers

**Best method:** `VoltageOut` with a stator limit, plus a sensor that ends the command. No PID.

1. Choose the voltage by testing with real game pieces: start at 4 V [[START]], raise until pickup is reliable while driving **at** the piece at half speed. Roller surface speed should be about twice the robot's intake driving speed, so the piece is pulled in, not pushed away.
2. Stator limit: high enough to grab, low enough that a jam does not burn the belt. Begin at 40 A [[START]].
3. Log stator current with and without a piece. If the two are clearly apart, set a backup detector halfway between them.
4. Hand-off between rollers: the receiving roller runs slightly **faster** than the giving one, so pieces separate instead of bunching.
5. Use closed-loop velocity only for an indexer that must feed at a constant rate into a shooter. Then tune it like a flywheel.

**Common failures.** Piece bounces out: too fast at the end; add a slower last stage or stop on the sensor. Works on the bench but not on the robot: battery sag; compare applied voltage in the log. Current detector triggers at start: ignore the first 0.2 s.

## 39. Elevator

**When:** anything that moves straight and holds. Full click-by-click dashboard version: `docs/Elevator_Tuning_Guide.pdf`.

**Set up**

- `GravityTypeValue.Elevator_Static`, brake mode, follower `Opposed` or `Aligned` checked by current (§33.3).
- Two-stage cascade: the carriage moves twice as far as the first stage. Do not calculate and trust: lift the carriage a measured 0.500 m and compute the ratio from the motor rotations.
- Soft limits 1–2 cm inside each hard stop. Home at the bottom (§6.3).

**Tune**

1. kG and kS (§36 step 2). Test at a **middle** height. Repeat near the top: a cascade carries different weight in different stages, so expect a small change and use the average.
2. Let go at the middle with only kG active. It must hold still. If it drifts, fix kG before anything else.
3. kV at 2, 3, 4 V. Keep moves short and stop well before the ends.
4. kP. Your 1.3 V per motor rotation [[MEASURED]] is a good reference if you keep motor rotations. In metres it becomes 1.3 × (motor rotations per metre).
5. Raise cruise and acceleration last.

**What your numbers say** (`Elevator.java`, motor rotations): kG 0.19, kS 0.2, kV 0.1136, cruise 85, accel 150 [[MEASURED]]. At cruise the feedforward is 0.1136 × 85 + 0.39 = **10.0 V**, right at the healthy limit. But the longest normal move (3 → 25 rotations) peaks at √(22 × 150) = 57 rps, so cruise is never reached. **To make this elevator faster, raise acceleration, not cruise.** The move takes about 2 × √(22 ÷ 150) = 0.77 s today; at accel 250 it would be about 0.6 s, if the current limit allows.

**Common failures**

| Symptom | Cause | Fix |
|---|---|---|
| Sags after arriving | kG low, or coast mode | Redo step 2; brake mode |
| Slams at the bottom | Homing or soft limit wrong | Home, then soft limit; stow slightly above the stop |
| One side leads, racks | Follower direction or a loose belt | Compare leader and follower current |
| Fine empty, sags with piece | kG only for empty | Use the average, or add a second slot for "holding piece" |
| Robot tips | Full-speed driving with elevator up | Limit drive speed and acceleration by height (§12) |

## 40. Arm

**When:** anything that rotates against gravity. Full version: `docs/Arm_Tuning_Guide.pdf`.

**The one thing that matters most:** kG is multiplied by cos(angle), so the controller must know where **horizontal** is. Position 0 must mean "arm horizontal", or you must tell Phoenix the offset.

1. Put a level on the arm. The balanced direction is the line from pivot to **centre of mass**, which is not always the tube itself.
2. Read the angle. With an absolute encoder, set the offset so this reads 0. With homing from a stop, that reading is `HORIZONTAL_DEG`.
3. In code use `GravityType = Arm_Cosine`, and `GravityArmPositionOffset` when zero is not horizontal.
4. Check it: apply kG only and let go at horizontal, 45° up, straight up, and 45° down. It should float at **all four**. If it holds at horizontal but drifts at 45°, the offset is wrong. If it drifts the same way everywhere, kG is wrong.

:::warn
**Open item on the 11745 arm:** `HORIZONTAL_DEG` is still 0.0, meaning "0 = horizontal", which has not been confirmed after the switch to hard-stop homing. kG is only 0.028, so the error is small now, but it grows with any weight added to the end. Measure it before adding a gripper.
:::

**Then** kS and kG near horizontal (§36), kV at several voltages, kP, and the profile. Your values: kS 0.257, kG 0.028, kV 4.387, kP 210, kD 0 [[MEASURED]]. kP 210 sounds huge only because the unit is volts per full arm rotation: 1° of error gives 0.58 V.

**Backlash.** If the arm can be rocked by hand with the motor holding, the motor encoder cannot see it. kP will not fix it. Fit a CANcoder on the joint and lower kP until it stops hunting.

**Long arms:** use jerk, and move the arm only when the elevator has cleared (§9.3).

## 41. Hood, turret, wrist, climber

**Hood** — small travel, high gearing. Gravity is minor, so kS matters most. Tolerance: find the angle change that moves the shot by half the opening at your longest range, and use half of it. Home on the first enable, not at every teleop start: `swerve_mk5n` homes at every teleop start, which costs up to a second of shooting right when teleop begins.

**Turret** — position control in degrees, `ContinuousWrap` **off**. Choose the equivalent angle inside the cable limits:

```java
/** Best angle equal to 'wanted' (mod 360) that stays inside the cable limits. Prefers the shortest move. */
public static double bestTurretAngle(double wantedDeg, double currentDeg, double minDeg, double maxDeg) {
    double best = Double.NaN;
    for (int turns = -2; turns <= 2; turns++) {
        double option = wantedDeg + 360.0 * turns;
        if (option < minDeg || option > maxDeg) {
            continue;
        }
        if (Double.isNaN(best) || Math.abs(option - currentDeg) < Math.abs(best - currentDeg)) {
            best = option;
        }
    }
    return Double.isNaN(best) ? MathUtil.clamp(wantedDeg, minDeg, maxDeg) : best;
}
```

Add the robot's turn rate as a velocity feedforward (`request.withVelocity(...)` on `PositionVoltage`, or a voltage `FeedForward` on Motion Magic), or the turret lags whenever the robot spins.

**Wrist on an arm** — gravity depends on arm angle **plus** wrist angle, which the motor does not know. Compute it in code and pass it as `withFeedForward(kG * Math.cos(armRad + wristRad))` with the slot's own kG set to 0. For a light wrist, ignore it and rely on kP.

**Climber** — high gearing, brake mode, soft limits, supply limit suited to a long pull, plus a ratchet or non-backdrivable gearing. Two speeds are enough: voltage up, voltage down. Put it behind an endgame condition or a two-button chord.

## 42. Current limits and brownouts

- **Stator limit** = torque limit. Protects mechanisms, stops wheel slip, limits heat. Always set.
- **Supply limit** = battery limit. Protects breakers and stops brownouts. Set on everything that runs long.

| Mechanism | Stator [[START]] | Supply [[START]] | Set it for real by |
|---|---|---|---|
| Swerve drive | Slip current (§48.4) | 60–70 A | Measuring slip |
| Swerve steer | 60 A | 30 A | Rarely needs change |
| Elevator (2 motors) | 60 A | 40 A | Lowest value that still meets the profile |
| Arm, wrist, hood | 40 A | 30 A | Same |
| Flywheel | 80 A | 40 A | Spin-up time against battery dip |
| Intake roller | 40 A | 30 A | Grabs without burning on a jam |

**Method to find the right value:** run the hardest real move, look at the current graph, set the limit about 20% above the peak it needs. If the mechanism is already limited and still fast enough, leave it.

**Brownout.** The roboRIO 2 starts cutting outputs at 6.75 V, the roboRIO 1 at 6.3 V. Log battery voltage and total current. If it dips below 8 V, reduce supply limits in this order: drive acceleration → flywheel → everything else. Compare batteries before blaming code: an old battery with high internal resistance browns out with settings that are fine on a new one.

:::warn
**2027 draft rules** say "don't heat or cool ROBOT components to gain an advantage" will apply (aimed at breakers and batteries). Set limits that work without cooling them. The game manual decides.
:::

## 43. SysId: when and how

**When:** drivetrain, flywheels, and anything you want fast and repeatable. For a small arm or hood, the hand method in §36 is quicker and accurate enough.

**Settings used by CTRE's templates:** ramp 1 V/s, step 4 V, timeout 10 s. Use a 7 V step for an unloaded flywheel if you have room; use 2–3 V for a short elevator.

```java
private final SysIdRoutine sysId = new SysIdRoutine(
    new SysIdRoutine.Config(
        Volts.of(1).per(Second),                 // ramp rate
        Volts.of(4),                             // step voltage: smaller for short travel
        Seconds.of(10),
        state -> SignalLogger.writeString("SysIdArm_State", state.toString())),
    new SysIdRoutine.Mechanism(
        volts -> motor.setControl(voltageRequest.withOutput(volts.in(Volts))),
        null,                                    // the hoot log records the motor for us
        this));

public Command sysIdQuasistatic(SysIdRoutine.Direction d) { return sysId.quasistatic(d); }
public Command sysIdDynamic(SysIdRoutine.Direction d)     { return sysId.dynamic(d); }
```

**Steps**

1. Put the four tests on a **pit controller**, held to run, so releasing stops the motor.
2. Raise signal rates: position, velocity and motor voltage at 250 Hz.
3. `SignalLogger.start()`. Run each test **once**, in one log: quasistatic forward, quasistatic reverse, dynamic forward, dynamic reverse. For limited travel, end each command `.until(nearSoftLimit)`.
4. `SignalLogger.stop()`. Get the hoot file with Tuner X and convert it to `.wpilog`.
5. WPILib SysId tool: load the log, choose the test state and the motor's **Position, Velocity, MotorVoltage**, set the mechanism type (Simple, Elevator, Arm). Units must be rotations.
6. Check the fit before believing it: R² above 0.99 for kV; the plots should show points on the line. A bad fit is usually wheel slip, hitting an end, or the wrong signal.
7. Copy kS, kV, kA, kG. Then tune kP by hand on the robot. SysId's kP suggestion is a guess about delays it does not know.

:::good
**A log-only shortcut.** Drive a normal practice match with voltage and velocity logged. Plot volts against speed for the steady parts. The slope is kV. If it disagrees with your constant by more than 5%, something changed: wheel wear, a dragging module, or a wrong ratio.
:::

## 44. REV motors: the same ideas, different names

Use this when a mechanism has a SPARK MAX or SPARK Flex. The order in §36 is unchanged. [[2026]]

| Idea | CTRE (TalonFX) | REV (SPARK) |
|---|---|---|
| Position with a profile | `MotionMagicVoltage` | `ControlType.kMAXMotionPositionControl` |
| Speed control | `VelocityVoltage` | `ControlType.kVelocity` or `kMAXMotionVelocityControl` |
| Plain volts | `VoltageOut` | `ControlType.kVoltage` |
| Units | rotations, rps | **rotations, RPM** (or your conversion factor) |
| Mechanism ratio | `SensorToMechanismRatio` | `encoder.positionConversionFactor`, `velocityConversionFactor` |
| Gravity | `kG` + `GravityType` | `kG` (elevator) **or** `kCos` (arm), never both |
| Torque limit | Stator current limit | `smartCurrentLimit` |
| Followers | `setControl(new Follower(...))` | `config.follow(leader, inverted)` |
| Tool | Phoenix Tuner X | REV Hardware Client |

```java
private final SparkFlex motor = new SparkFlex(41, MotorType.kBrushless);
private final SparkClosedLoopController controller = motor.getClosedLoopController();
private final RelativeEncoder encoder = motor.getEncoder();

public RevElevator() {
    SparkFlexConfig cfg = new SparkFlexConfig();
    cfg.idleMode(IdleMode.kBrake).smartCurrentLimit(60);
    cfg.encoder.positionConversionFactor(METRES_PER_MOTOR_ROT)            // metres
               .velocityConversionFactor(METRES_PER_MOTOR_ROT / 60.0);    // RPM -> metres per second
    cfg.closedLoop.pid(kP, 0, kD).outputRange(-1, 1);
    cfg.closedLoop.feedForward.kS(kS).kV(kV).kA(0).kG(kG);               // volts, V per (m/s)
    cfg.closedLoop.maxMotion.cruiseVelocity(1.5).maxAcceleration(4.0).allowedProfileError(0.02);
    cfg.softLimit.forwardSoftLimit(1.20).forwardSoftLimitEnabled(true)
                 .reverseSoftLimit(0.01).reverseSoftLimitEnabled(true);
    motor.configure(cfg, ResetMode.kResetSafeParameters, PersistMode.kPersistParameters);
}

private void setHeight(double metres) {
    controller.setSetpoint(metres, ControlType.kMAXMotionPositionControl);
}
```

**Differences that bite**

- **kP output is duty cycle on SPARK**, not volts: kP 0.01 means 1% output per unit of error. The feedforward gains are in volts. Start kP at 0.01 [[START]] and double.
- `allowedProfileError` is not the "at target" tolerance. If the mechanism falls further behind than this, MAXMotion re-plans, which looks like stuttering. Make it generous, then fix the feedforward.
- For an arm with `kCos`, the sensor must read zero at horizontal, with `kCosRatio` converting your unit to rotations.
- Use `kResetSafeParameters` in constructors, so a swapped spare starts clean. For live tuning use `kNoResetSafeParameters` and `kNoPersistParameters`: persisting each change wears out the flash.
- [[2027]] REVLib 2027 alpha notes say conversion factors are **removed** and constructors take a CAN port. Keep unit conversion in one method, so only that method changes.

**CTRE or REV?** For mechanisms you already own, use what you have. If buying: Kraken with Phoenix 6 for drive, shooter, elevator and arm, because your tuning tools, homing command, health page and logs all speak TalonFX already. One ecosystem beats a slightly better motor.

## 45. Test bench and motor QC (already built, use them)

**Before a motor goes on the robot:** branch `motor_validation` of `FRC_Training_sujal`. Set `kMotorValidationMode = true`, clamp the bare motor, press A. Twelve checks in 4–5 minutes end in READY TO MOUNT, CHECK or REJECT, and one line per motor in `summary.csv`. Steps 3 (free speed and current) and 6 (coast-down) catch most bad bearings. Test two known-good motors first and adjust the limits to your bench.

**When mechanical brings a new mechanism:** branch `prototype_testing`, set `kTestBenchMode = true`, describe it in one block, and get live gains, ready-made tests and logs without writing a subsystem.

```java
new RollerMechanism(MechanismConfig.named("Gripper")
    .leader(25).follower(26, true)     // true = follower spins the opposite way
    .gearRatio(4.0)                    // target RPM is then the gripper wheel's RPM
    .maxVolts(4.0)                     // low for the very first run
    .currentLimits(40, 30)
    .targetRPM(800))
```

| Question from mechanical | Run | Answer it gives |
|---|---|---|
| Is it rubbing? | Speed Ramp | Under 85% of expected free speed = friction |
| Where does the arm bind? | Range Sweep | Peak current and the angle where it happens |
| Will it overheat? | Endurance Soak | °C per minute |
| Do we need a counterbalance? | Hold Test | Holding current |
| Which current means "piece in"? | Run Until Current Spike | Threshold |

Both modes must be `false` before driving. Put the final gains in the subsystem, then press *Reset Tunables To Code*, or the saved values will keep overriding your code after the next deploy.

## 46. Read the graph: symptom to gain

Plot target, reference, actual, volts, stator current. Find your row.

| What you see | Most likely | Do |
|---|---|---|
| Actual parallel to the reference but late, whole move | kV low | Raise kV 5% |
| Late only while speeding up | kA (or current limit) | Is current flat at the limit? Then the limit. Otherwise add kA |
| Volts flat at 12 (or your peak) | Profile too fast | Lower cruise or acceleration |
| Current flat at the limit | Not enough force allowed | Raise the limit if safe, or lower acceleration |
| Stops short, constant gap, holds there | kS or kG | Redo §36 step 2 |
| Crosses the target once and returns | kP a little high, or deceleration too strong | kP −20%, or add kD |
| Rings several times | kP far too high, or backlash | Halve kP; rock it by hand to check for play |
| Buzzes at rest | kS or kD too high | Reduce kD first, then kS |
| Good going up, bad going down | kG | Redo kG |
| Good at 13 V, bad at 11 V | Duty-cycle control or no headroom | Voltage requests; keep 2 V in reserve |
| Good cold, bad after 10 minutes | Heat or friction | Log temperature |
| Sudden step in position with no motion | Encoder slip, reboot, or a loose CANcoder magnet | Sticky faults; compare motor and CANcoder |
