"""Builds the playbook as one HTML page. Use build.sh, which also makes the PDF.

Parts A to E and the appendices are written in this file. The task finder and Parts F to O are
Markdown files in chapters/ (see README.md).

usage: make_playbook.py out.html [pages.json]
"""
import json
import sys
from pathlib import Path

from markup import HERE, code_block, contents, number_headings, render


def C(code):
    """Code block. Folder trees are not Java, so they are left without colours."""
    return code_block(code, "text" if code.strip().startswith("src/main") else "java")


STYLE = "<style>" + (HERE / "playbook.css").read_text(encoding="utf-8") + "</style>"

layers_svg = """
<svg viewBox="0 0 700 380" class="fig" style="max-height:330px" font-family="DejaVu Sans, sans-serif">
 <defs><marker id="ar" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto"><path d="M0,0 L8,3 L0,6 z" fill="#37474f"/></marker></defs>
 <rect x="10" y="10" width="680" height="70" rx="8" fill="#fff3e0" stroke="#fb8c00"/>
 <text x="22" y="32" font-size="15" font-weight="bold" fill="#e65100">4. WHO ASKS (input)</text>
 <text x="22" y="54" font-size="12" fill="#333">Driver + operator buttons (RobotContainer)  |  Autos (PathPlanner blocks/markers, Choreo triggers)</text>
 <text x="22" y="71" font-size="12" fill="#333">Automatic triggers (hasPiece, readyToShoot, endgame)   - they only CHOOSE which command runs</text>
 <rect x="10" y="100" width="680" height="70" rx="8" fill="#e8f5e9" stroke="#43a047"/>
 <text x="22" y="122" font-size="15" font-weight="bold" fill="#1b5e20">3. ROBOT ACTIONS (Superstructure + RobotState)</text>
 <text x="22" y="144" font-size="12" fill="#333">intake(), prepareShot(), shootWhenReady(), score(level), stow(), climb()</text>
 <text x="22" y="161" font-size="12" fill="#333">Poses, safe order, game-piece state, "ready" checks. Same commands for teleop and auto.</text>
 <rect x="10" y="190" width="680" height="70" rx="8" fill="#e3f2fd" stroke="#1e88e5"/>
 <text x="22" y="212" font-size="15" font-weight="bold" fill="#0d47a1">2. SUBSYSTEMS (one per mechanism)</text>
 <text x="22" y="234" font-size="12" fill="#333">Elevator.moveTo(h), Arm.moveTo(deg), Shooter.spinUp(rps), Intake.run(V), Indexer.hasPiece</text>
 <text x="22" y="251" font-size="12" fill="#333">Own their motors and sensors. Small commands + Triggers. Never talk to each other.</text>
 <rect x="10" y="280" width="680" height="70" rx="8" fill="#eceff1" stroke="#546e7a"/>
 <text x="22" y="302" font-size="15" font-weight="bold" fill="#263238">1. HARDWARE (motor controllers do the control loop)</text>
 <text x="22" y="324" font-size="12" fill="#333">TalonFX Motion Magic / Velocity at 1 kHz, CANcoder, Pigeon2, CANrange, beam breaks, cameras</text>
 <text x="22" y="341" font-size="12" fill="#333">Set a target once, the controller keeps tracking and holding it.</text>
 <line x1="660" y1="80" x2="660" y2="98" stroke="#37474f" stroke-width="2" marker-end="url(#ar)"/>
 <line x1="660" y1="170" x2="660" y2="188" stroke="#37474f" stroke-width="2" marker-end="url(#ar)"/>
 <line x1="660" y1="260" x2="660" y2="278" stroke="#37474f" stroke-width="2" marker-end="url(#ar)"/>
 <text x="350" y="372" font-size="12" fill="#555" text-anchor="middle">Information flows up as Triggers / getters; requests flow down as commands.</text>
</svg>
"""

timeline_svg = """
<svg viewBox="0 0 700 200" class="fig" style="max-height:190px" font-family="DejaVu Sans, sans-serif">
 <text x="10" y="18" font-size="13" font-weight="bold" fill="#b71c1c">One after another (slow)</text>
 <rect x="10" y="26" width="200" height="22" fill="#90caf9"/><text x="16" y="42" font-size="11">elevator up</text>
 <rect x="210" y="26" width="160" height="22" fill="#a5d6a7"/><text x="216" y="42" font-size="11">arm out</text>
 <rect x="370" y="26" width="90" height="22" fill="#ffcc80"/><text x="376" y="42" font-size="11">score</text>
 <text x="470" y="42" font-size="11" fill="#b71c1c">= 2.3 s</text>
 <text x="10" y="80" font-size="13" font-weight="bold" fill="#1b5e20">Overlapped with a safety condition (what Superstructure does)</text>
 <rect x="10" y="88" width="200" height="22" fill="#90caf9"/><text x="16" y="104" font-size="11">elevator up</text>
 <rect x="110" y="112" width="160" height="22" fill="#a5d6a7"/><text x="116" y="128" font-size="11">arm out (starts at clear height)</text>
 <rect x="270" y="88" width="90" height="22" fill="#ffcc80"/><text x="276" y="104" font-size="11">score</text>
 <text x="370" y="104" font-size="11" fill="#1b5e20">= 1.8 s</text>
 <text x="10" y="160" font-size="13" font-weight="bold" fill="#0d47a1">Pre-positioned while driving (fastest)</text>
 <rect x="10" y="168" width="300" height="22" fill="#e1bee7"/><text x="16" y="184" font-size="11">driving to target ... superstructure already moving</text>
 <rect x="310" y="168" width="90" height="22" fill="#ffcc80"/><text x="316" y="184" font-size="11">score</text>
 <text x="410" y="184" font-size="11" fill="#0d47a1">= 0.4 s after arriving</text>
</svg>
"""

out = []
A = out.append

A("<!DOCTYPE html><html><head><meta charset='utf-8'>" + STYLE + "</head><body>")

# ---------------- COVER ----------------
A("""
<div class="cover">
 <div class="band">
  <h1 class="first">FRC Programming Playbook</h1>
  <p>The best way to do each job: architecture, tuning, swerve, vision, autos, AdvantageScope and events. One method per task, with steps.</p>
 </div>
 <div class="facts">
  <div><h4>In a hurry</h4><p>Open <b>Find your task</b> on the next page. Every row links to its section.</p></div>
  <div><h4>New to the team</h4><p>Read Part A fully, then the small things in &sect;31, then the chapter for your mechanism.</p></div>
  <div><h4>At an event</h4><p>Pit routine &sect;72, symptom tables &sect;46, &sect;62, &sect;65 and &sect;73, and the cheat sheet in Appendix B.</p></div>
 </div>
 <p class="foot">Team 11745 &middot; Second edition, 25 December 2026 &middot; Written for WPILib 2026.2.1 and Phoenix 6 26.3, with a separate part for 2027 and Systemcore</p>
</div>
""".replace("&sect;", "§"))
A(render("00-finder.md"))
A("<h1>Contents</h1><!--CONTENTS-->")
A("""
<h2>The short answer</h2>
<div class="box good"><b>What is the best way to write a robot?</b>
<ol>
<li>Every mechanism is a <b>subsystem</b> that exposes small <b>command factories</b> (<code>moveTo</code>, <code>spinUp</code>, <code>run</code>) and <b>Triggers</b> (<code>atTarget</code>, <code>hasPiece</code>).</li>
<li>Robot-level actions (intake, shoot, score, stow, climb) are built in <b>one coordinator class</b> (the Superstructure) by <b>composing</b> those small commands, with all setpoints and safety rules in one place.</li>
<li>Buttons, autos and automatic sensor triggers only <b>choose</b> which of those actions to run. The <b>same</b> commands are used in teleop and auto.</li>
<li>Closed-loop control runs <b>on the motor controller</b>; the code sets targets and waits on conditions. Nothing blocks, everything overlaps where it is safe.</li>
<li>There is <b>one robot pose</b>. Wheels and gyro keep it smooth, AprilTags keep it true, and aiming, alignment and autos all read it.</li>
<li>Numbers are <b>measured</b>, in a fixed order, and written in the code with the event where they were found.</li>
</ol>
This works for every game theme: shooting, pick-and-place, climbing, or a mix. Only the poses and the action list change.</div>
""")

# ---------------- PART A ----------------
A('<h1 class="part">Part A &mdash; Architecture</h1>')
A("""
<h2>1. The rules (memorize these)</h2>
<div class="box rule"><ol>
<li><b>One subsystem per mechanism.</b> It owns its motors and sensors. Nothing else touches them.</li>
<li><b>Subsystems never call other subsystems.</b> Coordination lives one layer up (Superstructure).</li>
<li><b>Every command that moves something requires that subsystem.</b> Use the subsystem's own <code>runOnce/run/startEnd/runEnd</code> so you cannot forget.</li>
<li><b>One source of truth for every setpoint.</b> A pose is defined once (enum) and used by buttons and autos.</li>
<li><b>Teleop and auto use the same commands.</b> If it works on a button, it works in auto.</li>
<li><b>No blocking code.</b> No <code>Thread.sleep</code>, no while-loops waiting for a mechanism. Use <code>waitUntil</code>, <code>until</code>, Triggers.</li>
<li><b>Closed loop on the motor controller.</b> Set a target once. You do not need <code>execute()</code> unless the target changes every loop.</li>
<li><b>Every wait has an exit.</b> Timeouts in auto, a way to cancel in teleop, a manual override for every automatic thing.</li>
<li><b>Interruption must be safe.</b> If any command is interrupted, the robot must be in a safe state (mechanisms hold, rollers stop).</li>
<li><b>Overlap everything that is safe to overlap.</b> Serial only where physics or collisions force it.</li>
<li><b>Name and log every command</b> (<code>.withName(...)</code>), so you can see on the dashboard what is running.</li>
<li><b>The driver never loses driving.</b> No mechanism command requires the drivetrain, except dedicated drive actions (align, aim).</li>
</ol></div>
<h2>2. The four layers</h2>
""" + layers_svg + """
<table>
<tr><th>Layer</th><th>Lives in</th><th>Knows about</th><th>Does NOT know about</th></tr>
<tr><td>1 Hardware</td><td>Phoenix configs inside the subsystem</td><td>PID/FF gains, limits, CAN IDs</td><td>Game, buttons</td></tr>
<tr><td>2 Subsystem</td><td><code>subsystems/Elevator.java</code></td><td>Its own motors, sensors, units, limits</td><td>Other mechanisms, game strategy, buttons</td></tr>
<tr><td>3 Robot actions</td><td><code>Superstructure.java</code>, <code>RobotState.java</code></td><td>All mechanisms, poses, collision rules, game-piece state, targets on the field</td><td>Which button or auto asked</td></tr>
<tr><td>4 Input</td><td><code>RobotContainer.java</code>, auto files</td><td>Controllers, auto chooser, named commands</td><td>Motors, gains, setpoint numbers</td></tr>
</table>
<p>Why this matters in the season: when the mechanical team changes the arm, you change one subsystem. When strategy wants a new
scoring height, you add one enum line. When the driver wants a different button, you change one binding. Nothing else breaks.</p>

<h2>3. Is the Superstructure the only way?</h2>
<p>No. There are five common ways to write FRC robot code. All of them can win. They differ in how well they scale and how easy
they are to debug.</p>
<table class="styles">
<tr><th>Style</th><th style="width:26%">How it looks</th><th>Good</th><th>Bad</th><th>Use when</th></tr>
<tr><td><b>A. Inline lambdas</b></td><td><code>new InstantCommand(() -&gt; arm.set(90))</code> in RobotContainer</td><td>Fast to write</td><td>No requirements by default, numbers copied everywhere, no safety, cannot chain</td><td>Quick tests only</td></tr>
<tr><td><b>B. Command classes</b></td><td><code>class ScoreHigh extends Command</code> with initialize/execute/end</td><td>Familiar, explicit</td><td>Many files, logic split across classes, hard to compose, easy to forget isFinished/end</td><td>Very complex single behaviours (e.g. custom auto-align controller)</td></tr>
<tr><td><b>C. Factories + composition</b></td><td><code>elevator.moveTo(25).alongWith(arm.moveTo(90))</code></td><td>WPILib recommended, short, requirements automatic</td><td>Without a coordinator, safety rules spread around RobotContainer</td><td>Robots with 1&ndash;2 independent mechanisms</td></tr>
<tr><td><b>D. Factories + Superstructure</b> <span class="tag" style="background:#43a047">RECOMMENDED</span></td><td>Style C plus one class that owns poses, safe order, game-piece state</td><td>One place for every rule, same commands in auto, scales to many mechanisms</td><td>One more class to learn</td><td>Almost every competition robot</td></tr>
<tr><td><b>E. State machine</b></td><td>Enum "wanted state", a periodic loop decides outputs and transitions</td><td>Handles very complex interlocks, every transition explicit</td><td>More code, harder to read, easy to make subtle bugs, fights the command scheduler if mixed badly</td><td>Robots with many coupled mechanisms and many illegal transitions</td></tr>
</table>
<div class="box good"><b>Recommendation for 11745:</b> Style D. It is the Superstructure you already have on the <code>super_structure</code> branch,
extended with game-piece state and Triggers. It keeps the speed of composition (things overlap automatically) and the safety of a
central rule book. If, during the season, the robot needs routing through many intermediate poses, add a small
<b>transition table</b> inside the Superstructure (section 9.6) &mdash; that gives you the main benefit of a state machine without rewriting.</div>
<h3>What is NOT a good idea</h3>
<ul>
<li>Making the Superstructure itself a subsystem that "requires" everything. Then a nudge on the elevator would cancel the whole superstructure and nothing can run in parallel with it. Keep it a plain class whose commands require the real subsystems.</li>
<li>A giant <code>RobotContainer</code> with 300 lines of lambdas. Move every multi-step action into the Superstructure.</li>
<li>Calling <code>CommandScheduler.schedule()</code> from inside commands. Compose instead (<code>andThen</code>, <code>deadline</code>), or use Triggers.</li>
</ul>

<h2>4. Project layout</h2>
""" + C("""
src/main/java/frc/robot/
  Robot.java                 lifecycle only (scheduler run, logging start)
  RobotContainer.java        controllers, bindings, auto chooser, named commands
  Superstructure.java        poses, robot actions, safety rules, game-piece state
  RobotState.java            pose estimate, distances/angles to targets, alliance helpers
  Constants.java             field positions, CAN IDs, controller ports (not gains)
  subsystems/
    drive/CommandSwerveDrivetrain.java   (CTRE generated + aim/align helpers)
    Elevator.java  Arm.java  Shooter.java  Intake.java  Indexer.java  Climber.java
  vision/Vision.java         cameras -> drivetrain.addVisionMeasurement(...)
  auto/AutoRoutines.java     Choreo routines / PathPlanner registrations
  tuning/                    ElevatorTuning, ArmTuning ... (off for competition)
  util/                      small helpers (AllianceFlip, InterpolatingTables)
src/main/deploy/pathplanner, src/main/deploy/choreo, elastic layouts
""") + """
<ul>
<li><b>Gains</b> (kP, kG, ...) live as constants at the top of each subsystem: the person tuning that mechanism finds them in one place.</li>
<li><b>Setpoints</b> (heights, angles, speeds) live in the Superstructure: the person changing strategy finds them in one place.</li>
<li><b>Field geometry</b> (target positions) lives in <code>Constants</code> / <code>RobotState</code>, always in blue-alliance coordinates, flipped at runtime.</li>
</ul>
""")

