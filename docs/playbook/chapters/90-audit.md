# Part O — Your code today

## 77. Audit: what to fix, in order of value

From reading all five repositories and their branches on 25 December 2026. Nothing in them was changed. File names are given so each row can become one small task.

| # | Finding | Where | Do | Section |
|---|---|---|---|---|
| 1 | No PathPlanner `settings.json`, so AutoBuilder cannot be configured | `11745_off_season`: `main`, `super_structure` | Fill in the robot config, commit it | §63 |
| 2 | Path model differs from the real modules (gearing, wheel, positions) | `swerve_mk5n`, `photon_vision_v1` | Correct it, add the test | §63 |
| 3 | Drive kS/kV, slip current and wheel radius are generator defaults | All 2026 robots (training robot's radius looks measured) | Two-hour session | §48 |
| 4 | Tuning modes are on | `11745_off_season` `main` | Off for events, plus an Alert | §36.1 |
| 5 | Superstructure clear heights are placeholders ("MEASURE THESE") | `super_structure` | Measure with the arm moved by hand | §9 |
| 6 | Arm cruise 70 rot/s is unreachable; the real limit is about 2.7 | `Arm.java` | 2.0, then retune | §35.3 |
| 7 | `HORIZONTAL_DEG` not measured | `Arm.java` | Level, measure, test at 4 angles | §40 |
| 8 | Duty-cycle Motion Magic on hood and intake pivot; hood cruise 300 rps is also unreachable | `swerve_mk5n`, `photon_vision_v1` | `MotionMagicVoltage`, gains × 12, add kS and kV | §35.4 |
| 9 | Named commands built from `InstantCommand` without requirements | Training repo, vision robots | Subsystem factories | §5, §18.1 |
| 10 | `setIntakeRollerRPM` passes the number on as rotations per second (the indexer methods do it right) | `Intake.java`, training repo | Convert inside, or rename | §31.1 |
| 11 | Hood homes at every teleop start | `vision_application` | First enable only | §41 |
| 12 | Comments that no longer match (CAN IDs, "NOT TUNED YET", Limelight side sign) | `Shooter.java`, `ShotCalculator.java`, `Vision.java` | Correct them; wrong comments cost more than none | §33.1 |
| 13 | kA without any effect; kV about 20% low | `Shooter.java` | Redo the voltage test | §37 |
| 14 | Three vision filters with three formulas | All vision robots | One class, §55.1 | §55 |
| 15 | Three team numbers, different vendordep versions | All | One template | §32 |

### 77.1 The best version of each part

When you start the season's robot, copy from here, not from whichever repo is open.

| Part | Take it from | Change first |
|---|---|---|
| Superstructure, factories, homing before auto | `11745_off_season` `super_structure` | Clear heights |
| Hard-stop homing | `11745_off_season` `main` | Nothing |
| Live tuning and Elastic layouts | `11745_off_season` `main` | — |
| PhotonVision localisation | `photon_vision_v1` `jetson_vision` | Several cameras (§56) |
| Limelight localisation | `swerve_mk5n` `vision_application` | Common filter (§57) |
| Shot calculator, shoot command | `swerve_mk5n` `vision_application` | Voltage control on hood |
| Aim without pose, turn step test | `photon_vision_v1` | — |
| PathPlanner + Choreo chooser, file test | `swerve_mk5n` `pp_choreo` | Robot config |
| Stick shaping, slew, traced commands | `FRC_Training_sujal` `main` | — |
| Test bench, logging with Git info | `FRC_Training_sujal` `prototype_testing` | — |
| Motor QC | `FRC_Training_sujal` `motor_validation` | Limits for your bench |
| 2027 names and simulation | `alpha_testing_2027` `motor_sim` | Move to the beta |

### 77.2 A two-week plan before kickoff

| Days | Work | Finished when |
|---|---|---|
| 1–2 | One template repo from the table above, builds and passes tests | `./gradlew build` is green on GitHub |
| 3–4 | §48 on the practice robot | Tape test within 1% |
| 5–6 | Calibrate cameras, measure mounts, §58 | All four tests pass |
| 7 | Path config, straight 3 m and square with PID = 0 | End error under 10 cm |
| 8–9 | Elevator and arm retuned, superstructure heights measured | Every pose change is safe in any order |
| 10 | `DriveToPose`, aim from pose | 9 of 10 within 2 cm |
| 11–12 | Systemcore: a robot that drives, pose checked in new coordinates | §75 steps 1–6 |
| 13–14 | Systems check, Elastic tab, review routine | A full practice match with a log review |

## 78. Sources and limits of this edition

**Checked against official documentation on 25 December 2026:** WPILib changelog, release notes, Commands v3 and telemetry pages; Phoenix 6 changelog, closed-loop, current-limit, SysId and swerve pages; PhotonVision pose estimator, multi-tag, calibration, hardware and simulation pages; Limelight MegaTag2 and coordinate-system pages; REVLib closed-loop and MAXMotion pages; AdvantageScope documentation; Elastic documentation; PathPlanner robot config and Choreo MOI pages; FIRST's Systemcore announcement and the two 2027 rule previews.

| Read more | Address |
|---|---|
| WPILib | docs.wpilib.org |
| Phoenix 6 | v6.docs.ctr-electronics.com · api.ctr-electronics.com/changelog.html |
| PhotonVision | docs.photonvision.org |
| Limelight | docs.limelightvision.io |
| REVLib | docs.revrobotics.com |
| AdvantageScope | docs.advantagescope.org |
| Elastic | frc-elastic.gitbook.io/docs |
| PathPlanner, Choreo | pathplanner.dev · choreo.autos |
| 2027 testing | github.com/wpilibsuite/SystemcoreTesting |
| Rule previews | firstinspires.org/community-blog |

:::warn
**What was not possible.** The new code examples in Parts F–O were checked for Java syntax, and their CTRE, PhotonVision and REV names were compared with the published libraries, but they were **not compiled against the vendor libraries and not run on a robot**. Build after pasting, test on blocks first, and treat every [[START]] number as a first guess.
:::
