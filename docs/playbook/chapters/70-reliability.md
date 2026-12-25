# Part L — Test without the robot

## 70. Simulation that is worth the time [[2026]]

**When:** always for logic (bindings, sequences, autos). Physics only for elevator, arm and drive. Do not try to get real gains from simulation: friction and backlash are not in the model.

The rule: robot code must not know that it is in simulation. Read the **motor's own output voltage** from `getSimState()`, feed the physics model, and write position and speed back to the motor.

```java
// Arm with a 47.25:1 ratio. Angles in the physics model are radians, 0 = horizontal.
private final SingleJointedArmSim physics = new SingleJointedArmSim(
    DCMotor.getKrakenX44(1), 47.25,
    SingleJointedArmSim.estimateMOI(0.5, 3.0),       // length m, mass kg
    0.5, Math.toRadians(-5), Math.toRadians(215), true, 0.0);

@Override
public void simulationPeriodic() {
    TalonFXSimState sim = motor.getSimState();
    sim.setSupplyVoltage(RobotController.getBatteryVoltage());
    physics.setInputVoltage(sim.getMotorVoltage());
    physics.update(0.020);
    double armRot = Units.radiansToRotations(physics.getAngleRads());
    double armRps = Units.radiansToRotations(physics.getVelocityRadPerSec());
    sim.setRawRotorPosition(armRot * 47.25);         // ROTOR units: multiply by the ratio
    sim.setRotorVelocity(armRps * 47.25);
}
```

| Mechanism | WPILib model |
|---|---|
| Elevator | `ElevatorSim` |
| Arm, wrist, hood | `SingleJointedArmSim` |
| Flywheel | `FlywheelSim` |
| Roller, turret | `DCMotorSim` |
| Swerve | Generated `CommandSwerveDrivetrain` already simulates itself (`updateSimState`) |
| Cameras | PhotonVision `VisionSystemSim` (§62) |

**A useful 15-minute session:** start the simulation → AdvantageScope on *Connect to Simulator* → drag in `Mechanism2d` and the pose → press every button in every order, especially two at once and releases in the middle → run each auto on **both** alliances. If an elevator moves the wrong way in simulation when the motor is set to `Clockwise_Positive`, set the sim state's `Orientation` to match.

[[2027]] `alpha_testing_2027` (`motor_sim`) is your working example of the same pattern with the new packages.

## 71. Unit tests: five that pay for themselves

Tests run on every `./gradlew build`. Test pure logic, not motors.

| Test | Catches | Exists in |
|---|---|---|
| Every auto file loads | Renamed or broken paths | `swerve_mk5n` `AutoFilesTest` |
| Camera mount direction | Wrong sign in the transform | `photon_vision_v1` `CameraMountTest` |
| Shot table rises, aim angle correct from four sides | Typing mistakes in tables | `ShotCalculatorTest` |
| PathPlanner config equals `TunerConstants` | The mismatch in §63 | Write it: code in §63 |
| Whole `RobotContainer` can be built | "Command already composed" crashes, duplicate CAN IDs | Write it: below |

```java
class RobotContainerTest {
    @Test
    void robotContainerBuilds() {
        assertTrue(HAL.initialize(500, 0));
        assertDoesNotThrow(() -> new RobotContainer());     // the crash happens on the laptop, not on the field
    }
}
```

**Let GitHub run them for every push** (`.github/workflows/build.yml`):

```yaml
name: build
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: 17 }
      - run: chmod +x gradlew && ./gradlew build
```

Then turn on branch protection for `main`, so code that does not build cannot be merged.

# Part M — Staying alive at events

## 72. Robot health and the pit routine

`RobotHealth.java` (`swerve_mk5n`, `photon_vision_v1`) shows every motor's current, the hottest motor, CAN use and any missing device. Copy it to each robot and register every new motor with `RobotHealth.addMotor("Arm", "Arm", motor)`.

**Systems check: a two-minute routine in the pit, on blocks**