# ---------------- PART B ----------------
A('<h1 class="part">Part B &mdash; Building blocks</h1>')
A("""
<h2>5. Subsystems</h2>
<h3>5.1 What every subsystem must provide</h3>
<table>
<tr><th>Kind</th><th>Examples</th><th>Why</th></tr>
<tr><td>Command factories</td><td><code>setTarget(x)</code>, <code>moveTo(x)</code>, <code>run(volts)</code>, <code>spinUp(rps)</code>, <code>stop()</code>, <code>zero()</code></td><td>The only way other code moves this mechanism. Requirements are automatic.</td></tr>
<tr><td>Triggers / booleans</td><td><code>atTarget</code>, <code>atSpeed</code>, <code>hasPiece</code>, <code>isStalled</code></td><td>Other layers wait on them and bind to them.</td></tr>
<tr><td>Getters</td><td><code>getPosition()</code>, <code>getVelocity()</code></td><td>Superstructure safety checks, logging.</td></tr>
<tr><td>Default command (optional)</td><td>Rollers: stop. Shooter: idle speed. Position mechanisms: usually none (the motor holds).</td><td>What the mechanism does when nobody asks.</td></tr>
<tr><td>periodic()</td><td>Refresh status signals, publish telemetry, update alerts</td><td>Never game decisions in periodic.</td></tr>
</table>
<h3>5.2 Two factories every position mechanism needs</h3>
""" + C("""
/** Start a move and finish immediately. The TalonFX keeps moving and holding. Use in markers. */
public Command setTarget(double pos) {
    return runOnce(() -> setPosition(pos)).withName(getName() + " target " + pos);
}

/** Start a move and finish when it arrives. Use in sequences and auto blocks. */
public Command moveTo(double pos) {
    return runOnce(() -> setPosition(pos))
        .andThen(Commands.waitUntil(this::isAtTarget))
        .withName(getName() + " to " + pos);
}

/** Follow a target that changes every loop (distance-based hood, joystick). Needs run(), not runOnce(). */
public Command track(DoubleSupplier pos) {
    return run(() -> setPosition(pos.getAsDouble())).withName(getName() + " track");
}
""") + """
<div class="box"><b>When do I need <code>execute()</code> / <code>run()</code>?</b> Only if the target changes while the command runs:
distance-based shooter speed, hood angle from vision, joystick-controlled arm, aim heading. For fixed targets use
<code>runOnce</code>: the TalonFX keeps tracking the Motion Magic profile by itself at 1 kHz.</div>
<h3>5.3 The at-target check done right</h3>
""" + C("""
public boolean isAtTarget() {
    return Math.abs(getPosition() - target) < TOLERANCE          // close enough
        && Math.abs(getVelocity()) < SETTLED_VELOCITY;          // and not flying through
}
public final Trigger atTarget = new Trigger(this::isAtTarget).debounce(0.04);
""") + """
<ul>
<li>Choose the tolerance from what the game needs, not as small as possible. A tighter tolerance only makes you wait longer.</li>
<li>The velocity check stops a sequence from moving on while the mechanism overshoots through the target.</li>
<li>Small debounce (20&ndash;60 ms) removes flicker. Long debounces are wasted time.</li>
</ul>
<h3>5.4 Subsystem rules checklist</h3>
<ul>
<li>Motors are <code>private final</code>. No public <code>getMotor()</code>.</li>
<li>Clamp every target to the soft limits in the setter, and also set the TalonFX soft limits.</li>
<li>Current limits always on (stator and supply).</li>
<li>Every public method that moves something is either a command factory or used only by those factories.</li>
<li>Name the subsystem: it shows in the scheduler widget.</li>
<li>Each subsystem gets an <code>Alert</code> for "motor disconnected" (<code>motor.isConnected()</code>).</li>
</ul>

<h2>6. Mechanism cookbook (any game)</h2>
<p>Every FRC mechanism is one of five types. Learn these five and you can write any robot.</p>
<table>
<tr><th>Type</th><th>Examples</th><th>Phoenix control</th><th>Factories</th><th>Triggers</th><th>Default command</th></tr>
<tr><td><b>Position</b></td><td>elevator, arm, wrist, pivot, hood, turret, telescope, climber</td><td><code>MotionMagicVoltage</code> (+ gravity kG), soft limits, brake</td><td>setTarget, moveTo, track, nudge, zero</td><td>atTarget</td><td>none (motor holds)</td></tr>
<tr><td><b>Velocity</b></td><td>shooter flywheel, drum, spinning intake at set speed</td><td><code>VelocityVoltage</code> (kS, kV, kA, kP), coast</td><td>spinUp(rps), spinUp(supplier), idle, stop</td><td>atSpeed</td><td>idle speed or stop</td></tr>
<tr><td><b>Roller</b></td><td>intake, feeder, indexer, gripper, conveyor</td><td><code>VoltageOut</code> (or velocity if consistency matters)</td><td>runVolts(V) as startEnd, eject, feed</td><td>hasPiece, stalled</td><td>stop (or slow hold)</td></tr>
<tr><td><b>Sensor</b></td><td>beam break, CANrange, limit switch, color sensor, camera</td><td>Digital input / CANrange signals</td><td>&mdash;</td><td>hasPiece, atHome, seesTarget</td><td>&mdash;</td></tr>
<tr><td><b>Drivetrain</b></td><td>swerve</td><td>CTRE SwerveRequests</td><td>drive(joystick), aimAt, alignTo, brake</td><td>aimed, atPose</td><td>field-centric joystick drive</td></tr>
</table>
<h3>6.1 Velocity mechanism (shooter)</h3>
""" + C("""
private final VelocityVoltage velocityRequest = new VelocityVoltage(0);
private double targetRps = 0;

public Command spinUp(DoubleSupplier rps) {            // run(): speed can change every loop
    return run(() -> setRps(rps.getAsDouble())).withName("Shooter spin up");
}
public Command idle() { return run(() -> setRps(IDLE_RPS)).withName("Shooter idle"); }

private void setRps(double rps) { targetRps = rps; motor.setControl(velocityRequest.withVelocity(rps)); }
public boolean isAtSpeed() { return targetRps > 0 && Math.abs(getRps() - targetRps) < RPS_TOLERANCE; }
public final Trigger atSpeed = new Trigger(this::isAtSpeed).debounce(0.06);
// constructor: setDefaultCommand(idle());   -> spins back to idle whenever nothing else uses it
""") + """
<p>An idle speed (e.g. 30&ndash;50% of shot speed) cuts spin-up time dramatically. Coast neutral mode for flywheels.</p>
<h3>6.2 Roller + sensor (intake / indexer)</h3>
""" + C("""
private final DigitalInput beamBreak = new DigitalInput(0);
public final Trigger hasPiece = new Trigger(() -> !beamBreak.get()).debounce(0.03);

public Command runVolts(double volts) {           // runs while scheduled, stops when it ends or is interrupted
    return startEnd(() -> setVolts(volts), () -> setVolts(0)).withName("Intake " + volts + " V");
}
public Command intakeUntilPiece() { return runVolts(INTAKE_V).until(hasPiece).withName("Intake until piece"); }
public Command feed()             { return runVolts(FEED_V).until(hasPiece.negate().debounce(0.1)).withName("Feed"); }
// constructor: setDefaultCommand(runVolts(0)) is optional: startEnd already stops.
""") + """
<p>No sensor? Detect the piece by current: <code>new Trigger(() -&gt; motor.getStatorCurrent().getValueAsDouble() &gt; 25).debounce(0.15)</code>
(ignore the first 0.2 s after starting, the start-up current spike looks the same). A CTRE CANrange is the most reliable "has piece" sensor.</p>
<h3>6.3 Zeroing without an absolute encoder: hard-stop homing (team standard)</h3>
<p>Use the team's <code>commands/HardStopHomingCommand.java</code> (on main). Copy the file into any project; it only needs Phoenix 6 + WPILib.
It works for any TalonFX mechanism with a hard stop: hood, arm, wrist, elevator bottom.</p>
<ol>
<li><b>SEEK</b>: small voltage toward the stop (soft limits ignored). "On the stop" = current above <code>stallAmps</code> AND rotor speed below <code>stallVelocityRps</code> for <code>stallTimeSec</code>. The first 0.25 s are ignored (start-up current spike).</li>
<li><b>RELAX</b>: coast at 0 V until it stops springing back; that resting point is 0. Only for a stop that is DOWN (gravity holds it there) or with no gravity load.</li>
<li><b>DONE</b>: <code>setPosition(0)</code>, then the <code>onHomed</code> callback (reset the subsystem's target, set a homed flag).</li>
<li><b>Safety</b>: fails (not re-zeroed, DS warning) if it travels more than <code>maxTravelRotations</code> or exceeds <code>timeoutSec</code>.</li>
</ol>
""" + C("""
// In the subsystem (Arm.java on main): numbers are MOTOR (rotor) rotations, whatever the gear ratio
private static final HardStopHomingCommand.Config HOMING = HardStopHomingCommand.Config.GENTLE
    .withSeekVolts(-0.5)          // sign = direction toward the stop
    .withStallAmps(10.0)          // set to ~60% of Homing/<name>/PeakAmps after the first run
    .withStallVelocity(0.3)       // rotor rps: 0.3 = "stopped"
    .withSettle(0.05, 0.25)
    .withMaxTravel(5.0)           // rotor rotations: arm 47.25:1 -> ~38 deg. Small = fails early if direction is wrong
    .withTimeout(5.0);
private boolean homed = false;

public Command home() {
    return new HardStopHomingCommand("Arm", motor, HOMING, this::onHomed, this)
        .withInterruptBehavior(InterruptionBehavior.kCancelIncoming)    // ~1 s, nothing may cut it off
        .withName("Arm home");
}
public Command homeIfNeeded() {
    return home().unless(this::isHomed)
        .withInterruptBehavior(InterruptionBehavior.kCancelIncoming)    // unless() DROPS it: set it again!
        .withName("Arm home if needed");
}
private void onHomed() { targetDeg = 0; homed = true; }    // old target is no longer valid

// RobotContainer: home on the first enable, retry next enable if it failed, operator button re-homes
new Trigger(DriverStation::isEnabled).and(() -> !arm.isHomed()).onTrue(arm.home());
operator.a().onTrue(arm.home());

// If the autos USE the mechanism, home first inside getAutonomousCommand (both as proxies, see 8.3):
Command auto = autoChooser.getSelected();
return Commands.sequence(arm.homeIfNeeded().asProxy(), auto.asProxy()).withName("Auto: " + auto.getName());
""") + """
<table>
<tr><th>Lesson (learned on the 11745 arm)</th><th>Why</th></tr>
<tr><td>Read <b>rotor</b> position/velocity in homing code</td><td><code>getPosition()</code>/<code>getVelocity()</code> are in MECHANISM units when <code>SensorToMechanismRatio</code> is set (arm: 47&times; smaller), so motor-unit thresholds become wrong. Raise rotor signals to 100 Hz (default 4 Hz).</td></tr>
<tr><td>Stall current depends on the motor + voltage, not the mechanism</td><td>The hood's 10 A at &minus;0.5 V also works for the arm. Confirm with PeakAmps.</td></tr>
<tr><td>Home on the <b>first</b> enable only</td><td>Re-homing at every auto&rarr;teleop switch wastes a second and twitches the mechanism.</td></tr>
<tr><td>Make homing non-interruptible</td><td>Otherwise a driver button needing the same subsystem cancels it and the mechanism stays un-zeroed.</td></tr>
<tr><td>Test in sim before the robot</td><td>Simulation found the <code>unless()</code> bug. Phoenix sim runs in real time: sleep 20 ms per loop in a test harness or readings arrive late.</td></tr>
</table>
<p>Better: an absolute encoder (CANcoder / through-bore) fused into the TalonFX (<code>FeedbackSensorSource.FusedCANcoder</code> or <code>RemoteCANcoder</code>), so the mechanism always knows where it is after power-up. Strongly recommended for arms and wrists.</p>
<h3>6.4 Continuous joystick control of a position mechanism (manual mode)</h3>
""" + C("""
public Command manual(DoubleSupplier stick) {                  // stick -1..1
    return run(() -> setPosition(target + stick.getAsDouble() * MANUAL_RATE_PER_LOOP))
        .withName(getName() + " manual");
}
""") + """
<p>Moving the <i>target</i> (not raw voltage) keeps gravity compensation and soft limits active, and the mechanism holds when you let go.</p>

<h2>7. Triggers and robot state</h2>
<p>A <code>Trigger</code> is a boolean the scheduler watches. Buttons are Triggers, but so are sensors and robot conditions.
Building the robot around Triggers is what makes automatic, fast behaviour easy.</p>
<h3>7.1 Where Triggers live</h3>
<ul>
<li>Mechanism facts in the subsystem: <code>indexer.hasPiece</code>, <code>shooter.atSpeed</code>, <code>arm.atTarget</code>.</li>
<li>Robot facts in the Superstructure / RobotState: <code>readyToShoot</code>, <code>inShootingRange</code>, <code>elevatorUp</code>, <code>endgame</code>.</li>
<li>Combine with <code>and()</code>, <code>or()</code>, <code>negate()</code>, <code>debounce()</code>.</li>
</ul>
""" + C("""
// RobotState / Superstructure
public final Trigger inRange   = new Trigger(() -> robotState.distanceToGoal() < MAX_SHOT_METERS);
public final Trigger aimed     = new Trigger(() -> Math.abs(robotState.headingErrorDeg()) < 2.0);
public final Trigger readyToShoot = shooter.atSpeed.and(hood.atTarget).and(aimed).and(inRange);

public final Trigger endgame = new Trigger(() ->
    DriverStation.isTeleopEnabled() && DriverStation.getMatchTime() > 0 && DriverStation.getMatchTime() < 20);
""") + """
<h3>7.2 Game-piece state</h3>
<p>Track what the robot is holding in one place. Most decisions depend on it.</p>
""" + C("""
public enum Piece { NONE, CORAL, ALGAE }          // or NONE, NOTE ... whatever the game has
private Piece piece = Piece.NONE;
public final Trigger holdingPiece = new Trigger(() -> piece != Piece.NONE);
// Update from sensors in one place (e.g. Superstructure.periodicUpdate() called from Robot.robotPeriodic)
""") + """
<p>If the game piece can only be known from sensors, derive it (<code>hasPiece</code> &rarr; <code>Piece.NOTE</code>). If two pieces exist,
use two sensors or a color/distance check, and let the operator override.</p>
<h3>7.3 RobotState: field-aware values</h3>
<ul>
<li>Current pose (from the drivetrain's pose estimator with vision fused).</li>
<li>Distance and field angle to your alliance's target, both in the normal blue-origin field coordinates: <code>distanceToGoal()</code>, <code>angleToGoal()</code>.</li>
<li>Nearest scoring position (closest reef face, closest station): used for auto-align.</li>
<li>Alliance helpers: flip blue-side poses for red (<code>FlippingUtil.flipFieldPose</code> from PathPlanner, or your own).</li>
</ul>

<h2>8. Command composition reference</h2>
<table>
<tr><th>Tool</th><th>What it does</th><th>Ends when</th><th>Typical use</th></tr>
<tr><td><code>a.andThen(b)</code> / <code>sequence(a,b,..)</code></td><td>One after another</td><td>last ends</td><td>Place, then stow</td></tr>
<tr><td><code>a.alongWith(b)</code> / <code>parallel(..)</code></td><td>Together</td><td><b>all</b> end</td><td>Elevator + arm move</td></tr>
<tr><td><code>a.raceWith(b)</code> / <code>race(..)</code></td><td>Together</td><td><b>any</b> ends</td><td>Intake vs timeout</td></tr>
<tr><td><code>deadline(d, others..)</code> / <code>d.deadlineFor(..)</code></td><td>Together</td><td><b>d</b> ends (others cancelled)</td><td>Path drives while intake runs</td></tr>
<tr><td><code>waitUntil(cond)</code></td><td>Waits</td><td>cond true</td><td>Arm starts once elevator is clear</td></tr>
<tr><td><code>waitSeconds(t)</code></td><td>Waits fixed time</td><td>t passed</td><td>Avoid! Use a condition when one exists</td></tr>
<tr><td><code>.until(cond)</code></td><td>Stops a command early</td><td>cond or itself</td><td><code>intake.runVolts(8).until(hasPiece)</code></td></tr>
<tr><td><code>.onlyWhile(cond)</code></td><td>Runs while cond holds</td><td>cond false</td><td>Feed only while aimed</td></tr>
<tr><td><code>.withTimeout(s)</code></td><td>Time limit</td><td>s passed</td><td>Every auto step</td></tr>
<tr><td><code>.onlyIf(c)</code> / <code>.unless(c)</code></td><td>Skip at start</td><td>&mdash;</td><td>Don't score with no piece</td></tr>
<tr><td><code>either(a, b, cond)</code></td><td>Choose at start</td><td>chosen ends</td><td>Place if ready else stow</td></tr>
<tr><td><code>select(map, key)</code></td><td>Choose from many at start</td><td>chosen ends</td><td>Score at selected level</td></tr>
<tr><td><code>defer(supplier, reqs)</code></td><td>Build the command when it starts</td><td>built cmd ends</td><td>Path to the nearest target <i>right now</i></td></tr>
<tr><td><code>.repeatedly()</code></td><td>Restart when done</td><td>never (until interrupted)</td><td>Cycle feed</td></tr>
<tr><td><code>.finallyDo(i -&gt; ..)</code></td><td>Code at the end (normal or interrupted)</td><td>&mdash;</td><td>Stop rollers, set state</td></tr>
<tr><td><code>.withInterruptBehavior(kCancelIncoming)</code></td><td>Cannot be interrupted by new commands</td><td>&mdash;</td><td>Climb once started</td></tr>
<tr><td><code>.asProxy()</code></td><td>Run as separate command; group does not take its requirements (still cancelled with the group)</td><td>&mdash;</td><td>Rare; see 8.3</td></tr>
<tr><td><code>new ScheduleCommand(cmd)</code></td><td>Fire and forget: starts cmd as its own command and ends immediately</td><td>instantly</td><td>Path markers that start a long move</td></tr>
<tr><td><code>.ignoringDisable(true)</code></td><td>Runs while disabled</td><td>&mdash;</td><td>Zero, reset pose</td></tr>
<tr><td><code>.withName("...")</code></td><td>Name for dashboard/logs</td><td>&mdash;</td><td>Always</td></tr>
</table>
<p class="small">Snippets outside subsystems assume <code>import static edu.wpi.first.wpilibj2.command.Commands.*;</code> (so <code>parallel</code>, <code>waitUntil</code>, <code>either</code>... work without the <code>Commands.</code> prefix).</p>
<h3>8.1 Requirements: the rules that cause 90% of bugs</h3>
<ul>
<li>When a command starts, every running command that shares a requirement is <b>interrupted</b> (its <code>end(true)</code> runs).</li>
<li>A group requires the union of its children's requirements <b>for the whole duration</b> of the group, even while a child that used that subsystem has already finished.</li>
<li>Inside <code>parallel</code>/<code>race</code>/<code>deadline</code>, two children may <b>not</b> require the same subsystem (exception at runtime).</li>
<li>A command with <b>no</b> requirements never interrupts anything. That's why <code>new InstantCommand(() -&gt; arm.set(..))</code> without the subsystem argument is dangerous.</li>
<li>When a command ends, the subsystem's default command starts again.</li>
</ul>
<h3>8.2 Command objects are single-use in groups</h3>
<p>A command instance can be in only one group. Always call the factory again (<code>superstructure.stow()</code> each time) instead of
storing one command in a field and reusing it in two places.</p>
<h3>8.3 Proxies (use rarely)</h3>
<p><code>asProxy()</code> lets a long group (an auto) run a child without holding its requirements for the whole auto, so a default
command can run between steps. Useful in complex autos where, e.g., the shooter should return to idle between shots. Downsides:
the child is scheduled separately and can be interrupted by others. Prefer a normal composition first.</p>
<h3>8.3b Pitfalls verified in the WPILib 2026 source</h3>
<ul>
<li><code>.unless()</code> / <code>.onlyIf()</code> / <code>either()</code> build a ConditionalCommand that returns <b>kCancelSelf if either branch is kCancelSelf</b>. Wrapping a <code>kCancelIncoming</code> command silently makes it interruptible. Re-apply <code>.withInterruptBehavior(...)</code> on the outside.</li>
<li>A command from <code>SendableChooser</code> is one instance. Composing it into a group (<code>sequence(x, auto)</code>) works once, then throws the next time the auto is built. <code>Commands.defer</code> also registers it as composed. Use <code>auto.asProxy()</code> (a new proxy each time).</li>
<li>A proxy inside a group: the proxied command is scheduled at the end of that loop and the group checks it the next loop, so <code>sequence(a.asProxy(), b.asProxy())</code> runs a then b correctly. But a proxy is cancelled with its parent: do <b>not</b> use <code>asProxy()</code> to make a marker's move outlive the marker (use <code>ScheduleCommand</code>).</li>
<li>Never mix a non-proxy child that requires subsystem X with a later proxy whose command requires X in the same group: the proxied command interrupts its own parent.</li>
</ul>
<h3>8.4 Patterns you will use every day</h3>
""" + C("""
// Start B partway through A (overlap with a condition)
parallel(elevator.moveTo(H), waitUntil(() -> elevator.getPosition() > CLEAR).andThen(arm.moveTo(A)));

// Do X while waiting for Y, stop X when Y happens
deadline(waitUntil(indexer.hasPiece), intake.runVolts(8), indexer.runVolts(4));

// Try for a while, then give up gracefully
intake.intakeUntilPiece().withTimeout(1.5).andThen(stow());

// Decide at the moment the button is pressed
either(placeAndStow(), stow(), atGoal);

// Rebuild at runtime (target depends on robot pose now)
defer(() -> drivetrain.pathTo(robotState.nearestScoringPose()), Set.of(drivetrain));
""") + """

<h2>9. The Superstructure in depth</h2>
<h3>9.1 Responsibilities</h3>
<ul>
<li>All poses (enum of heights/angles per mechanism).</li>
<li>Safe transitions between poses (wait conditions, intermediate poses).</li>
<li>Robot actions: <code>intake()</code>, <code>prepare(level)</code>, <code>place()</code>, <code>shootWhenReady()</code>, <code>stow()</code>, <code>climb()</code>.</li>
<li>Game-piece state and operator selections (level, piece type, target).</li>
<li>Composite Triggers: <code>atGoal</code>, <code>readyToShoot</code>, <code>elevatorUp</code>.</li>
<li>Driving limits that depend on mechanisms (slow mode when tall).</li>
</ul>
<h3>9.2 Poses with any number of mechanisms</h3>
""" + C("""
public enum Pose {
    //            elevator  arm   wrist
    STOW          (  3.0,  10.5,   0.0),
    INTAKE_GROUND (  0.0,  30.0, -40.0),
    INTAKE_STATION( 10.0,  60.0,  20.0),
    L2            ( 12.0, 150.0,  30.0),
    L3            ( 20.0, 160.0,  30.0),
    L4            ( 25.0, 188.0,  45.0);

    public final double elevator, arm, wrist;
    Pose(double elevator, double arm, double wrist) { this.elevator = elevator; this.arm = arm; this.wrist = wrist; }
}
""") + """
<p>Adding a mechanism = one column. Adding a pose = one line. All buttons and autos pick it up automatically.</p>
<h3>9.3 goTo with safety conditions</h3>
""" + C("""
public Command goTo(Pose target) {
    return runOnce(() -> goal = target)
        .andThen(parallel(
            elevator.moveTo(target.elevator),
            waitUntil(() -> armMayMove(target)).andThen(arm.moveTo(target.arm)),
            waitUntil(() -> wristMayMove(target)).andThen(wrist.moveTo(target.wrist))))
        .withName("Go to " + target);
}
private boolean armMayMove(Pose t) {           // collision rules: one method per mechanism
    return t.arm <= ARM_TUCKED || elevator.getPosition() >= Math.min(ELEVATOR_CLEAR, t.elevator - 0.5);
}
""") + """
<p>Write each collision rule as "when may this mechanism start?". If there is no collision possible, the rule returns <code>true</code> and everything starts together (fastest).</p>
<h3>9.4 Operator selection + driver execution</h3>
""" + C("""
private Pose selectedLevel = Pose.L2;
public Command select(Pose level) {                 // no requirements: can be pressed any time, interrupts nothing
    return Commands.runOnce(() -> { selectedLevel = level; SmartDashboard.putString("Selected", level.name()); })
                   .ignoringDisable(true);
}
public Command prepareSelected() {                  // reads the selection when it starts
    return defer(() -> goTo(selectedLevel), Set.of(elevator, arm, wrist));
}
""") + """
<h3>9.5 Finishing an action safely</h3>
<p>Interrupted actions should leave mechanisms holding where they are, and rollers stopped. Do <b>not</b> automatically retract in
<code>end()</code>: the next command decides. If a retract is needed after a button is released, bind it explicitly with
<code>onFalse(stow())</code>.</p>
<h3>9.6 When to route through an intermediate pose</h3>
<p>If going directly from A to B is unsafe (e.g. intake on the floor to high scoring with a wrist that would hit the bumper),
add a transition rule:</p>
""" + C("""
public Command goToSafely(Pose target) {
    return either(
        goTo(Pose.TRANSIT).andThen(goTo(target)),     // risky jump: pass through a safe pose
        goTo(target),
        () -> needsTransit(goal, target));
}
""") + """
<p>Even then, make <code>TRANSIT</code> a pose the mechanisms only pass through: use <code>setTarget</code>-style overlap or a loose tolerance so the robot doesn't stop there.</p>
<h3>9.7 The Superstructure is only as reliable as its subsystems</h3>
<p>Its logic (order, waits, poses) is deterministic. What it depends on:</p>
<table>
<tr><th>Needs</th><th>If missing</th></tr>
<tr><td>Every mechanism settles inside its tolerance</td><td><code>moveTo</code> never finishes: pose never "done", no rumble, auto waits until timeout</td></tr>
<tr><td>Correct zero (homing / absolute encoder)</td><td>Safety rules ("elevator above X") use wrong positions</td></tr>
<tr><td>Feedforward-based tuning (not just big kP)</td><td>Timing changes with battery and load, overlaps become unsafe</td></tr>
<tr><td>Realistic tolerances (e.g. 1&ndash;2&deg; for a long arm)</td><td>Too tight: slow or never done. Too loose: next step starts during overshoot</td></tr>
</table>
<p><b>Acceptance test:</b> each mechanism's Step Test settles the same way every run; then Score/Stow 20 times on blocks (AtTarget true every time, same duration), and once at ~12.2 V. If no collisions are possible, set the "may move" limits so everything starts together (11745: <code>ELEVATOR_CLEAR_ROT = 0</code>, <code>ARM_TUCKED_DEG = 210</code>).</p>
""")

