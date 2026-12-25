# Part K — See everything: logging, AdvantageScope, Elastic

## 66. What to log, and how

:::good
**Best method [[2026]].** `DataLogManager.start()` records everything on NetworkTables to a `.wpilog`, plus Driver Station data. Publish poses and swerve states as **structs**. Phoenix `SignalLogger` records every CTRE signal in a `.hoot` at the same time. That is three lines of code and covers 95% of all questions.
:::

*Why not AdvantageKit?* Its replay is excellent, but it asks for an IO layer in every subsystem. Do it as an off-season project, not in build season. *Why not Epilogue (`@Logged`)?* It is a good, tidy way to log whole subsystems and works together with all of this; add it if you like less typing.

```java
public Robot() {
    DataLogManager.start();                                   // USB stick (FAT32) if present, else /home/lvuser/logs
    DriverStation.startDataLog(DataLogManager.getLog());      // joysticks, modes
    SignalLogger.start();                                     // CTRE hoot log
    robotContainer = new RobotContainer();
}
```

**Publishing a pose or swerve states correctly**

```java
private final StructPublisher<Pose2d> goalPub =
    NetworkTableInstance.getDefault().getStructTopic("Align/Goal", Pose2d.struct).publish();
private final StructArrayPublisher<Pose3d> tagsPub =
    NetworkTableInstance.getDefault().getStructArrayTopic("Vision/SeenTags", Pose3d.struct).publish();

// then, in periodic():
goalPub.set(goalPose);
tagsPub.set(seenTags.toArray(new Pose3d[0]));                 // empty array = nothing drawn
```

Create publishers once, as fields. A publisher that is garbage-collected stops publishing. Do not use number arrays for poses: `Field2d` stores degrees, and AdvantageScope can read them as radians, which makes the robot appear to spin randomly.

**The minimum list for every robot**

| Group | Values |
|---|---|
| Each position mechanism | target, profile reference, actual, volts, stator current, at-target |
| Each flywheel | target rps, actual rps, volts, stator current |
| Drive | pose, module states, module targets, speeds (generated `Telemetry.java` does this) |
| Vision | each accepted pose, rejected reason, tags seen, std dev, seconds since last used |
| Auto | target pose, current step name |
| Robot | battery, brownout, CAN use, loop time, running commands, alerts |
| Build | Git commit, branch, uncommitted changes. Then you always know which code a log came from |

`TestBenchLogger` in `FRC_Training_sujal` (`prototype_testing`) already logs the Git data; copy that part.

**Rules.** Log numbers with units in the name. Log *decisions* as text ("rejected: too far"). Put a USB stick in the robot. Copy logs after each event day into a folder `event/match`.

## 67. AdvantageScope from first click to diagnosis

It is installed with WPILib: VS Code → `Ctrl+Shift+P` → *WPILib: Start Tool* → AdvantageScope.

### 67.1 Connect or open

| I want | Do |
|---|---|
| Live from the robot | *File → Connect to Robot* (set the team number or address once in Preferences) |
| Live from simulation | *File → Connect to Simulator* |
| Open a file | *File → Open Log(s)…* or drag it onto the window. Selecting several aligns their times |
| Add the hoot or DS log to an open log | *File → Add New Log(s)…*. They appear under `Log0`, `Log1` |
| Download from the robot | *File → Download Logs…*. `Shift`-click for a range, then the ↓ arrow. Set the log folder in Preferences: `/home/lvuser/logs`, or `/u/logs` for the USB stick |

It reads `.wpilog`, `.hoot`, `.revlog`, Driver Station `.dslog`/`.dsevents`, `.csv` and older `.rlog`. Opening `.hoot` asks you to accept CTRE's licence once.

**Preferences to set on day one:** robot address, log folder, live source = *NetworkTables 4*, live mode = *Logging* (everything) or *Low Bandwidth* on a weak link, and the field coordinate system. [[2026]] logs use the blue-wall origin; [[2027]] uses the centre origin. If the robot is drawn outside the field, this setting is wrong.

### 67.2 The tabs, and what each one is for

| Tab | Drag in | Answers |
|---|---|---|
| **Line Graph** | Numbers on left/right axis, booleans and text below | Tuning, current, timing. You will spend most time here |
| **2D Field** | Pose as Robot; goal as Ghost; path as Trajectory | Where are we, did we follow the path |
| **3D Field** | The same, plus vision targets and mechanism components | Camera view, arm geometry |
| **Swerve** | Module states, module targets, speeds, heading | Which module misbehaves |
| **Mechanism** | `Mechanism2d` | Superstructure order |
| **Joysticks** | — | What did the driver really press |
| **Console** | `messages`, `console` | Errors and your own log lines |
| **Table** | Anything | Exact values at one time |
| **Statistics** | A number | Average, standard deviation (vision std!), histogram |
| **Video** | Match video | Lines video up with the log |
| **Points**, **Metadata** | Translation arrays; build facts | Trajectory shapes; which commit |

**Moving around:** click the timeline to place the cursor, scroll to zoom, drag to pan. The shaded area shows when the robot was enabled. Save your tab set with *File → Export Layout* and commit the JSON, so every laptop shows the same views.

