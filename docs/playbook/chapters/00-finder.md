# Find your task

Start here during the season. Each row gives the **one** method this team uses and where it is explained. The page numbers in the contents are clickable in the PDF, and every § below is a link.

**Labels:** [[2026]] roboRIO season code · [[2027]] Systemcore only · [[MEASURED]] found on one of our robots · [[START]] a first guess, replace it.

### Build and set up

| I need to… | Do this | Go to |
|---|---|---|
| Start a new robot project | Tuner X generator + team template parts | §32, §77.1 |
| Decide where code belongs | Subsystem → Superstructure → RobotContainer | §2, §4 |
| Turn on a motor for the first time | 1 V test, direction, ratio, limits | §33.3 |
| Plan CAN IDs, fix CAN errors | One ID plan, 60 Ω test | §33 |
| Choose a sensor | CANcoder on joints, homing for hood and elevator | §34, §6.3 |
| Check a new motor or mechanism | Motor QC and test bench branches | §45 |

### Mechanisms

| I need to… | Do this | Go to |
|---|---|---|
| Tune anything | kG, kS → kV → profile → kP → kD | §36 |
| Tune a flywheel | `VelocityVoltage`, voltage steps, then kP | §37 |
| Tune an elevator or arm | `MotionMagicVoltage`, gravity first | §39, §40 |
| Tune a hood or turret | Motion Magic in volts, homing | §41 |
| Use a SPARK MAX or Flex | MAXMotion + feedforward | §44 |
| Zero without an absolute encoder | `HardStopHomingCommand` | §6.3 |
| Stop brownouts | Limits from the graph | §42 |
| Understand an ugly graph | Symptom table | §46 |
| Move several mechanisms safely | Superstructure poses with clear conditions | §9 |

### Driving and autos

| I need to… | Do this | Go to |
|---|---|---|
| Make swerve accurate | Characterise in order | §48 |
| Make it nice to drive | Circular deadband, squared, slew, heading hold | §49 |
| Fix an auto that misses | Check the model, then the table | §63, §65 |
| Build a new auto | PathPlanner, 50% speed first | §64, §18–21 |
| Drive to a scoring spot automatically | `DriveToPose` | §60 |

### Vision and shooting

| I need to… | Do this | Go to |
|---|---|---|
| Set up a camera | Mount → calibrate → pipeline | §52–54 |
| Know where the robot is | Tags + odometry in one pose | §55 |
| Write the vision class | PhotonVision or Limelight recipe | §56, §57 |
| Trust the pose | Four tests | §58 |
| Aim | From the pose, gyro steers | §59 |
| Shoot from anywhere | Distance table | §61 |

### Find out what went wrong

| I need to… | Do this | Go to |
|---|---|---|
| Use AdvantageScope | Six saved layouts | §67 |
| Log the right things | Data log + hoot + structs | §66 |
| Fix a problem quickly | Symptom tables | §73 |
| Test without a robot | Simulation and five tests | §70, §71 |
| Prepare for a match | Pit routine | §72 |
| Move to 2027 | Migration plan | §74–76 |
| Know what to fix in our code | Audit, by value | §77 |