# ---------------- PART C ----------------
A('<h1 class="part">Part C &mdash; Teleop</h1>')
A("""
<h2>10. Teleop principles</h2>
<div class="box rule"><ol>
<li><b>Buttons express intent, not motor moves.</b> "Intake", "score", "shoot" &mdash; not "elevator to 25".</li>
<li><b>Driver drives and triggers the moment; operator selects.</b> The driver's eyes are on the field: give them few buttons that matter most (intake, score/shoot, align). The operator chooses level, target, mode, and handles overrides.</li>
<li><b>Hold to do, release to safe.</b> For actions with risk (raised elevator, intake deployed), holding the button keeps the action, releasing returns to a safe pose. Nothing gets stuck in a half state.</li>
<li><b>Automate what the robot can know.</b> Stop intaking when the sensor sees a piece. Fire when the shooter is at speed and aimed. Rumble when ready. Humans are slow and inconsistent; sensors aren't.</li>
<li><b>Never block driving.</b> Mechanism commands never require the drivetrain. Drive-assist commands (aim, align) still use the driver's stick for translation.</li>
<li><b>Every automatic action has a manual override</b> (operator button), and a way to cancel (release / a "stow" button).</li>
<li><b>Feedback</b>: rumble on piece acquired / ready / aligned, LEDs for state the drive team must see from far away.</li>
</ol></div>
<h2>11. Binding cookbook</h2>
<table>
<tr><th>Binding</th><th>Behaviour</th><th>Use for</th></tr>
<tr><td><code>onTrue(cmd)</code></td><td>Start on press; runs until it ends or is interrupted</td><td>Go to a pose, select level, zero</td></tr>
<tr><td><code>whileTrue(cmd)</code></td><td>Start on press, cancel on release</td><td>Intake, manual moves, aim-while-held</td></tr>
<tr><td><code>onFalse(cmd)</code></td><td>Start on release</td><td>Stow after holding, place on release</td></tr>
<tr><td><code>toggleOnTrue(cmd)</code></td><td>Press to start, press to cancel</td><td>Avoid for mechanisms (gets out of sync when interrupted); OK for e.g. a "robot-centric" mode</td></tr>
<tr><td><code>a.and(b)</code></td><td>Chord</td><td>Dangerous actions (climb), pit functions</td></tr>
<tr><td><code>.debounce(s)</code></td><td>Must be held s seconds</td><td>"Hold 0.5 s to climb"</td></tr>
<tr><td><code>new Trigger(sensor)</code></td><td>Automatic action</td><td>Auto-stow on piece, rumble</td></tr>
<tr><td><code>.and(RobotModeTriggers.teleop())</code></td><td>Only in teleop</td><td>Automatic actions you don't want in auto</td></tr>
</table>
<h3>11.1 The most useful binding patterns</h3>
""" + C("""
// Hold to intake; the action ends by itself when a piece is in, then stows
driver.leftTrigger().whileTrue(superstructure.intakeGround());
driver.leftTrigger().onFalse(superstructure.stow());

// Hold to raise to the selected level; release to place (if ready) or just stow (if not)
driver.rightTrigger().whileTrue(superstructure.prepareSelected());
driver.rightTrigger().onFalse(either(superstructure.placeAndStow(), superstructure.stow(), superstructure.atGoal));

// Operator picks the level; the driver never has to think about it
operator.a().onTrue(superstructure.select(Pose.L1));
operator.b().onTrue(superstructure.select(Pose.L2));
operator.x().onTrue(superstructure.select(Pose.L3));
operator.y().onTrue(superstructure.select(Pose.L4));

// Automatic: piece acquired -> rumble driver + operator
indexer.hasPiece.and(RobotModeTriggers.teleop()).onTrue(rumble(0.3));

// Panic button: everything to a safe pose, interrupts all mechanism commands
operator.back().onTrue(superstructure.stow());

// Climb: chord + hold, cannot be interrupted once started
operator.start().and(operator.rightBumper()).debounce(0.5).and(superstructure.endgame)
    .onTrue(superstructure.climb().withInterruptBehavior(InterruptionBehavior.kCancelIncoming));
""") + """

<h2>12. Drive features</h2>
<h3>12.1 Slow mode with a real speed (not a multiplier of a multiplier)</h3>
""" + C("""
drivetrain.setDefaultCommand(drivetrain.applyRequest(() -> {
    double maxMps = superstructure.elevatorUp.getAsBoolean() ? TALL_MAX_MPS : MaxSpeed;   // e.g. 1.5 m/s when tall
    double x = MathUtil.applyDeadband(-driver.getLeftY(), 0.08);
    double y = MathUtil.applyDeadband(-driver.getLeftX(), 0.08);
    double r = MathUtil.applyDeadband(-driver.getRightX(), 0.08);
    return drive.withVelocityX(x * maxMps).withVelocityY(y * maxMps).withRotationalRate(r * MaxAngularRate);
}));
// and create the FieldCentric request with .withDeadband(0).withRotationalDeadband(0)
""") + """
<p>Applying the deadband to the <b>stick</b> keeps the feel identical at every speed. Square the inputs (<code>x*Math.abs(x)</code>) for finer control at low speed.</p>
<h3>12.2 Aim while driving (shooting games, facing a target)</h3>
""" + C("""
private final SwerveRequest.FieldCentricFacingAngle aimDrive = new SwerveRequest.FieldCentricFacingAngle()
    .withTargetDirectionPerspective(TargetDirectionPerspectiveValue.BlueAlliance)  // heading is a FIELD angle (59.1)
    .withHeadingPID(6.0, 0, 0)                       // tune: radians of error -> rad/s
    .withDriveRequestType(DriveRequestType.OpenLoopVoltage);

public Command driveWhileAiming(DoubleSupplier x, DoubleSupplier y, Supplier<Rotation2d> heading) {
    return drivetrain.applyRequest(() -> aimDrive
        .withVelocityX(x.getAsDouble()).withVelocityY(y.getAsDouble())
        .withTargetDirection(heading.get())).withName("Drive aiming");
}
// driver.rightBumper().whileTrue(driveWhileAiming(..., robotState::angleToGoal));
""") + """
<p>The driver still translates freely; the robot keeps pointing at the target. Release, and the default drive returns. A second request without the target-perspective line gives "snap to 0/90/180/270" buttons, measured from the driver's view.</p>
<h3>12.3 Auto-align to a scoring position</h3>
""" + C("""
public Command alignTo(Supplier<Pose2d> target) {
    return Commands.defer(
        () -> AutoBuilder.pathfindToPose(target.get(), ALIGN_CONSTRAINTS, 0.0)   // get close fast, avoiding obstacles
                 .andThen(finalAlign(target)),                               // then a small PID to the exact pose
        Set.of(drivetrain)).withName("Align");
}
""") + """
<ul>
<li><code>pathfindToPose</code> uses the navgrid from PathPlanner (edit obstacles in the GUI).</li>
<li>The final align is a simple PID on x, y and heading (a <code>FieldCentricFacingAngle</code> or <code>ApplyRobotSpeeds</code> request) using the vision-fused pose, ending when error &lt; ~2 cm and 1&deg;.</li>
<li>Run the superstructure <code>prepare</code> <b>at the same time</b> as aligning: <code>alignTo(..).alongWith(prepareSelected())</code>.</li>
<li>Bind on <code>whileTrue</code> so the driver can abort by releasing.</li>
<li>Good vision (AprilTags, multi-tag, tuned std devs) is a precondition. Without it, align with a camera's target offset directly.</li>
</ul>
<h3>12.4 Other drive helpers</h3>
<ul>
<li>Robot-centric toggle (for intaking while looking through a camera).</li>
<li>X-lock / brake (<code>SwerveDriveBrake</code>) on a held button for defense.</li>
<li>Reset heading button (you have it) &mdash; and a way to reset the full pose from vision.</li>
<li>Rate limiting the stick (<code>SlewRateLimiter</code>) if the robot tips when tall; better: limit only when the elevator is up.</li>
</ul>

<h2>13. Making sequences fast</h2>
""" + timeline_svg + """
<table>
<tr><th>Technique</th><th>How</th><th>Gain</th></tr>
<tr><td><b>Overlap</b></td><td>Parallel moves with "may start" conditions instead of sequences</td><td>30&ndash;50% per transition</td></tr>
<tr><td><b>Pre-position</b></td><td>Start <code>prepare(level)</code> while driving to the target (button held while aligning; marker in auto)</td><td>The whole mechanism time disappears</td></tr>
<tr><td><b>Start on "close enough"</b></td><td>The next step waits for a looser condition (elevator within 2 rot) when the game allows</td><td>Removes settling time</td></tr>
<tr><td><b>Fire when ready</b></td><td>Shoot/place as soon as the Trigger is true, not after a fixed delay</td><td>No wasted time, no early shots</td></tr>
<tr><td><b>Idle speeds</b></td><td>Shooter idles at 40% instead of 0</td><td>Spin-up 1 s &rarr; 0.3 s</td></tr>
<tr><td><b>Tuned profiles</b></td><td>Motion Magic cruise/accel at ~90% of physical max (the tuning guides)</td><td>Often the biggest gain</td></tr>
<tr><td><b>Right tolerances</b></td><td>As loose as scoring allows, velocity check instead of long debounce</td><td>0.1&ndash;0.3 s per move</td></tr>
<tr><td><b>No <code>waitSeconds</code></b></td><td>Replace every fixed wait with a sensor or condition</td><td>Consistency + speed</td></tr>
<tr><td><b>Auto-stow</b></td><td>Stow starts the instant the piece leaves (sensor), not when the driver reacts</td><td>~0.3 s per cycle</td></tr>
<tr><td><b>Do work on the way</b></td><td>Index, spin up, aim, and move the superstructure while driving</td><td>Cycle time</td></tr>
</table>
<div class="box warn">Fast is only useful if it is repeatable. Measure cycle times in practice (log timestamps of "piece acquired" and "scored"). Change one thing at a time.</div>
""")