### 67.3 The six layouts to build once

**1. Position tuning** (Line Graph). Left axis: target, profile reference, actual. Right: volts, stator current. Below: at-target, running command.

**2. Flywheel.** Left: target and actual rps. Right: stator current, battery. Below: feeding.

**3. Drive.** Swerve tab with *measured* and *target* module states on top of each other. Set *Max Speed* to your measured top speed. Any arrow that lags or points differently is your problem module.

**4. Path following.** 2D Field: `DriveState/Pose` as Robot, `Auto/PPTarget` or `Auto/ChoreoTarget` as Ghost, `Auto/PPPath` as Trajectory. Next to it a Line Graph of both X, Y and rotation.

**5. Vision.** 3D Field: fused pose as Robot, vision pose as Ghost, `SeenTags` as Vision Targets. Line Graph: seconds since used, std dev, tag count, reject reason.

**6. Health.** Battery, total current, temperatures, CAN use, loop time. Below: brownout, all-connected.

### 67.4 Change values while watching the graph

AdvantageScope can edit NetworkTables values: connect live, click the **slider icon** next to the search box (it turns purple), then type a new number beside the field. Press Enter to publish. Use it when you want the graph and the gain on one screen. For drivers and buttons use Elastic.

With the AdvantageKit live source, only values under `/Tuning` can be edited.

### 67.5 Your robot in 3D

1. Export a simplified CAD model as `.glb`: base robot without moving parts, then one file per moving part.
2. Put them in a folder with a `config.json`. *Help → Show Assets Folder* opens the place, and the Custom Assets page in its documentation gives the format.
3. In code publish an array of `Pose3d`: the position of each moving part relative to the robot.
4. Add that array under your robot and set the type to *Component*.

Worth an evening once the robot is stable. Before that, `Mechanism2d` shows 90% of the same information in ten lines.

```java
private final Mechanism2d mech = new Mechanism2d(1.5, 2.2);
private final MechanismLigament2d lift = mech.getRoot("base", 0.75, 0.15)
    .append(new MechanismLigament2d("elevator", 0.5, 90));
private final MechanismLigament2d armLine = lift.append(new MechanismLigament2d("arm", 0.5, 0));

public SuperstructureView() { SmartDashboard.putData("Mechanism", mech); }

public void update(double heightM, double armDeg) {
    lift.setLength(0.3 + heightM);
    armLine.setAngle(armDeg - 90);               // angle is relative to the elevator line
}
```

### 67.6 Five diagnoses you can do in two minutes

| Complaint | Open | Look for |
|---|---|---|
| "The arm stopped in the middle" | Console and running command | Another command took the subsystem at that second |
| "It died for a moment" | Battery, brownout, enabled | Voltage under 7 V, or a gap in all data = code restart or radio |
| "Auto went the wrong way" | Joysticks tab, mode, alliance, first pose | Wrong alliance or wrong auto chosen |
| "Shots were short" | rps at the moment feeding became true | Feeding started before at-speed, or a low battery |
| "Aim was off" | Fused pose against vision ghost | Seconds since vision, tag count |

## 68. Elastic: the drivers' screen

**Best split:** Elastic for people driving and pressing test buttons; AdvantageScope for people analysing. [[2027]] Shuffleboard, SmartDashboard and Glass-style legacy tools: Shuffleboard and SmartDashboard are removed, so do not build new layouts in them now.

**Competition tab: at most ten things, readable from two metres**

| Widget | Key | Why |
|---|---|---|
| Match time (large) | `Match/Time` | — |
| Auto chooser | `Auto Mode` | Checked before every match |
| Ready to shoot (large green box) | `Shot/Ready` | — |
| Field with robot | `Field` | Is the pose believable? |
| Vision status | `Vision/.../Status` | — |
| Has piece | `HasPiece` | — |
| Battery | `Match/Battery V` | — |
| Alerts | `Alerts` | Anything red stops you from queueing |
| All connected | `Health/All Connected` | `RobotHealth` provides it |

**Share one layout with every laptop**

1. *File → Save Layout / Export*, put the `.json` in the **root** of `src/main/deploy`, not in a subfolder.
2. In the robot constructor: `WebServer.start(5800, Filesystem.getDeployDirectory().getPath());`
3. On the driver laptop: `Ctrl+D` or *File → Load Layout From Robot*, then Overwrite.

Remember the rule in §25b: sizes in the JSON must be decimals (`256.0`).

**Switch tabs from code** with the `Elastic.java` helper file from its documentation: `Elastic.selectTab("Autonomous")` in `autonomousInit`, `Elastic.selectTab("Teleoperated")` in `teleopInit`. Notifications: use for rare events only.

## 69. After every match: the ten-minute review

1. Download the log. Rename it to `Q12`. Note the battery number and what the driver complained about.
2. Health layout: lowest battery, any brownout, hottest motor, any disconnect, CAN errors.
3. Path layout: did the auto follow? End error in centimetres.
4. Count cycles from the feeding or placing signal. Look for the longest gap and ask why.
5. Vision layout: longest time without vision, and the most common reject reason.
6. Write three lines in the log book: *what broke, why, what we change*. One change per match. Test it. Commit it.
