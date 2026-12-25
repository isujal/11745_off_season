# Part J — Autonomous setup and tuning

Part D explains how autos are *structured*. This part is about making the robot actually follow the path.

## 63. The robot config: where most path error comes from

PathPlanner and Choreo compute wheel forces from a model of your robot. If the model is wrong, every path is wrong, and PID fights it.

| Field | How to get it | Do not |
|---|---|---|
| Mass | Weigh with bumpers **and battery** | Use the CAD number |
| MOI | See below | Leave the default |
| Wheel radius | §48.3 | Nominal 2 in |
| Drive gearing | Module data sheet, same as `TunerConstants` | Copy from another robot |
| True max speed | §48.5, measured under load | Free speed |
| Wheel COF | From the slip test; 1.2 is a cautious start | Higher than you can prove |
| Drive current limit | Same as in the motor config | Leave the default |
| Module offsets | Centre of robot to **wheel centre** | Frame dimensions |

:::warn
**Found in your repos: the path planner is modelling a different robot.** In `swerve_mk5n` and `photon_vision_v1`, `pathplanner/settings.json` disagrees with `TunerConstants.java`:

| Value | settings.json | TunerConstants |
|---|---|---|
| Drive gearing | 7.3636 | 7.03125 |
| Wheel radius | 0.055 m (2.17 in) | 2.000 in (0.0508 m) |
| Max speed | 4.5 m/s | 4.39 m/s at 12 V (theory) |

The module positions differ too: 0.267 m both ways, against about 0.264 m by 0.289 m in both `TunerConstants` files. `FRC_Training_sujal` is consistent (5.903 gearing, 5.23 m/s) and is the one to imitate. MOI is 6.883 in every repo that has this file, although the robots differ, so it has not been measured yet.
:::

:::warn
**In `11745_off_season` there is no `deploy/pathplanner/settings.json` on `main` or `super_structure`.** `RobotConfig.fromGUISettings()` then fails, and the code reports "PathPlanner AutoBuilder not configured". Open the project in the PathPlanner app, fill in the robot config, and commit the file it creates.
:::

**MOI, best to easiest**

1. **From driving data** (best): MOI = mass × (trackwidth ÷ 2) × (kA angular ÷ kA linear), with the two kA values from SysId rotation and translation tests.
2. From a complete CAD model with real masses.
3. Plate formula mass × (length² + width²) ÷ 12. It usually **underestimates**, because heavy modules sit in the corners.

**A test that keeps them equal forever:**

```java
@Test
void pathPlannerConfigMatchesTheRobot() throws Exception {
    RobotConfig config = RobotConfig.fromGUISettings();
    assertEquals(TunerConstants.FrontLeft.WheelRadius, config.moduleConfig.wheelRadiusMeters, 0.0005);
    assertEquals(TunerConstants.FrontLeft.LocationX, config.moduleLocations[0].getX(), 0.005);
    assertEquals(TunerConstants.FrontLeft.LocationY, config.moduleLocations[0].getY(), 0.005);
}
```

## 64. PathPlanner or Choreo?

| | PathPlanner | Choreo |
|---|---|---|
| Path | Drawn with curves, speeds calculated afterwards | Optimised for the fastest time your model allows |
| Autos | Built in the app from blocks | Written in Java as triggers |
| Changing at an event | Very quick | Must regenerate, then deploy |
| On-the-fly paths to a pose | Yes | No |
| Needs an exact robot model | Helps | Essential |

:::good
**Recommendation.** PathPlanner as the team's main system: students can change autos in minutes, and it also gives teleop pathfinding. Use Choreo for the one or two autos where the last half second decides, once §48 and §63 are finished. `swerve_mk5n` `pp_choreo` already offers both in one chooser. PathPlanner can also run Choreo trajectories inside its autos.
:::

**Steps for a new auto**

1. Draw on paper: start, pieces, score positions, and what the partners do.
2. Build paths for the **blue** side only. Max velocity and acceleration at 50%.
3. Add mechanism commands (§18.1). Run in simulation; check order and timeouts.
4. On the robot: path without mechanisms, then with, then 75%, then 100% of measured limits.
5. Test on red. Test starting 10 cm wrong on purpose. Test with a missing game piece.
6. Run it 5 times in a row. Only an auto that works 5 of 5 may be the default.

## 65. When the robot misses the path

Plot target pose and actual pose in AdvantageScope and use the first row that matches.

| What you see | Cause | Fix |
|---|---|---|
| AdvantageScope says it is on the path, but the real robot is not | Odometry | Wheel radius, slip, gyro (§48, §58) |
| Actual behind target the whole way | Drive kV low, or path too fast | §48.2, lower max speed |
| Falls behind only when accelerating | Wheels slip, or current limit | Lower acceleration or COF |
| Overshoots the end | Deceleration above grip | Lower acceleration |
| Drifts sideways in turns with rotation | MOI or module offsets | §63; `ChassisSpeeds.discretize` is already in your code |
| Wobbles along the line | Path kP too high | Halve translation kP |
| Correct on blue, wrong on red | Flip supplier or start pose | Alliance read at start; reset pose from the path |
| Works, but only the first time after boot | A command reused | Rebuild it (`Commands.defer` as in `pp_choreo`) |
| Pauses about a second at start | Java loading the path code the first time | Warm-up commands (below) |

```java
CommandScheduler.getInstance().schedule(FollowPathCommand.warmupCommand());   // PathPlanner
CommandScheduler.getInstance().schedule(choreoFactory.warmupCmd());           // Choreo
```

**`AutoFilesTest`** from `swerve_mk5n` loads every path and trajectory during `./gradlew build`. A renamed or broken file then fails on the laptop instead of on the field. Copy it to every robot.