A("""
<h2>14. Shooting-game playbook</h2>
<p>Any game where you launch pieces at a target (notes, balls, cargo, fuel). Typical mechanisms: intake, indexer/feeder, shooter flywheel(s), hood or pivot, maybe a turret.</p>
<h3>14.1 Robot actions</h3>
<table>
<tr><th>Action</th><th>What happens</th><th>Ends when</th></tr>
<tr><td><code>intake()</code></td><td>Deploy intake (if it pivots), run intake + indexer</td><td>Indexer sees the piece (then auto-stow, indexer stops)</td></tr>
<tr><td><code>prepareShot()</code></td><td>Shooter spins to the speed for current distance; hood tracks the angle for current distance</td><td>Never (runs while held)</td></tr>
<tr><td><code>shootWhenReady()</code></td><td>prepareShot + wait for readyToShoot + feed until the piece is gone</td><td>Piece gone (+ small delay)</td></tr>
<tr><td><code>eject()</code></td><td>Reverse everything</td><td>While held</td></tr>
<tr><td><code>passShot()</code></td><td>Fixed low-speed shot to a teammate/field area</td><td>Piece gone</td></tr>
</table>
<h3>14.2 Distance-based setpoints</h3>
""" + C("""
private static final InterpolatingDoubleTreeMap SHOOTER_RPS = new InterpolatingDoubleTreeMap();
private static final InterpolatingDoubleTreeMap HOOD_DEG    = new InterpolatingDoubleTreeMap();
static {
    // distance (m) -> value; fill from real shots at 5-8 distances
    SHOOTER_RPS.put(1.5, 45.0);  HOOD_DEG.put(1.5, 52.0);
    SHOOTER_RPS.put(3.0, 55.0);  HOOD_DEG.put(3.0, 38.0);
    SHOOTER_RPS.put(5.0, 68.0);  HOOD_DEG.put(5.0, 27.0);
}
""") + """
<p>Build the table on a practice field: shoot from marked distances, adjust until 9/10 go in, write the pair down. Log the distance with every shot.</p>
<h3>14.3 Shoot when ready</h3>
""" + C("""
public Command prepareShot() {
    return parallel(
        shooter.spinUp(() -> SHOOTER_RPS.get(robotState.distanceToGoal())),
        hood.track(() -> HOOD_DEG.get(robotState.distanceToGoal()))).withName("Prepare shot");
}

/** Feed as soon as everything is ready. Requires only the indexer, so it never interrupts aiming or spin-up. */
public Command feedWhenReady() {
    return waitUntil(readyToShoot)                                  // at speed + hood + aimed + in range
        .andThen(indexer.feed())                                    // feed until the sensor clears
        .andThen(waitSeconds(0.08))                                 // piece fully out of the wheels
        .withName("Feed when ready");
}

/** Self-contained version (one button, and for autos): prepare + feed when ready. */
public Command shootWhenReady() {
    return deadline(feedWhenReady(), prepareShot()).withName("Shoot when ready");
}

// Bindings: hold RB = aim + prepare (two separate commands); RT = fire as soon as ready
driver.rightBumper().whileTrue(driveWhileAiming(xStick, yStick, robotState::angleToGoal));
driver.rightBumper().whileTrue(superstructure.prepareShot());
driver.rightTrigger().whileTrue(superstructure.feedWhenReady());
""") + """
<div class="box"><b>Why aim and prepare are two separate bindings:</b> a group requires the union of its children. If RB ran
<code>aim.alongWith(prepare)</code> as one group, any command that needs the shooter would cancel the <i>whole</i> group, including aiming.
Bound separately, each one is interrupted only by commands that need its own subsystems. <code>feedWhenReady</code> needs only the
indexer, so it interrupts neither. If the driver presses RT without RB, nothing fires (readyToShoot stays false): use
<code>shootWhenReady</code> on a button if you want one-button shooting.</div>
<h3>14.4 Shooting on the move (advanced)</h3>
<p>Aim at a virtual target shifted by robot velocity &times; flight time: <code>virtualGoal = goal &minus; robotFieldVelocity &times; tFlight(distance)</code>.
Iterate twice (flight time depends on distance). Only attempt once stationary shooting is perfect.</p>
<h3>14.5 Checklist for shooters</h3>
<ul>
<li>Flywheel: coast, VelocityVoltage, kV from characterization, tight <code>atSpeed</code> tolerance (e.g. &plusmn;2% ) with a short debounce.</li>
<li>Measure recovery time between shots; add a check that speed recovered before the next feed.</li>
<li>Indexer must hold the piece away from the flywheel until feeding (sensor position matters).</li>
<li>Log: distance, target speed, actual speed, hood target/actual at the moment of every feed.</li>
</ul>

<h2>15. Pick-and-place playbook</h2>
<p>Any game where you pick pieces up and place them at heights/positions (cones/cubes, coral/algae, hatches). Typical mechanisms: elevator, arm, wrist, gripper/end-effector, maybe a ground intake.</p>
<h3>15.1 Robot actions</h3>
<table>
<tr><th>Action</th><th>What happens</th><th>Ends when</th></tr>
<tr><td><code>intakeGround()</code> / <code>intakeStation()</code></td><td>Go to intake pose + run gripper</td><td>Gripper sensor sees piece &rarr; stow</td></tr>
<tr><td><code>select(level)</code></td><td>Operator chooses the target level / side</td><td>Instantly</td></tr>
<tr><td><code>prepareSelected()</code></td><td>Go to the selected pose (safe order), hold there</td><td>At goal (keeps holding)</td></tr>
<tr><td><code>place()</code></td><td>Release the piece (outtake / open), optional small "score motion" (wrist flick, elevator drop)</td><td>Piece gone</td></tr>
<tr><td><code>placeAndStow()</code></td><td>place then stow</td><td>Stowed</td></tr>
<tr><td><code>stow()</code></td><td>Safe travel pose</td><td>Stowed</td></tr>
</table>
<h3>15.2 Piece-dependent setpoints</h3>
""" + C("""
// Different pieces need different poses for the same "level"
private Pose poseFor(Level level, Piece piece) {
    return switch (piece) {
        case CORAL -> switch (level) { case L1 -> Pose.CORAL_L1; case L2 -> Pose.CORAL_L2;
                                       case L3 -> Pose.CORAL_L3; case L4 -> Pose.CORAL_L4; };
        case ALGAE -> level == Level.L4 ? Pose.ALGAE_NET : Pose.ALGAE_PROCESSOR;
        case NONE  -> Pose.STOW;
    };
}
public Command prepareSelected() {
    return defer(() -> goTo(poseFor(selectedLevel, piece)), Set.of(elevator, arm, wrist));
}
""") + """
<h3>15.3 The full scoring cycle (one button for the driver)</h3>
""" + C("""
// Driver holds RT near the target: robot aligns AND the superstructure rises at the same time.
driver.rightTrigger().whileTrue(
    drivetrain.alignTo(robotState::nearestScoringPose).alongWith(superstructure.prepareSelected()));

// Releasing RT: if everything is in place, place and stow; otherwise just stow (aborted).
driver.rightTrigger().onFalse(
    either(superstructure.placeAndStow(), superstructure.stow(),
           superstructure.atGoal.and(drivetrain.atPose)));

// Alternative "automatic" style: place by itself as soon as aligned and at height
// superstructure.atGoal.and(drivetrain.atPose).and(driver.rightTrigger())
//     .onTrue(superstructure.placeAndStow());
""") + """
<h3>15.4 Checklist for pick-and-place</h3>
<ul>
<li>A reliable "have piece" sensor in the gripper. Everything automatic depends on it.</li>
<li>Stow pose that is safe to drive fast and to get hit in.</li>
<li>Collision rules written down as a drawing (which mechanism may move when), then coded in <code>mayMove</code> methods.</li>
<li>Operator display: selected level and piece type, big and colored on the dashboard / LEDs.</li>
<li>Tune the placing motion for repeatability, then speed.</li>
</ul>

<h2>16. Intake, endgame, defense, overrides</h2>
<h3>16.1 Intake patterns</h3>
""" + C("""
public Command intakeGround() {
    return deadline(
            waitUntil(gripper.hasPiece),                 // ends the whole thing
            goTo(Pose.INTAKE_GROUND),                    // moves, then (finished) the others keep running
            gripper.runVolts(INTAKE_V))
        .andThen(runOnce(() -> piece = Piece.CORAL))
        .andThen(stow())
        .withName("Intake ground");
}
""") + """
<ul>
<li>Hold-to-intake + auto-stow on piece is the best default: the driver doesn't need to release precisely.</li>
<li>Keep a small holding voltage on grippers that can lose the piece when hit (or brake mode).</li>
<li>Jam handling: if the intake current stays high and no piece arrives for 0.5 s, reverse briefly (<code>repeatedly()</code> pattern) &mdash; or give the operator an eject button.</li>
</ul>
<h3>16.2 Endgame / climb</h3>
<ul>
<li>Lock out climbing until endgame (<code>endgame</code> Trigger) unless an override chord is held.</li>
<li>Climb sequence = superstructure poses + climber moves, <code>withInterruptBehavior(kCancelIncoming)</code> once committed.</li>
<li>Slow drive and robot-centric mode automatically while climbing.</li>
<li>Climber holds with brake mode and/or a ratchet; never rely on the motor alone after the match ends (robot is disabled).</li>
</ul>
<h3>16.3 Defense</h3>
<ul><li>X-lock while held. Stow mechanisms automatically when defense mode starts. Full-speed drive.</li></ul>
<h3>16.4 Overrides the operator must always have</h3>
<table>
<tr><th>Override</th><th>Why</th></tr>
<tr><td>Stow / cancel everything</td><td>Recover from any weird state</td></tr>
<tr><td>Manual nudge per mechanism</td><td>Fix a pose live (e.g. a bent field element)</td></tr>
<tr><td>Eject</td><td>Clear jams, drop wrong piece</td></tr>
<tr><td>Set piece state manually</td><td>Sensor failure</td></tr>
<tr><td>Disable vision / auto-align</td><td>Camera failure, field lighting</td></tr>
<tr><td>Re-zero mechanisms</td><td>Encoder slip</td></tr>
<tr><td>Force shoot (ignore readyToShoot)</td><td>A Trigger that never becomes true</td></tr>
</table>

<h2>17. Controller layouts</h2>
<p>Decide the layout with the drivers <b>before</b> coding, write it on a printed picture of the controller, and keep it stable during the season.</p>
<h3>17.1 Shooting game</h3>
<table>
<tr><th>Control</th><th>Driver</th><th>Operator</th></tr>
<tr><td>Left stick</td><td>Translate</td><td>Manual hood/arm (when manual mode)</td></tr>
<tr><td>Right stick</td><td>Rotate</td><td>&mdash;</td></tr>
<tr><td>LT</td><td>Hold: intake (auto-stops on piece)</td><td>Eject</td></tr>
<tr><td>RT</td><td>Hold: shoot when ready</td><td>Force feed (override)</td></tr>
<tr><td>RB</td><td>Hold: aim + prepare shot</td><td>Spin up (no aim) for passing</td></tr>
<tr><td>LB</td><td>Robot-centric while held</td><td>&mdash;</td></tr>
<tr><td>A/B/X/Y</td><td>Snap heading 0/90/180/270</td><td>Shot presets (subwoofer / podium / pass / amp)</td></tr>
<tr><td>D-pad</td><td>&mdash;</td><td>Nudges</td></tr>
<tr><td>Back / Start</td><td>Reset heading</td><td>Stow all / climb chord</td></tr>
</table>
<h3>17.2 Pick-and-place game</h3>
<table>
<tr><th>Control</th><th>Driver</th><th>Operator</th></tr>
<tr><td>Sticks</td><td>Drive</td><td>Manual elevator / wrist (manual mode)</td></tr>
<tr><td>LT</td><td>Hold: intake ground</td><td>Eject</td></tr>
<tr><td>LB</td><td>Hold: intake station (+ align to station)</td><td>Piece type override</td></tr>
<tr><td>RT</td><td>Hold: align + prepare selected; release: place &amp; stow</td><td>&mdash;</td></tr>
<tr><td>RB</td><td>Prepare only (no align)</td><td>&mdash;</td></tr>
<tr><td>A/B/X/Y</td><td>&mdash;</td><td>Select L1/L2/L3/L4</td></tr>
<tr><td>D-pad left/right</td><td>&mdash;</td><td>Select left/right scoring side</td></tr>
<tr><td>Back / Start</td><td>Reset heading</td><td>Stow all / climb chord</td></tr>
</table>
<div class="box">Keep SysId, tuning and pit functions on a <b>third controller</b> (port 2) or behind chords that cannot be pressed by accident. Never on the driver's main buttons.</div>
""")