```java
public Command systemsCheck() {
    return Commands.sequence(
        elevator.moveTo(10).withTimeout(2),
        arm.moveTo(90).withTimeout(2),
        Commands.parallel(arm.moveTo(10).withTimeout(2), elevator.moveTo(3).withTimeout(2)),
        intake.runVolts(4).withTimeout(1),
        shooter.spinUp(() -> 25).withTimeout(2),
        Commands.runOnce(() -> DataLogManager.log("SYSTEMS CHECK DONE"))
    ).withName("Systems check");
}
```

Compare current with the last good run. A mechanism that needs 30% more current than yesterday is about to break.

| When | Do |
|---|---|
| After power-on | Alerts empty · all connected · cameras see a tag · correct code commit on the dashboard |
| Between matches | Battery swap and number written · systems check · log downloaded · motors cool enough to touch |
| In the queue | Auto chosen and spoken aloud to a second person · alliance colour correct · tuning mode off |
| On the field | Robot placed · pose on Elastic matches reality · Pigeon still while booting |
| Every evening | Wheel tread · chain and belt tension · CAN connectors · `git push` and tag |

**Spare parts of software:** a second laptop with everything installed, the code on a USB stick, coprocessor SD card image, exported camera settings, a spare flashed radio, spare motors already on this season's firmware with IDs written on tape.

**When something is broken and the match is in 6 minutes:** do not write new code. In order: turn the feature off with its dashboard switch → deploy the last tagged version → play defence. Make sure every automatic feature *has* an off switch.

## 73. Troubleshooting by symptom

### 73.1 Nothing works

| Symptom | Check in this order |
|---|---|
| No robot code | Console for the exception → last commit → redeploy → Java version |
| No communication | Radio lights → laptop firewall → team number → USB cable as a test |
| Code restarts again and again | First red text in the console: `NullPointerException`, missing file, `Optional.get()` |
| Enabled, but no motor moves | Current limits at 0 → firmware year → device names and bus name ("canivore", "CAN2" and "rio" are all different) → licence faults |
| One motor missing | CAN ID duplicate → connector → power LED → breaker |

### 73.2 It moves wrongly

| Symptom | Likely | Section |
|---|---|---|
| Runs away at full power | Sensor direction opposite to motor | §33.3 |
| Zero drifts during a match | Skipped belt, slip, or a brownout reboot of the motor | §34 |
| Fine by itself, wrong in a sequence | Two commands need the same subsystem | §8.1 |
| Works once, then never | Command instance reused, or a flag not reset | §8.2, §8.3b |
| Stops when another button is pressed | Requirement conflict; watch the scheduler widget | §8.1 |
| Keeps going after release | `onTrue` used instead of `whileTrue`, or `InstantCommand` without an end | §11 |
| Different after each boot | Not homed, or the config failed | §6.3, §33.4 |

### 73.3 Timing and electrical

| Symptom | Likely | Fix |
|---|---|---|
| "Loop time of 0.02s overrun" | Config calls, printing, or file reads in `periodic()` | Move to constructor. One overrun at boot is normal |
| "CAN frame not received / stale" | Bus full, bad connector, or a device missing | Utilisation, 60 Ω test, remove unused devices from code |
| Driving is jerky | Wi-Fi delay, slew limiter not reset, or low battery | DS log: trip time and packet loss |
| Brownout in fast starts | Supply limits, weak battery | §42 |
| Robot dies when hit | Loose main lug, radio or roboRIO power plug | Tug test everything while enabled on blocks |
| Radio reboots | Power feed | Follow the current radio wiring rule, strain-relieve the plug |

### 73.4 The method when it is not in a table

1. **Reproduce it.** Not reproducible = log more and wait.
2. **What changed since it worked?** `git diff lastGoodTag`. Also ask mechanical.
3. **Cut the problem in half.** Test the motor in Tuner X. Works there? Then it is code. Test the command alone on a pit button. Works? Then it is the sequence.
4. **Read the log at the exact second**: command, target, actual, volts, current, battery.
5. **Change one thing.** Write down what you expect before you test.
6. After 20 minutes without progress, explain it aloud to someone else.