# ---------------- PART D ----------------
A('<h1 class="part">Part D &mdash; Autonomous</h1>')
A("""
<h2>18. Auto architecture</h2>
<div class="box rule"><ol>
<li>Autos are built from the <b>same</b> Superstructure actions as teleop, registered as named commands (PathPlanner) or bound to trajectory Triggers (Choreo).</li>
<li>Every step that waits for something has a <b>timeout</b>, so a missed piece never freezes the auto.</li>
<li>Mechanisms move <b>while driving</b> (markers / triggers), never after arriving if it can be avoided.</li>
<li>Decisions happen at runtime: skip a shot if no piece, go to the next piece if one was missed.</li>
<li>The auto resets odometry to its start pose (alliance-flipped) and uses vision when available.</li>
</ol></div>
<h3>18.1 Named-command catalog</h3>
""" + C("""
private void registerNamedCommands() {
    // Instant (markers): start and finish immediately
    //  ScheduleCommand starts the real move as its own command, so it keeps going after the marker ends
    NamedCommands.registerCommand("prep_L4",     new ScheduleCommand(superstructure.goTo(Pose.L4).withTimeout(3.0)));
    NamedCommands.registerCommand("spin_up",     new ScheduleCommand(superstructure.prepareShot().withTimeout(4.0)));
    // Blocking (auto blocks): finish when done, always with a timeout
    NamedCommands.registerCommand("score_L4",    superstructure.goTo(Pose.L4).andThen(superstructure.placeAndStow()).withTimeout(2.5));
    NamedCommands.registerCommand("shoot",       superstructure.shootWhenReady().withTimeout(2.0));
    NamedCommands.registerCommand("stow",        superstructure.stow().withTimeout(1.5));
    // Duration (event zones / marker ranges): run while the robot is in a section of the path
    NamedCommands.registerCommand("intake",      superstructure.intakeGround().withTimeout(3.0));
}
""") + """
<table>
<tr><th>Naming convention</th><th>Meaning</th></tr>
<tr><td><code>prep_*</code>, <code>spin_*</code></td><td>Instant: starts a move, finishes immediately. Safe in markers.</td></tr>
<tr><td><code>score_*</code>, <code>shoot</code>, <code>stow</code></td><td>Blocking: finishes when the action is complete. For auto blocks.</td></tr>
<tr><td><code>intake</code>, <code>*_while</code></td><td>Runs until a condition; for zones / deadline sections.</td></tr>
</table>
<p>Register all named commands <b>before</b> <code>AutoBuilder.buildAutoChooser()</code> and before any auto is loaded.</p>

<h2>19. PathPlanner patterns</h2>
<h3>19.1 Blocks, markers, event triggers, zones</h3>
<table>
<tr><th>Tool</th><th>Behaviour</th><th>Use for</th></tr>
<tr><td>Named command <b>block</b> in an auto</td><td>Auto waits for it to finish</td><td>Score/shoot after arriving</td></tr>
<tr><td><b>Parallel / deadline / race groups</b> in the auto editor</td><td>Same as code groups</td><td>Follow path (deadline) while intaking</td></tr>
<tr><td>Event <b>marker</b> on a path (point)</td><td>Starts the command at that point while the path continues; cancelled if still running when the path ends</td><td>Prepare/raise before arriving</td></tr>
<tr><td>Event marker with an <b>end position</b> (range)</td><td>Runs during that section, cancelled at the end of it</td><td>Intake only near the piece</td></tr>
<tr><td><code>new EventTrigger("name")</code> in code</td><td>A Trigger true at that marker (point) or during that range</td><td>Bind behaviour in code: <code>.onTrue(..)</code>, <code>.whileTrue(..)</code></td></tr>
<tr><td>Constraint zones</td><td>Slower speed in a section</td><td>Precise pickup, near walls</td></tr>
<tr><td>Rotation targets / point-towards zones</td><td>Robot faces a direction during a section</td><td>Face the target while driving to shoot</td></tr>
</table>
""" + C("""
// Code-side event triggers (create once, e.g. in RobotContainer constructor)
new EventTrigger("intake").whileTrue(superstructure.intakeGround());
new EventTrigger("prep_L4").onTrue(superstructure.goTo(Pose.L4));   // scheduled by the trigger: not cancelled when the path ends
""") + """
<h3>19.2 Dynamic decisions with PathPlanner</h3>
""" + C("""
// Score only if we actually have the piece; otherwise skip straight to the next path
Command scoreIfHolding = superstructure.placeAndStow().onlyIf(superstructure.holdingPiece);

// If we missed the piece, try the next one instead of driving to score empty
Command next = either(AutoBuilder.followPath(toScore), AutoBuilder.followPath(toNextPiece), superstructure.holdingPiece);
""") + """
<h3>19.3 Rules</h3>
<ul>
<li>Marker commands should be instant or short: if the path ends first, they are cancelled.</li>
<li>A blocking command as marker is fine if it finishes before the path ends (e.g. stow).</li>
<li>Path speeds in autos: start slow (50%), increase after each successful run.</li>
<li>Re-check marker positions after making mechanisms faster or slower.</li>
</ul>

<h2>20. Choreo patterns (trigger-based autos)</h2>
<p>ChoreoLib's <code>AutoFactory</code> builds autos as a set of Triggers on trajectories. It is the cleanest way to express "while driving
this trajectory, at this event, do that" and to branch based on sensors. (The <code>choreoLib</code> branch already uses ChoreoLib.)</p>
""" + C("""
public AutoRoutine twoPiece() {
    AutoRoutine routine = autoFactory.newRoutine("TwoPiece");
    AutoTrajectory toReef    = routine.trajectory("StartToReef");
    AutoTrajectory toStation = routine.trajectory("ReefToStation");
    AutoTrajectory backToReef = routine.trajectory("StationToReef");

    // Start: reset pose then drive
    routine.active().onTrue(Commands.sequence(toReef.resetOdometry(), toReef.cmd()));

    // Raise while driving (event named "raise" placed in the Choreo GUI)
    toReef.atTime("raise").onTrue(superstructure.goTo(Pose.L4));

    // Arrived: place, then go to the station
    toReef.done().onTrue(Commands.sequence(superstructure.placeAndStow().withTimeout(1.5), toStation.cmd()));

    // Intake for the whole station trajectory and a bit after
    toStation.active().whileTrue(superstructure.intakeGround());

    // Branch: only go back to score if we actually got a piece
    toStation.done().and(superstructure.holdingPiece).onTrue(backToReef.cmd());
    backToReef.atTime("raise").onTrue(superstructure.goTo(Pose.L4));
    backToReef.done().onTrue(superstructure.placeAndStow().withTimeout(1.5));
    return routine;
}
""") + """
<ul>
<li>Commands started by routine Triggers are normal scheduled commands: make them end by themselves (sensor, arrival) or give them timeouts, so nothing keeps running into teleop.</li>
<li>Choreo trajectories are time-optimal for your robot's real limits: put the measured max speed, acceleration and the robot's mass/MOI into the Choreo robot config.</li>
<li>Choose <b>one</b> auto system per season if you can. Both are fine; mixing doubles the maintenance.</li>
</ul>

<h2>21. Auto recipes</h2>
<h3>21.1 Fast multi-piece structure</h3>
<ol>
<li><b>Preload:</b> superstructure moves / shooter spins up during the first path (marker at 0 s). Score the moment you arrive (blocking score with timeout).</li>
<li><b>Pickup:</b> path to the piece with intake running in a deadline group (path = deadline). Constraint zone slows down near the piece.</li>
<li><b>Return:</b> raise / spin up with a marker halfway back. Score on arrival.</li>
<li><b>Repeat;</b> last action: stow and drive to a good teleop start position.</li>
</ol>
<h3>21.2 Shoot-on-the-fly in auto</h3>
<p>For shooting games: run <code>prepareShot()</code> for the whole auto as a deadline partner (or Choreo <code>routine.active().whileTrue(...)</code>), and feed with a marker or trigger the moment <code>readyToShoot</code> is true during the path.</p>
<h3>21.3 Auto checklist</h3>
<ul>
<li>Every blocking step has a timeout. Every intake has a "didn't get it" branch.</li>
<li>Starting pose correct for both alliances (flip enabled). Test both on a practice field.</li>
<li>Gyro / heading reset to the auto start pose at auto start.</li>
<li>Run each auto at 50% speed first, then raise. Record a log of every run.</li>
<li>Have a simple fallback auto (leave + preload) that always works.</li>
<li>Default auto in the chooser = the safe fallback, not "None".</li>
</ul>
""")

# ---------------- PART E ----------------
A('<h1 class="part">Part E &mdash; Reliability</h1>')
A("""
<h2>22. Logging and debugging</h2>
<p class="small">Full guide with layouts and diagnosis: §66 to §69.</p>
<table>
<tr><th>Tool</th><th>What for</th></tr>
<tr><td><b>Hoot logs</b> (Phoenix <code>SignalLogger</code>)</td><td>Every TalonFX/Pigeon/CANcoder signal at high rate. Best for tuning and motor issues. View in Phoenix Tuner / AdvantageScope.</td></tr>
<tr><td><b>WPILib DataLog</b> (<code>DataLogManager.start()</code>) + <b>Epilogue</b> (<code>@Logged</code>)</td><td>Automatic logging of your subsystem fields, commands, NetworkTables, DS data, to a .wpilog on the roboRIO / USB.</td></tr>
<tr><td><b>AdvantageKit</b></td><td>Full "log replay" framework (IO layers). Most powerful, more structure to learn. Consider for next season after kickoff training.</td></tr>
<tr><td><b>AdvantageScope</b></td><td>View logs: graphs, 3D field, swerve states, mechanisms. Use it after every practice match.</td></tr>
<tr><td><b>Scheduler widget</b> <code>SmartDashboard.putData(CommandScheduler.getInstance())</code></td><td>See which commands are running live. Works because every command has a name.</td></tr>
<tr><td><b>Alerts</b> (<code>edu.wpi.first.wpilibj.Alert</code>)</td><td>Persistent warnings on the dashboard: motor disconnected, camera offline, low battery, tuning mode on.</td></tr>
</table>
""" + C("""
// Robot constructor
DataLogManager.start();
DriverStation.startDataLog(DataLogManager.getLog());
SmartDashboard.putData(CommandScheduler.getInstance());

// Log command starts/ends with names (great for finding "why did it stop?")
CommandScheduler.getInstance().onCommandInitialize(c -> DataLogManager.log("START " + c.getName()));
CommandScheduler.getInstance().onCommandInterrupt(c -> DataLogManager.log("INTERRUPT " + c.getName()));

// Subsystem
private final Alert disconnected = new Alert("Arm motor disconnected", Alert.AlertType.kError);
@Override public void periodic() { disconnected.set(!motor.isConnected()); ... }
""") + """
<p><b>Debug method:</b> reproduce, open the log, look at (1) which command was running (2) target vs actual (3) voltage/current (4) battery. 90% of "the code is broken" are a wrong command interrupting another, a sensor, or a brownout.</p>

<h2>23. Simulation and testing</h2>
<p class="small">Working code and the tests to write: §70 and §71.</p>
<ul>
<li><b>Run the robot in simulation</b> (WPILib "Simulate Robot Code"): bindings, sequences, autos, dashboards can all be checked before the robot exists. Phoenix 6 motors work in sim; add simple physics (<code>ElevatorSim</code>, <code>SingleJointedArmSim</code>, <code>FlywheelSim</code>) to see motion.</li>
<li><b>Mechanism2d</b> on the dashboard shows the elevator and arm moving: perfect for checking the Superstructure order.</li>
<li><b>Unit tests</b> (<code>src/test/java</code>) for pure logic: pose selection, interpolation tables, collision rules (<code>armMayMove</code>).</li>
<li><b>Test plan per feature</b>: on blocks &rarr; slow &rarr; full speed &rarr; with game piece &rarr; under defense.</li>
</ul>

<h2>24. Performance and electrical</h2>
<p class="small">More: CAN §33, current limits §42, event routine §72.</p>
<table>
<tr><th>Topic</th><th>Rule</th></tr>
<tr><td>Loop time</td><td>Keep robot loop &lt; 20 ms. "Loop overrun" warnings mean something is slow: no blocking CAN config calls in periodic, no heavy allocations, no printing every loop.</td></tr>
<tr><td>Configs</td><td>Apply motor configs once at startup (with retries, as in your subsystems). Change only small config groups live (tuning mode).</td></tr>
<tr><td>Status signals</td><td>Raise frequency only for signals you use (100&ndash;250 Hz), lower the rest; use <code>BaseStatusSignal.refreshAll</code> once per loop per subsystem. Consider <code>optimizeBusUtilization()</code>.</td></tr>
<tr><td>CAN</td><td>Keep CANivore utilization &lt; 70%. Swerve + mechanisms on the CANivore.</td></tr>
<tr><td>Current limits</td><td>Every motor: stator limit for the mechanism, supply limit to protect the battery. Prevents brownouts when everything moves at once.</td></tr>
<tr><td>Brownout</td><td>Watch battery voltage in logs; if it dips &lt; 7 V when all mechanisms move, lower supply limits or stagger peak loads.</td></tr>
<tr><td>Battery</td><td>Number batteries, log which one is used, test resistance, never use one &lt; 12.5 V at rest for a match.</td></tr>
</table>

<h2>25. Tuning workflow (every mechanism)</h2>
<p class="small">Short version. Step by step with numbers for each mechanism: Part G, from §35.</p>
<ol>
<li>Mechanical check: free motion, no binding, correct direction, gear ratio in code.</li>
<li>Units: <code>SensorToMechanismRatio</code> so positions are in real units (rotations of the mechanism, degrees, metres).</li>
<li>Soft limits + current limits + safe test speeds.</li>
<li>Feedforward first: kG &rarr; kS &rarr; kV &rarr; kA (dashboard tests, as in the Elevator/Arm guides).</li>
<li>Feedback: kP up until slight overshoot, back off; add kD to damp; kI = 0.</li>
<li>Profile: cruise velocity and acceleration to ~90% of measured max, then jerk for smoothness.</li>
<li>Tolerances and at-target checks.</li>
<li>Copy values into code, commit with a message like "arm tuned (kP, kD, date, event)".</li>
</ol>

<h2>25b. Live tuning dashboards (team standard)</h2>
<p>Every mechanism gets a <code>tuning/&lt;Mech&gt;Tuning.java</code> (see ElevatorTuning, ArmTuning on main) behind a <code>*_TUNING_MODE</code> flag in RobotContainer, plus an Elastic layout in <code>src/main/deploy/&lt;mech&gt;-tuning.json</code>.</p>
<ul>
<li>The subsystem exposes <code>applyGains</code>, <code>applyProfile</code>, <code>applyCurrentLimits</code> and getters; the tuning class publishes editable values (applied live, even disabled) and test buttons (kG/kS ramp, kV/kA sweep with least-squares fit, step test, hold-gravity-only, apply measured FF, print constants).</li>
<li>Tests run only when enabled; values reset to the Java constants on reboot until copied in with "Print Constants".</li>
<li><b>Elastic layout JSON:</b> <code>x, y, width, height</code> (and graph min/max) must be written as decimals (<code>256.0</code>); whole numbers are ignored and every widget lands at the top-left. Design each tab for the drivers' screen (11745: 10&times;5 cells at grid 128). Serve layouts with <code>WebServer.start(5800, deployDir)</code> for "Download From Robot".</li>
<li>A PDF tuning guide per mechanism lives in <code>docs/</code> (Elevator, Arm).</li>
</ul>
<h2>26. Git and competition workflow</h2>
<ul>
<li><b>main = always deployable.</b> Only merge into main what was tested on the robot.</li>
<li><b>Feature branches</b> for every change (<code>feature/shooter-table</code>), merged after testing.</li>
<li><b>Tag every event deploy</b>: <code>git tag event1-qual12</code>, so you can go back to the exact code that worked.</li>
<li>Commit after every tuning session with real numbers in the message.</li>
<li>Pin vendordep versions for the season; update only between events and test after.</li>
<li>Before each event: tuning modes off (<code>*_TUNING_MODE = false</code>), test controller mapping, all autos tested both alliances, default auto set.</li>
<li><b>VS Code: never keep tabs with unsaved changes (&#9679;) across <code>git pull</code>/<code>checkout</code>.</b> The tab keeps the old file; saving it overwrites the new code (this happened twice to Arm.java). Turn on File &rarr; Auto Save, or Save All before pulling. Red errors right after a pull usually mean a stale tab: "File: Revert File", then "Java: Clean Java Language Server Workspace".</li>
<li>Pit laptop: repository cloned and building offline (<code>./gradlew build --offline</code>), WPILib installed, Elastic/AdvantageScope layouts saved.</li>
</ul>
<h3>Pre-match checklist (print it)</h3>
<table>
<tr><td>Battery &gt; 12.5 V, logged</td><td>Correct auto selected + alliance</td><td>Robot placed at the auto start pose</td></tr>
<tr><td>Mechanisms zeroed / stowed</td><td>Controllers in correct ports (DS USB order)</td><td>Cameras connected (dashboard alerts empty)</td></tr>
</table>

<h2>27. Common mistakes (and the fix)</h2>
<table>
<tr><th>Mistake</th><th>Symptom</th><th>Fix</th></tr>
<tr><td>Command without requirements</td><td>Two buttons fight, mechanisms jump</td><td>Use subsystem factories (<code>runOnce</code> inside the subsystem)</td></tr>
<tr><td>Retract in <code>end()</code></td><td>Mechanism goes down when you nudge or interrupt</td><td>Hold in place; bind retract explicitly with <code>onFalse</code></td></tr>
<tr><td><code>toggleOnTrue</code> for mechanisms</td><td>Toggle out of sync after an interrupt</td><td>Two buttons, or hold-to-do + release-to-safe</td></tr>
<tr><td><code>waitSeconds</code> instead of conditions</td><td>Slow, inconsistent, breaks when tuned faster</td><td><code>waitUntil(atTarget)</code>, sensors</td></tr>
<tr><td>No timeouts in auto</td><td>Auto freezes after a missed piece</td><td><code>.withTimeout()</code> on every blocking step</td></tr>
<tr><td>Reusing one command instance in two groups</td><td>Exception at startup</td><td>Call the factory each time</td></tr>
<tr><td>Same subsystem twice in a parallel group</td><td>Exception</td><td>Sequence them or split responsibilities</td></tr>
<tr><td>Setpoints copied in bindings, autos, commands</td><td>Changing one value doesn't change all</td><td>Pose enum in Superstructure</td></tr>
<tr><td>Raw voltage for manual control of an arm</td><td>Arm falls when released</td><td>Move the target (keeps gravity FF)</td></tr>
<tr><td>Huge kP, no kD</td><td>Oscillation / chatter at target</td><td>Better feedforward, lower kP, add kD</td></tr>
<tr><td>SysId/tuning buttons on driver controller</td><td>Random behaviour in matches</td><td>Third controller or chords; tuning mode off</td></tr>
<tr><td>Forgetting alliance flip</td><td>Auto drives into the wall on red</td><td>Paths flipped by AutoBuilder / Choreo; test both</td></tr>
<tr><td>Not logging</td><td>"It worked in the pit"</td><td>DataLog + hoot always on, review after matches</td></tr>
<tr><td>Changing code at events without testing</td><td>Broken robot next match</td><td>Small changes, test on the practice field, tag deploys</td></tr>
</table>

<h2>28. What else you should know</h2>
<table>
<tr><th>Topic</th><th>Why it matters</th><th>Level</th></tr>
<tr><td>Java: lambdas, method references, <code>Supplier</code>/<code>BooleanSupplier</code>/<code>DoubleSupplier</code>, enums, switch expressions, records</td><td>The command-based API is built on them</td><td>Must</td></tr>
<tr><td>Command-based framework (WPILib docs: "Command-Based Programming")</td><td>Everything in this document</td><td>Must</td></tr>
<tr><td>Feedforward + PID + motion profiles</td><td>Fast and repeatable mechanisms</td><td>Must</td></tr>
<tr><td>Phoenix 6 (configs, control requests, status signals, sim)</td><td>Your motors</td><td>Must</td></tr>
<tr><td>Swerve kinematics, odometry, field coordinates, alliance flipping</td><td>Autos and aiming</td><td>Must</td></tr>
<tr><td>Pose estimation + AprilTag vision (PhotonVision or Limelight), std devs</td><td>Auto-align, shooting from anywhere</td><td>Must (on-season)</td></tr>
<tr><td>PathPlanner and/or Choreo</td><td>Autos</td><td>Must</td></tr>
<tr><td>Git (branches, merge, tags, revert)</td><td>Not losing working code</td><td>Must</td></tr>
<tr><td>Logging + AdvantageScope</td><td>Debugging in minutes, not hours</td><td>Must</td></tr>
<tr><td>System identification (SysId) and the WPILib units library</td><td>Accurate feedforwards, no unit mistakes</td><td>Should</td></tr>
<tr><td>Simulation (physics sims, Mechanism2d)</td><td>Code before the robot exists</td><td>Should</td></tr>
<tr><td>AdvantageKit + IO layers</td><td>Log replay, hardware-independent code</td><td>Nice (off-season project)</td></tr>
<tr><td>Shoot-on-the-move math, trajectory optimisation</td><td>Top-tier performance</td><td>Nice</td></tr>
<tr><td>LEDs (CANdle / AddressableLED) for state signalling</td><td>Drive team and human player feedback</td><td>Should</td></tr>
</table>
<p class="small">Study a few open-source robots from strong teams after each season (look for their Superstructure / RobotContainer and how they name commands). Compare their patterns with this document.</p>

<h2>29. Season timeline (software)</h2>
<table>
<tr><th>When</th><th>Software work</th></tr>
<tr><td>Before kickoff</td><td>This architecture in a template project: drivetrain tuned, vision working, logging, Superstructure skeleton, empty subsystem templates, auto system chosen. Drivers practise on last year's robot.</td></tr>
<tr><td>Kickoff week</td><td>Strategy: list robot actions (intake, score X, climb). Draft controller layout with drivers. Field target poses into <code>Constants</code>.</td></tr>
<tr><td>Weeks 1&ndash;2</td><td>Subsystems from CAD (CAN IDs, ratios, limits). Simulation of the superstructure with Mechanism2d. First autos in sim.</td></tr>
<tr><td>Weeks 3&ndash;4</td><td>Bring-up on the real robot: directions, limits, zeroing, feedforward tuning per mechanism (tuning dashboards).</td></tr>
<tr><td>Weeks 5&ndash;6</td><td>Superstructure poses on the robot, collision rules measured. Automatic actions (auto-stow, shoot-when-ready). Auto-align. Autos at full speed. Driver practice every day; log cycle times.</td></tr>
<tr><td>Before event 1</td><td>Freeze features. Only fixes. Tag a release. Fallback auto. Checklists printed.</td></tr>
<tr><td>Between events</td><td>Review logs of every match, fix the top 3 problems, improve autos, re-tune. Tag again.</td></tr>
</table>
""")

# ---------------- PARTS F to O (Markdown) ----------------
for chapter in ("10-setup.md", "20-tuning.md", "30-swerve.md", "40-vision.md", "50-autos.md",
                "60-tools.md", "70-reliability.md", "80-2027.md", "90-audit.md"):
    A(render(chapter))

# ---------------- APPENDIX ----------------
A('<h1 class="part">Appendix A &mdash; Full templates</h1>')
A("<h2>A.1 Position mechanism subsystem</h2>" + C("""
public class Wrist extends SubsystemBase {
    /* ---------- tuning constants (mechanism units: rotations of the wrist) ---------- */
    public static final double kG = 0.2, kS = 0.1, kV = 2.0, kA = 0.0, kP = 40, kD = 0.5;
    public static final double CRUISE = 2.0, ACCEL = 6.0, JERK = 60;
    public static final double RATIO = 30.0, MIN_DEG = -45, MAX_DEG = 120, TOLERANCE_DEG = 1.0;

    private final TalonFX motor = new TalonFX(24, new CANBus("canivore"));
    private final MotionMagicVoltage request = new MotionMagicVoltage(0).withSlot(0);
    private final Alert disconnected = new Alert("Wrist motor disconnected", Alert.AlertType.kError);
    private double targetDeg = 0;

    public final Trigger atTarget = new Trigger(this::isAtTarget).debounce(0.04);

    public Wrist() {
        var cfg = new TalonFXConfiguration();
        cfg.Feedback.SensorToMechanismRatio = RATIO;
        cfg.Slot0.withGravityType(GravityTypeValue.Arm_Cosine)
                 .withKG(kG).withKS(kS).withKV(kV).withKA(kA).withKP(kP).withKD(kD);
        cfg.MotionMagic.withMotionMagicCruiseVelocity(CRUISE).withMotionMagicAcceleration(ACCEL).withMotionMagicJerk(JERK);
        cfg.SoftwareLimitSwitch.withForwardSoftLimitEnable(true).withForwardSoftLimitThreshold(MAX_DEG / 360.0)
                               .withReverseSoftLimitEnable(true).withReverseSoftLimitThreshold(MIN_DEG / 360.0);
        cfg.CurrentLimits.withStatorCurrentLimit(40).withSupplyCurrentLimit(30);
        cfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        motor.getConfigurator().apply(cfg);
    }

    /* ---------- commands ---------- */
    public Command setTarget(double deg) { return runOnce(() -> set(deg)).withName("Wrist target " + deg); }
    public Command moveTo(double deg)    { return setTarget(deg).andThen(Commands.waitUntil(atTarget)).withName("Wrist to " + deg); }
    public Command track(DoubleSupplier deg) { return run(() -> set(deg.getAsDouble())).withName("Wrist track"); }
    public Command nudge(double d)       { return runOnce(() -> set(targetDeg + d)).withName("Wrist nudge"); }

    /* ---------- state ---------- */
    private void set(double deg) { targetDeg = MathUtil.clamp(deg, MIN_DEG, MAX_DEG); motor.setControl(request.withPosition(targetDeg / 360.0)); }
    public double getDeg() { return motor.getPosition().getValueAsDouble() * 360.0; }
    public boolean isAtTarget() {
        return Math.abs(getDeg() - targetDeg) < TOLERANCE_DEG && Math.abs(motor.getVelocity().getValueAsDouble() * 360) < 20;
    }

    @Override public void periodic() {
        disconnected.set(!motor.isConnected());
        SmartDashboard.putNumber("Wrist/Deg", getDeg());
        SmartDashboard.putNumber("Wrist/Target", targetDeg);
    }
}
"""))
A("<h2>A.2 Superstructure skeleton</h2>" + C("""
public class Superstructure {
    public enum Pose { STOW(3, 10, 0), INTAKE(0, 30, -40), L2(12, 150, 30), L4(25, 188, 45);
        final double elevator, arm, wrist;
        Pose(double e, double a, double w) { elevator = e; arm = a; wrist = w; } }

    private final Elevator elevator; private final Arm arm; private final Wrist wrist; private final Gripper gripper;
    private Pose goal = Pose.STOW, selected = Pose.L2;

    public final Trigger atGoal;
    public final Trigger elevatorUp;
    public final Trigger holdingPiece;

    public Superstructure(Elevator e, Arm a, Wrist w, Gripper g) {
        elevator = e; arm = a; wrist = w; gripper = g;
        atGoal = elevator.atTarget.and(arm.atTarget).and(wrist.atTarget);
        elevatorUp = new Trigger(() -> elevator.getPosition() > 15);
        holdingPiece = gripper.hasPiece;
    }

    /* ---- poses ---- */
    public Command goTo(Pose t) {
        return Commands.runOnce(() -> goal = t).andThen(Commands.parallel(
            elevator.moveTo(t.elevator),
            Commands.waitUntil(() -> armMayMove(t)).andThen(arm.moveTo(t.arm)),
            Commands.waitUntil(() -> wristMayMove(t)).andThen(wrist.moveTo(t.wrist)))).withName("Go to " + t);
    }
    /** For PathPlanner markers: starts goTo as its own command and finishes instantly (see note). */
    public Command startPose(Pose t) { return new ScheduleCommand(goTo(t).withTimeout(3.0)).withName("Start " + t); }
    public Command stow() { return goTo(Pose.STOW); }

    /* ---- selection ---- */
    public Command select(Pose p) { return Commands.runOnce(() -> selected = p).ignoringDisable(true).withName("Select " + p); }
    public Command prepareSelected() { return Commands.defer(() -> goTo(selected), Set.of(elevator, arm, wrist)); }

    /* ---- actions ---- */
    public Command intake() {
        return Commands.deadline(Commands.waitUntil(gripper.hasPiece), goTo(Pose.INTAKE), gripper.runVolts(8))
            .andThen(stow()).withName("Intake");
    }
    public Command place()        { return gripper.runVolts(-6).until(gripper.hasPiece.negate().debounce(0.1)).withTimeout(1.0); }
    public Command placeAndStow() { return place().andThen(stow()).withName("Place and stow"); }

    /* ---- rules ---- */
    private boolean armMayMove(Pose t)   { return t.arm <= 60 || elevator.getPosition() >= Math.min(15, t.elevator - 0.5); }
    private boolean wristMayMove(Pose t) { return arm.getArmDeg() > 40 || t.wrist <= 0; }
}
""") + """
<div class="box warn"><b>Markers and long moves.</b> PathPlanner cancels a marker's command if it is still running when the path ends, which would
stop a <code>goTo</code> halfway. Options: (1) <code>startPose</code> above: <code>ScheduleCommand</code> starts the move as an independent command
and the marker finishes instantly; (2) bind with <code>new EventTrigger("name").onTrue(goTo(...))</code> (also independent); (3) each
subsystem's <code>setTarget</code> (instant, but skips the safety waits: only for poses that are safe to reach directly).
Do not use <code>asProxy()</code> for this: a proxy is cancelled together with its parent.</div>
""")
A("<h2>A.3 RobotContainer skeleton</h2>" + C("""
public class RobotContainer {
    private final CommandXboxController driver = new CommandXboxController(0);
    private final CommandXboxController operator = new CommandXboxController(1);
    private final CommandXboxController pit = new CommandXboxController(2);       // SysId, zeroing, tests

    private final CommandSwerveDrivetrain drivetrain = TunerConstants.createDrivetrain();
    private final Elevator elevator = new Elevator();
    private final Arm arm = new Arm();
    private final Wrist wrist = new Wrist();
    private final Gripper gripper = new Gripper();
    private final Superstructure superstructure = new Superstructure(elevator, arm, wrist, gripper);
    private final SendableChooser<Command> autoChooser;

    public RobotContainer() {
        configureDrive();
        configureDriver();
        configureOperator();
        configureAutomatic();
        configurePit();
        registerNamedCommands();                 // before the chooser
        autoChooser = AutoBuilder.buildAutoChooser("Leave + preload");   // safe default
        SmartDashboard.putData("Auto Chooser", autoChooser);
        SmartDashboard.putData(CommandScheduler.getInstance());
    }

    private void configureDriver() {
        driver.leftTrigger().whileTrue(superstructure.intake());
        driver.leftTrigger().onFalse(superstructure.stow());
        driver.rightTrigger().whileTrue(superstructure.prepareSelected());
        driver.rightTrigger().onFalse(Commands.either(superstructure.placeAndStow(), superstructure.stow(), superstructure.atGoal));
        driver.start().onTrue(drivetrain.runOnce(drivetrain::seedFieldCentric));
    }
    private void configureOperator() {
        operator.a().onTrue(superstructure.select(Pose.L2));
        operator.y().onTrue(superstructure.select(Pose.L4));
        operator.back().onTrue(superstructure.stow());
        operator.povUp().onTrue(elevator.nudge(1));
        operator.povDown().onTrue(elevator.nudge(-1));
    }
    private void configureAutomatic() {
        superstructure.holdingPiece.and(RobotModeTriggers.teleop()).onTrue(rumble(driver, 0.3));
    }
    // configureDrive(), configurePit(), registerNamedCommands(), rumble(...) as in sections 12, 17, 18
    public Command getAutonomousCommand() { return autoChooser.getSelected(); }
}
""") + "<p class='small'>Templates are patterns, not drop-in files: adapt names, IDs and units to the real robot, and build after every change.</p>")

A('<h1>Appendix B &mdash; Cheat sheet (print this page)</h1>')
A("""
<table>
<tr><th style="width:34%">I want to...</th><th>Write</th></tr>
<tr><td>Move to a fixed target and continue immediately</td><td><code>mech.setTarget(x)</code></td></tr>
<tr><td>Move and wait until there</td><td><code>mech.moveTo(x)</code></td></tr>
<tr><td>Follow a changing target</td><td><code>mech.track(() -&gt; value)</code></td></tr>
<tr><td>Run rollers while held</td><td><code>btn.whileTrue(intake.runVolts(8))</code></td></tr>
<tr><td>Run until the sensor sees a piece</td><td><code>intake.runVolts(8).until(hasPiece)</code></td></tr>
<tr><td>Do A then B</td><td><code>a.andThen(b)</code></td></tr>
<tr><td>A and B together, wait for both</td><td><code>a.alongWith(b)</code></td></tr>
<tr><td>B starts when condition</td><td><code>parallel(a, waitUntil(c).andThen(b))</code></td></tr>
<tr><td>Run X until Y finishes</td><td><code>deadline(y, x)</code></td></tr>
<tr><td>Give up after t seconds</td><td><code>.withTimeout(t)</code></td></tr>
<tr><td>Choose when pressed</td><td><code>either(a, b, cond)</code> / <code>select(map, key)</code></td></tr>
<tr><td>Build when started</td><td><code>defer(() -&gt; ..., Set.of(subsystems))</code></td></tr>
<tr><td>Hold to do, release to safe</td><td><code>btn.whileTrue(action); btn.onFalse(stow())</code></td></tr>
<tr><td>Automatic action from a sensor</td><td><code>hasPiece.and(teleop()).onTrue(...)</code></td></tr>
<tr><td>Two-button chord</td><td><code>a.and(b).onTrue(...)</code></td></tr>
<tr><td>Hold for 0.5 s</td><td><code>btn.debounce(0.5).onTrue(...)</code></td></tr>
<tr><td>Can't be interrupted</td><td><code>.withInterruptBehavior(kCancelIncoming)</code></td></tr>
<tr><td>Works while disabled</td><td><code>.ignoringDisable(true)</code></td></tr>
<tr><td>Always clean up</td><td><code>.finallyDo(i -&gt; ...)</code> or <code>startEnd/runEnd</code></td></tr>
<tr><td>Use in auto block</td><td><code>NamedCommands.registerCommand("x", cmd.withTimeout(t))</code></td></tr>
<tr><td>Use in path marker (code)</td><td><code>new EventTrigger("x").onTrue(cmd)</code></td></tr>
<tr><td>Choreo: at event / when done</td><td><code>traj.atTime("x").onTrue(..)</code> / <code>traj.done().onTrue(..)</code></td></tr>
<tr><td>Aim while driving</td><td><code>FieldCentricFacingAngle.withTargetDirection(angle)</code></td></tr>
<tr><td>Drive to a pose</td><td><code>AutoBuilder.pathfindToPose(pose, constraints, 0.0)</code></td></tr>
<tr><td>Value from distance</td><td><code>InterpolatingDoubleTreeMap.get(distance)</code></td></tr>
<tr><td>Warn on dashboard</td><td><code>new Alert("text", AlertType.kError).set(cond)</code></td></tr>
<tr><td>See running commands</td><td><code>SmartDashboard.putData(CommandScheduler.getInstance())</code></td></tr>
</table>
<div class="box rule"><b>Before you push:</b> builds &middot; every command named &middot; every moving command requires its subsystem &middot; no
<code>waitSeconds</code> where a sensor exists &middot; every auto step has a timeout &middot; tuning mode off for events &middot; tested on the robot.</div>
""")

A('<h1>Appendix C &mdash; What exists in our code (keep updated)</h1>')
A("""
<div class="box rule"><b>Rule for every session (human or Claude):</b> when you add something reusable to the robot code, add the pattern
and lessons to this playbook (generator: <code>docs/playbook/make_playbook.py</code>, build steps in <code>docs/playbook/README.md</code>)
and push the updated PDF to <b>main</b>.</div>
<table>
<tr><th>Feature</th><th>Where</th><th>Branch</th><th>Playbook</th></tr>
<tr><td>Elevator subsystem (2&times; Kraken, Motion Magic, Elevator_Static)</td><td><code>subsystems/Elevator.java</code></td><td>main</td><td>5, 6</td></tr>
<tr><td>Arm subsystem (47.25:1, Arm_Cosine, degrees API, soft limits)</td><td><code>subsystems/Arm.java</code></td><td>main</td><td>5, 6</td></tr>
<tr><td>Live tuning dashboards + Elastic layouts + PDF guides</td><td><code>tuning/</code>, <code>deploy/*-tuning.json</code>, <code>docs/</code></td><td>main</td><td>25, 25b</td></tr>
<tr><td>Hard-stop homing (arm), first-enable trigger, operator A re-home</td><td><code>commands/HardStopHomingCommand.java</code>, <code>Arm.home()</code></td><td>main, super_structure</td><td>6.3, 8.3b</td></tr>
<tr><td>Superstructure (poses, safe order, score/stow, rumble, slow drive)</td><td><code>Superstructure.java</code></td><td>super_structure</td><td>9, 11, 12</td></tr>
<tr><td>Subsystem command factories (setTarget, moveTo, nudge, manualVoltage)</td><td>Elevator, Arm</td><td>super_structure</td><td>5.2</td></tr>
<tr><td>Auto homes first, then proxies the chooser auto</td><td><code>RobotContainer.getAutonomousCommand</code></td><td>super_structure</td><td>6.3, 8.3b</td></tr>
<tr><td>PathPlanner + Choreo interop, named commands, auto chooser</td><td><code>RobotContainer</code>, <code>deploy/pathplanner</code></td><td>main</td><td>18, 19</td></tr>
<tr><td>Choreo AutoFactory autos</td><td>&mdash;</td><td>choreoLib</td><td>20</td></tr>
<tr><td>PathPlanner + Choreo in one chooser, live path and target publishers</td><td><code>swerve_mk5n</code>: <code>RobotContainer</code>, <code>AutoRoutines</code></td><td>pp_choreo</td><td>§64, §65</td></tr>
<tr><td>Test that every auto file loads</td><td><code>swerve_mk5n</code>: <code>AutoFilesTest</code></td><td>pp_choreo, vision_application</td><td>§65, §71</td></tr>
<tr><td>Limelight localisation (MegaTag1 disabled, MegaTag2 enabled)</td><td><code>swerve_mk5n</code>: <code>subsystems/Vision.java</code></td><td>vision_application</td><td>§57</td></tr>
<tr><td>Shot calculator (hood by distance), latched shoot command</td><td><code>swerve_mk5n</code>: <code>ShotCalculator</code>, <code>VisionShootCommand</code></td><td>vision_application</td><td>§61</td></tr>
<tr><td>Robot health page (current, heat, CAN, missing devices)</td><td><code>swerve_mk5n</code>, <code>photon_vision_v1</code>: <code>RobotHealth</code></td><td>vision_application, jetson_vision</td><td>§72</td></tr>
<tr><td>PhotonVision localisation (multi-tag, trig solve, status, snap)</td><td><code>photon_vision_v1</code>: <code>subsystems/Vision.java</code></td><td>jetson_vision</td><td>§55, §56</td></tr>
<tr><td>Gyro-steered aim without a pose; turn step test</td><td><code>photon_vision_v1</code>: <code>AimAndRangeCommand</code>, <code>TurnStepTestCommand</code></td><td>main, jetson_vision</td><td>§50, §59.3</td></tr>
<tr><td>Stick shaping, slew limiting, traced named commands</td><td><code>FRC_Training_sujal</code>: <code>RobotContainer</code></td><td>main</td><td>§49</td></tr>
<tr><td>Test bench for any mechanism, Git data in logs</td><td><code>FRC_Training_sujal</code>: <code>testbench/</code></td><td>prototype_testing</td><td>§45, §66</td></tr>
<tr><td>Motor QC in 12 steps</td><td><code>FRC_Training_sujal</code>: <code>motorvalidation/</code></td><td>motor_validation</td><td>§45</td></tr>
<tr><td>2027 motor simulation on Commands v2</td><td><code>alpha_testing_2027</code>: <code>subsystems/Motor.java</code></td><td>motor_sim</td><td>§70, §74</td></tr>
</table>
<h3>Change log</h3>
<table class="log">
<tr><th>Date</th><th>Change</th></tr>
<tr><td>2026-12-24</td><td>First edition.</td></tr>
<tr><td>2026-12-25</td><td>Added team hard-stop homing (6.3), WPILib pitfalls (8.3b), Superstructure reliability (9.7), live tuning dashboards + Elastic JSON rule (25b), VS Code stale-tab rule (26), this appendix.</td></tr>
<tr><td>2026-12-25</td><td>Second edition, covering all five repositories. New: Find your task, Parts F to O (setup, control and tuning, swerve, vision and pose estimation, auto setup, AdvantageScope and Elastic, simulation and tests, events and troubleshooting, 2027, code audit), diagrams, clickable contents with page numbers. Parts B, D, E and Appendix A and B are otherwise unchanged.</td></tr>
</table>
""")
A("</body></html>")

page, toc = number_headings("\n".join(out))
pages = json.loads(Path(sys.argv[2]).read_text()) if len(sys.argv) > 2 else {}
page = page.replace("<!--CONTENTS-->", contents(toc, pages))
Path(sys.argv[1]).write_text(page, encoding="utf-8")
print(f"written {sys.argv[1]}: {len(toc)} headings")
