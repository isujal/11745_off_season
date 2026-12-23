package frc.robot.tuning;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleSupplier;

import com.ctre.phoenix6.StatusCode;

import edu.wpi.first.math.MathUtil;
import edu.wpi.first.math.filter.LinearFilter;
import edu.wpi.first.wpilibj.Timer;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

import frc.robot.subsystems.Arm;

/**
 * Live arm tuning from the Elastic dashboard (tabs "Arm Tuning", "Arm Tests", "Arm Graphs").
 *
 * Everything lives under SmartDashboard/ArmTuning:
 *  - Gains/, Profile/, Limits/, Setup/Horizontal Deg : type a value and submit; applied to the TalonFX
 *    within one loop. Values reset to the constants in Arm.java on reboot.
 *  - Settings/ : test settings.     - Tests/ : buttons (robot ENABLED in teleop).     - Results/ : output.
 *
 * Angles are degrees from rest (what the dashboard shows). Gains are in ARM rotations (see Arm.java).
 */
public class ArmTuning extends SubsystemBase {
    private static final String ROOT = "ArmTuning/";

    private static final double MAX_RAMP_SPAN = 3.0;    // kG/kS test: max volts added/removed from the hold voltage
    private static final double RAMP_TRAVEL_LIMIT = 8.0; // kG/kS test aborts if the arm moves further than this (deg)
    private static final double MAX_TEST_VOLTS = 6.0;   // kV/kA test voltage cap
    private static final double MANUAL_VOLTS_LIMIT = 4.0;
    private static final double EDGE_MARGIN = 5.0;      // deg: manual voltage stops this close to the soft limits
    private static final double MAX_STEP_OVERSHOOT = 15.0; // deg: step test stops above this

    private final Arm arm;

    private double[] appliedGains;
    private double[] appliedProfile;
    private double[] appliedLimits;
    private double appliedHorizontal;

    private double measuredKG = Double.NaN;
    private double measuredKS = Double.NaN;
    private double measuredKV = Double.NaN;
    private double measuredKA = Double.NaN;

    public ArmTuning(Arm arm) {
        this.arm = arm;

        put("Gains/kG", Arm.kG);
        put("Gains/kS", Arm.kS);
        put("Gains/kV", Arm.kV);
        put("Gains/kA", Arm.kA);
        put("Gains/kP", Arm.kP);
        put("Gains/kI", Arm.kI);
        put("Gains/kD", Arm.kD);
        put("Profile/Cruise Velocity", Arm.CRUISE_VELOCITY);
        put("Profile/Acceleration", Arm.ACCELERATION);
        put("Profile/Jerk", Arm.JERK);
        put("Limits/Stator Current", Arm.STATOR_CURRENT_LIMIT);
        put("Limits/Supply Current", Arm.SUPPLY_CURRENT_LIMIT);
        put("Setup/Horizontal Deg", Arm.HORIZONTAL_DEG);

        put("Settings/Setpoint A", 10.5);
        put("Settings/Setpoint B", 188.0);
        put("Settings/Manual Volts", 0.5);
        put("Settings/Ramp Rate", 0.2);          // V/s
        put("Settings/kG Test Angle", Arm.HORIZONTAL_DEG); // deg from rest; horizontal is best
        put("Settings/kV Volts 1", 2.0);
        put("Settings/kV Volts 2", 3.0);
        put("Settings/kV Volts 3", 4.0);
        put("Settings/Sweep Start", 15.0);       // deg from rest
        put("Settings/Sweep Stop", 160.0);       // deg from rest
        put("Settings/Step Repeats", 3.0);
        put("Settings/Settle Tolerance", 1.0);   // deg

        appliedGains = readGains();
        appliedProfile = readProfile();
        appliedLimits = readLimits();
        appliedHorizontal = num("Setup/Horizontal Deg");

        for (String key : new String[] {"kG", "kS", "V_up", "V_down", "Test Angle From Horizontal", "kV", "kA",
                "kG (fit)", "kS (fit)", "Fit R2", "Fit Samples", "Up Move Time", "Down Move Time",
                "Profile Time (approx)", "Max Overshoot", "Peak Current", "Peak Voltage", "Final Error", "Drift",
                "Suggested Horizontal"}) {
            SmartDashboard.putNumber(ROOT + "Results/" + key, 0.0);
        }
        SmartDashboard.putString(ROOT + "Results/Java Constants", "");
        status("Ready. Enable the robot (teleop), then follow the arm tuning guide.");

        SmartDashboard.putData(ROOT + "Tests/0 Zero Arm",
            Commands.runOnce(arm::zeroArm, arm).ignoringDisable(true).withName("Zero Arm"));
        SmartDashboard.putData(ROOT + "Tests/Set Horizontal Here",
            Commands.runOnce(this::setHorizontalHere).ignoringDisable(true).withName("Set Horizontal Here"));
        SmartDashboard.putData(ROOT + "Tests/Stop and Hold",
            Commands.runOnce(arm::stopArm, arm).withName("Stop and Hold"));
        SmartDashboard.putData(ROOT + "Tests/1 Go To A", goTo(() -> num("Settings/Setpoint A")).withName("Go To A"));
        SmartDashboard.putData(ROOT + "Tests/2 Go To B", goTo(() -> num("Settings/Setpoint B")).withName("Go To B"));
        SmartDashboard.putData(ROOT + "Tests/3 Step Test A-B", new StepTest().withName("Step Test A-B"));
        SmartDashboard.putData(ROOT + "Tests/4 kG-kS Test", new KgKsTest().withName("kG-kS Test"));
        SmartDashboard.putData(ROOT + "Tests/5 kV-kA Sweep", new KvKaTest().withName("kV-kA Sweep"));
        SmartDashboard.putData(ROOT + "Tests/6 Manual Voltage", manualVoltage().withName("Manual Voltage"));
        SmartDashboard.putData(ROOT + "Tests/7 Hold Gravity Only", holdGravityOnly().withName("Hold Gravity Only"));
        SmartDashboard.putData(ROOT + "Tests/8 Apply Measured FF",
            Commands.runOnce(this::applyMeasuredFeedforward).ignoringDisable(true).withName("Apply Measured FF"));
        SmartDashboard.putData(ROOT + "Tests/9 Print Constants",
            Commands.runOnce(this::printConstants).ignoringDisable(true).withName("Print Constants"));
    }

    @Override
    public void periodic() {
        double horizontal = num("Setup/Horizontal Deg");
        if (horizontal != appliedHorizontal) {
            report("Horizontal angle", arm.setHorizontalDeg(horizontal));
            appliedHorizontal = horizontal;
        }
        double[] gains = readGains();
        if (!Arrays.equals(gains, appliedGains)) {
            report("Gains", arm.applyGains(gains[0], gains[1], gains[2], gains[3], gains[4], gains[5], gains[6]));
            appliedGains = gains;
        }
        double[] profile = readProfile();
        if (!Arrays.equals(profile, appliedProfile)) {
            report("Profile", arm.applyProfile(profile[0], profile[1], profile[2]));
            appliedProfile = profile;
        }
        double[] limits = readLimits();
        if (!Arrays.equals(limits, appliedLimits)) {
            report("Current limits", arm.applyCurrentLimits(limits[0], limits[1]));
            appliedLimits = limits;
        }
    }

    /* ============================== Simple tools ============================== */

    private Command goTo(DoubleSupplier deg) {
        return Commands.runOnce(() -> arm.setArmPosition(deg.getAsDouble()), arm);
    }

    /** Use when a level (phone app) on the arm reads 0 degrees. */
    private void setHorizontalHere() {
        double here = round(arm.getArmDeg(), 100.0);
        put("Setup/Horizontal Deg", here);
        put("Settings/kG Test Angle", here);
        status(String.format("Horizontal set to %.2f deg from rest (also used as the kG test angle)", here));
    }

    private Command manualVoltage() {
        return Commands.runEnd(() -> {
            double volts = MathUtil.clamp(num("Settings/Manual Volts"), -MANUAL_VOLTS_LIMIT, MANUAL_VOLTS_LIMIT);
            double pos = arm.getArmDeg();
            if ((volts > 0 && pos > Arm.MAX_DEG - EDGE_MARGIN) || (volts < 0 && pos < Arm.MIN_DEG + EDGE_MARGIN)) {
                arm.stopArm();
                status("Manual voltage: stopped near the end of travel");
            } else {
                arm.setArmVoltage(volts);
                status(String.format("Manual voltage: %.2f V at %.1f deg, %.1f deg/s", volts, pos, arm.getVelocityDegPerSec()));
            }
        }, arm::stopArm, arm);
    }

    /** Applies only kG * cos(angle from horizontal), no feedback. A correct kG and horizontal hold at every angle. */
    private Command holdGravityOnly() {
        LinearFilter drift = LinearFilter.movingAverage(25);
        return Commands.runEnd(() -> {
            double angle = arm.getAngleFromHorizontalDeg();
            double volts = num("Gains/kG") * Math.cos(Math.toRadians(angle));
            double pos = arm.getArmDeg();
            if (pos < Arm.MIN_DEG + 2.0 && volts < 0.05) {
                arm.stopArm();
                status("Hold gravity only: arm is at rest; move it up first (Go To A)");
                return;
            }
            arm.setArmVoltage(volts);
            double v = drift.calculate(arm.getVelocityDegPerSec());
            SmartDashboard.putNumber(ROOT + "Results/Drift", v);
            String verdict;
            if (Math.abs(v) < 0.5) {
                verdict = "holding (good here)";
            } else {
                // positive kG*cos pushes away from rest; moving the same way as that push means too much kG
                boolean tooHigh = Math.signum(v) == Math.signum(Math.cos(Math.toRadians(angle)));
                verdict = (v > 0 ? "moving away from rest" : "moving toward rest")
                    + (tooHigh ? " (kG too high here)" : " (kG too low here)");
            }
            status(String.format("Gravity only at %.0f deg (%.0f from horizontal): %.2f V, drift %.1f deg/s, %s",
                pos, angle, volts, v, verdict));
        }, arm::stopArm, arm).beforeStarting(drift::reset);
    }

    private void applyMeasuredFeedforward() {
        StringBuilder applied = new StringBuilder();
        if (valid(measuredKG)) { put("Gains/kG", round(measuredKG, 10000.0)); applied.append(" kG"); }
        if (valid(measuredKS)) { put("Gains/kS", round(measuredKS, 10000.0)); applied.append(" kS"); }
        if (valid(measuredKV)) { put("Gains/kV", round(measuredKV, 1000.0)); applied.append(" kV"); }
        if (valid(measuredKA)) { put("Gains/kA", round(measuredKA, 1000.0)); applied.append(" kA"); }
        status(applied.length() == 0 ? "Nothing measured yet: run tests 4 and 5 first" : "Applied measured:" + applied);
    }

    private void printConstants() {
        String text = String.format(
            "kG = %.4f; kS = %.4f; kV = %.3f; kA = %.3f; kP = %.2f; kI = %.2f; kD = %.3f; "
                + "CRUISE_VELOCITY = %.2f; ACCELERATION = %.2f; JERK = %.1f; "
                + "STATOR_CURRENT_LIMIT = %.0f; SUPPLY_CURRENT_LIMIT = %.0f; HORIZONTAL_DEG = %.2f;",
            num("Gains/kG"), num("Gains/kS"), num("Gains/kV"), num("Gains/kA"),
            num("Gains/kP"), num("Gains/kI"), num("Gains/kD"),
            num("Profile/Cruise Velocity"), num("Profile/Acceleration"), num("Profile/Jerk"),
            num("Limits/Stator Current"), num("Limits/Supply Current"), num("Setup/Horizontal Deg"));
        SmartDashboard.putString(ROOT + "Results/Java Constants", text);
        System.out.println("[ArmTuning] Copy into Arm.java: " + text);
        status("Constants printed (Results/Java Constants and the Driver Station console)");
    }

    /* ============================== Test 4: kG and kS ============================== */

    /**
     * At the kG test angle (horizontal is best): hold there, then raise the voltage slowly from the hold
     * voltage until the arm starts rising (V_up), return, then lower it until it starts falling (V_down).
     * V_up = kG*cos + kS, V_down = kG*cos - kS.
     */
    private class KgKsTest extends Command {
        private enum Phase { GO_TO_ANGLE, HOLD_1, RAMP_UP, HOLD_2, RAMP_DOWN, DONE }

        private static final double MOVE_SPEED = 0.5;  // deg/s: "started moving"
        private static final double STILL_SPEED = 0.15; // deg/s: "stopped"
        private static final double CONFIRM_TRAVEL = 0.6; // deg

        private final Timer timer = new Timer();
        private final LinearFilter holdVoltage = LinearFilter.movingAverage(15);
        private Phase phase;
        private double testDeg;
        private double startDeg;
        private double startVolts;
        private double volts;
        private double candidate = Double.NaN;
        private double vUp = Double.NaN;
        private double lastTime;
        private boolean finishedOk;

        KgKsTest() { addRequirements(arm); }

        @Override
        public void initialize() {
            testDeg = MathUtil.clamp(num("Settings/kG Test Angle"), Arm.MIN_DEG + 10.0, Arm.MAX_DEG - 10.0);
            arm.setArmPosition(testDeg);
            timer.restart();
            lastTime = Timer.getFPGATimestamp();
            phase = Phase.GO_TO_ANGLE;
            finishedOk = false;
            vUp = Double.NaN;
            status(String.format("kG/kS test: moving to %.1f deg", testDeg));
        }

        private void startHold(Phase next) {
            arm.setArmPosition(testDeg);
            holdVoltage.reset();
            timer.restart();
            phase = next;
        }

        @Override
        public void execute() {
            double now = Timer.getFPGATimestamp();
            double dt = MathUtil.clamp(now - lastTime, 0.0, 0.05);
            lastTime = now;
            double pos = arm.getArmDeg();
            double vel = arm.getVelocityDegPerSec();
            double rate = MathUtil.clamp(num("Settings/Ramp Rate"), 0.05, 1.0);
            double hold = holdVoltage.calculate(arm.getMotorVoltage());

            switch (phase) {
                case GO_TO_ANGLE -> {
                    if ((Math.abs(vel) < 2.0 && timer.hasElapsed(1.0)) || timer.hasElapsed(4.0)) {
                        startHold(Phase.HOLD_1);
                    }
                }
                case HOLD_1, HOLD_2 -> {
                    if (timer.hasElapsed(0.8) && Math.abs(vel) < 1.0) {
                        startDeg = pos;
                        startVolts = hold;
                        volts = hold;
                        candidate = Double.NaN;
                        phase = (phase == Phase.HOLD_1) ? Phase.RAMP_UP : Phase.RAMP_DOWN;
                        status(String.format("kG/kS test: holding at %.1f deg with %.3f V, ramping %s",
                            pos, hold, phase == Phase.RAMP_UP ? "up until it rises" : "down until it falls"));
                    } else if (timer.hasElapsed(4.0)) {
                        abort("kG/kS test stopped: the arm would not settle at the test angle (raise kP)");
                    }
                }
                case RAMP_UP -> {
                    volts += rate * dt;
                    arm.setArmVoltage(volts);
                    if (Double.isNaN(candidate) && vel > MOVE_SPEED) {
                        candidate = volts;
                    } else if (!Double.isNaN(candidate) && vel < STILL_SPEED && pos < startDeg + 0.2) {
                        candidate = Double.NaN;
                    }
                    if (!Double.isNaN(candidate) && pos > startDeg + CONFIRM_TRAVEL) {
                        vUp = candidate;
                        SmartDashboard.putNumber(ROOT + "Results/V_up", vUp);
                        startHold(Phase.HOLD_2);
                        status(String.format("kG/kS test: V_up = %.3f V, going back", vUp));
                    } else if (volts > startVolts + MAX_RAMP_SPAN || Math.abs(pos - startDeg) > RAMP_TRAVEL_LIMIT) {
                        abort("kG/kS test stopped: no clean upward start (check for binding)");
                    }
                }
                case RAMP_DOWN -> {
                    volts -= rate * dt;
                    arm.setArmVoltage(volts);
                    if (Double.isNaN(candidate) && vel < -MOVE_SPEED) {
                        candidate = volts;
                    } else if (!Double.isNaN(candidate) && vel > -STILL_SPEED && pos > startDeg - 0.2) {
                        candidate = Double.NaN;
                    }
                    if (!Double.isNaN(candidate) && pos < startDeg - CONFIRM_TRAVEL) {
                        finish(candidate, pos);
                    } else if (volts < startVolts - MAX_RAMP_SPAN || Math.abs(pos - startDeg) > RAMP_TRAVEL_LIMIT) {
                        abort("kG/kS test stopped: no clean downward start (check for binding)");
                    }
                }
                case DONE -> { }
            }
        }

        private void finish(double vDown, double pos) {
            double fromHorizontal = startDeg - arm.getHorizontalDeg();
            double cos = Math.cos(Math.toRadians(fromHorizontal));
            measuredKS = (vUp - vDown) / 2.0;
            double mid = (vUp + vDown) / 2.0;
            SmartDashboard.putNumber(ROOT + "Results/V_down", vDown);
            SmartDashboard.putNumber(ROOT + "Results/kS", measuredKS);
            SmartDashboard.putNumber(ROOT + "Results/Test Angle From Horizontal", fromHorizontal);
            if (Math.abs(cos) > 0.5) {
                measuredKG = mid / cos;
                SmartDashboard.putNumber(ROOT + "Results/kG", measuredKG);
                status(String.format("kG/kS test done: kG = %.3f, kS = %.3f (V_up %.3f, V_down %.3f, %.0f deg from horizontal)",
                    measuredKG, measuredKS, vUp, vDown, fromHorizontal));
            } else {
                // Near vertical: the midpoint voltage shows where the centre of mass really is.
                // mid = kG * cos(angle - error)  ->  error = angle - acos(mid / kG)
                double kG = num("Gains/kG");
                if (kG > 0.02) {
                    double error = fromHorizontal - Math.toDegrees(Math.acos(MathUtil.clamp(mid / kG, -1.0, 1.0)));
                    double suggested = round(arm.getHorizontalDeg() + error, 100.0);
                    SmartDashboard.putNumber(ROOT + "Results/Suggested Horizontal", suggested);
                    status(String.format("Vertical check: kS = %.3f, midpoint %.3f V -> Suggested Horizontal Deg = %.2f "
                        + "(now %.2f). Type it into Horizontal Deg.", measuredKS, mid, suggested, arm.getHorizontalDeg()));
                } else {
                    status(String.format("kS = %.3f. Set kG first (run this test at horizontal), then repeat near vertical.",
                        measuredKS));
                }
            }
            finishedOk = true;
            arm.setArmPosition(testDeg);
            phase = Phase.DONE;
        }

        private void abort(String message) {
            status(message);
            phase = Phase.DONE;
        }

        @Override
        public boolean isFinished() { return phase == Phase.DONE; }

        @Override
        public void end(boolean interrupted) {
            if (!finishedOk) {
                arm.stopArm();
                if (interrupted) status("kG/kS test cancelled");
            }
        }
    }

    /* ============================== Test 5: kV and kA sweep ============================== */

    /**
     * Three constant-voltage sweeps upward from Sweep Start to Sweep Stop. Fits
     * V = kS + kV*velocity + kA*acceleration + kG*cos(angle from horizontal)   (arm rotations)
     */
    private class KvKaTest extends Command {
        private enum Phase { GO_START, SETTLE, DRIVE, BRAKE, DONE }

        private final Timer timer = new Timer();
        private final List<double[]> samples = new ArrayList<>();
        private Phase phase;
        private int run;
        private double[] testVolts;
        private double startDeg;
        private double stopDeg;

        KvKaTest() { addRequirements(arm); }

        @Override
        public void initialize() {
            samples.clear();
            run = 0;
            startDeg = MathUtil.clamp(num("Settings/Sweep Start"), Arm.MIN_DEG + 3.0, Arm.MAX_DEG - 40.0);
            stopDeg = MathUtil.clamp(num("Settings/Sweep Stop"), startDeg + 20.0, Arm.MAX_DEG - 25.0);
            testVolts = new double[] {
                MathUtil.clamp(num("Settings/kV Volts 1"), 0.5, MAX_TEST_VOLTS),
                MathUtil.clamp(num("Settings/kV Volts 2"), 0.5, MAX_TEST_VOLTS),
                MathUtil.clamp(num("Settings/kV Volts 3"), 0.5, MAX_TEST_VOLTS)};
            startGoStart();
        }

        private void startGoStart() {
            arm.setArmPosition(startDeg);
            timer.restart();
            phase = Phase.GO_START;
            status(String.format("kV/kA sweep: run %d of 3, going to %.0f deg", run + 1, startDeg));
        }

        @Override
        public void execute() {
            double pos = arm.getArmDeg();
            double velDeg = arm.getVelocityDegPerSec();
            switch (phase) {
                case GO_START -> {
                    if ((Math.abs(pos - startDeg) < 2.0 && Math.abs(velDeg) < 3.0) || timer.hasElapsed(4.0)) {
                        timer.restart();
                        phase = Phase.SETTLE;
                    }
                }
                case SETTLE -> {
                    if (timer.hasElapsed(0.4)) {
                        timer.restart();
                        phase = Phase.DRIVE;
                        status(String.format("kV/kA sweep: run %d of 3 at %.1f V", run + 1, testVolts[run]));
                    }
                }
                case DRIVE -> {
                    arm.setArmVoltage(testVolts[run]);
                    if (velDeg > 5.0) {
                        double cos = Math.cos(Math.toRadians(arm.getAngleFromHorizontalDeg()));
                        samples.add(new double[] {arm.getMotorVoltage(), arm.getVelocityRps(), arm.getAccelerationRps2(), cos});
                    }
                    if (pos >= stopDeg || timer.hasElapsed(3.0)) {
                        arm.brakeArm();
                        timer.restart();
                        phase = Phase.BRAKE;
                    }
                }
                case BRAKE -> {
                    if (Math.abs(velDeg) < 15.0 || timer.hasElapsed(0.6)) {
                        arm.stopArm();
                        run++;
                        if (run < testVolts.length) {
                            startGoStart();
                        } else {
                            fit();
                            arm.setArmPosition(startDeg);
                            phase = Phase.DONE;
                        }
                    }
                }
                case DONE -> { }
            }
        }

        private void fit() {
            int n = samples.size();
            SmartDashboard.putNumber(ROOT + "Results/Fit Samples", n);
            if (n < 15) {
                status("kV/kA sweep: not enough data (" + n + " samples). Widen the sweep or use lower voltages.");
                return;
            }
            double[] coef = leastSquares(samples, 4);
            if (coef == null) {
                status("kV/kA sweep: fit failed (data too uniform). Use three different voltages and a wide sweep.");
                return;
            }
            double mean = 0;
            for (double[] s : samples) mean += s[0];
            mean /= n;
            double ssRes = 0, ssTot = 0;
            for (double[] s : samples) {
                double pred = coef[0] + coef[1] * s[1] + coef[2] * s[2] + coef[3] * s[3];
                ssRes += (s[0] - pred) * (s[0] - pred);
                ssTot += (s[0] - mean) * (s[0] - mean);
            }
            double r2 = ssTot > 0 ? 1.0 - ssRes / ssTot : 0.0;
            measuredKV = coef[1];
            measuredKA = Math.max(0.0, coef[2]);
            SmartDashboard.putNumber(ROOT + "Results/kS (fit)", coef[0]);
            SmartDashboard.putNumber(ROOT + "Results/kV", measuredKV);
            SmartDashboard.putNumber(ROOT + "Results/kA", measuredKA);
            SmartDashboard.putNumber(ROOT + "Results/kG (fit)", coef[3]);
            SmartDashboard.putNumber(ROOT + "Results/Fit R2", r2);
            status(String.format("kV/kA sweep done: kV = %.3f, kA = %.3f, kG(fit) = %.3f, kS(fit) = %.3f, R2 = %.3f",
                measuredKV, measuredKA, coef[3], coef[0], r2));
        }

        @Override
        public boolean isFinished() { return phase == Phase.DONE; }

        @Override
        public void end(boolean interrupted) {
            if (interrupted) {
                arm.stopArm();
                status("kV/kA sweep cancelled");
            }
        }
    }

    /* ============================== Test 3: step test ============================== */

    private class StepTest extends Command {
        private enum Phase { MOVING, PAUSE, DONE }

        private final Timer timer = new Timer();
        private Phase phase;
        private boolean aborted;
        private int movesLeft;
        private double target;
        private double startPos;
        private double maxOvershoot;
        private double peakCurrent;
        private double peakVoltage;
        private double upTimeSum, downTimeSum;
        private int upCount, downCount;

        StepTest() { addRequirements(arm); }

        @Override
        public void initialize() {
            aborted = false;
            movesLeft = 2 * (int) MathUtil.clamp(num("Settings/Step Repeats"), 1, 20);
            maxOvershoot = 0;
            peakCurrent = 0;
            peakVoltage = 0;
            upTimeSum = downTimeSum = 0;
            upCount = downCount = 0;
            startMove(num("Settings/Setpoint B"));
        }

        private void startMove(double newTarget) {
            target = MathUtil.clamp(newTarget, Arm.MIN_DEG, Arm.MAX_DEG);
            startPos = arm.getArmDeg();
            arm.setArmPosition(target);
            SmartDashboard.putNumber(ROOT + "Results/Profile Time (approx)", profileTime(Math.abs(target - startPos) / 360.0));
            timer.restart();
            phase = Phase.MOVING;
        }

        @Override
        public void execute() {
            double pos = arm.getArmDeg();
            double vel = arm.getVelocityDegPerSec();
            double direction = Math.signum(target - startPos);
            peakCurrent = Math.max(peakCurrent, Math.abs(arm.getCurrent()));
            peakVoltage = Math.max(peakVoltage, Math.abs(arm.getMotorVoltage()));

            switch (phase) {
                case MOVING -> {
                    double over = (pos - target) * direction;
                    maxOvershoot = Math.max(maxOvershoot, over);
                    if (over > MAX_STEP_OVERSHOOT) {
                        SmartDashboard.putNumber(ROOT + "Results/Max Overshoot", maxOvershoot);
                        aborted = true;
                        phase = Phase.DONE;
                        status(String.format("Step test STOPPED: overshoot over %.0f deg. Lower Acceleration, or raise kV/kA/kD.",
                            MAX_STEP_OVERSHOOT));
                        return;
                    }
                    double tol = Math.max(0.2, num("Settings/Settle Tolerance"));
                    boolean settled = Math.abs(pos - target) < tol && Math.abs(vel) < 5.0;
                    if (settled || timer.hasElapsed(4.0)) {
                        double t = timer.get();
                        if (direction > 0) { upTimeSum += t; upCount++; } else { downTimeSum += t; downCount++; }
                        SmartDashboard.putNumber(ROOT + "Results/Up Move Time", upCount > 0 ? upTimeSum / upCount : 0);
                        SmartDashboard.putNumber(ROOT + "Results/Down Move Time", downCount > 0 ? downTimeSum / downCount : 0);
                        SmartDashboard.putNumber(ROOT + "Results/Max Overshoot", maxOvershoot);
                        SmartDashboard.putNumber(ROOT + "Results/Peak Current", peakCurrent);
                        SmartDashboard.putNumber(ROOT + "Results/Peak Voltage", peakVoltage);
                        SmartDashboard.putNumber(ROOT + "Results/Final Error", pos - target);
                        status(String.format("Step test: %s move %.3f s%s, %d moves left",
                            direction > 0 ? "out" : "back", t, settled ? "" : " (did NOT settle)", movesLeft - 1));
                        movesLeft--;
                        timer.restart();
                        phase = movesLeft > 0 ? Phase.PAUSE : Phase.DONE;
                    }
                }
                case PAUSE -> {
                    if (timer.hasElapsed(0.5)) {
                        boolean atB = Math.abs(target - num("Settings/Setpoint B")) < 1e-6;
                        startMove(atB ? num("Settings/Setpoint A") : num("Settings/Setpoint B"));
                    }
                }
                case DONE -> { }
            }
        }

        @Override
        public boolean isFinished() { return phase == Phase.DONE; }

        @Override
        public void end(boolean interrupted) {
            if (aborted || interrupted || phase != Phase.DONE) {
                arm.stopArm();
                if (!aborted) status("Step test cancelled");
            } else {
                status(String.format("Step test done: out %.3f s, back %.3f s, overshoot %.2f deg, peak %.0f A / %.1f V",
                    upCount > 0 ? upTimeSum / upCount : 0, downCount > 0 ? downTimeSum / downCount : 0,
                    maxOvershoot, peakCurrent, peakVoltage));
            }
        }
    }

    /* Approximate Motion Magic time for a move of `rot` arm rotations */
    private double profileTime(double rot) {
        double v = Math.max(1e-6, num("Profile/Cruise Velocity"));
        double a = Math.max(1e-6, num("Profile/Acceleration"));
        double j = num("Profile/Jerk");
        double t = rot * a >= v * v ? rot / v + v / a : 2.0 * Math.sqrt(rot / a);
        return t + (j > 0 ? a / j : 0.0);
    }

    /* ============================== Helpers ============================== */

    /** Least squares for y = c0 + c1*x1 + ... with samples {y, x1, x2, ...}. */
    private static double[] leastSquares(List<double[]> samples, int n) {
        double[][] m = new double[n][n + 1];
        for (double[] s : samples) {
            double[] x = new double[n];
            x[0] = 1.0;
            for (int i = 1; i < n; i++) x[i] = s[i];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) m[i][j] += x[i] * x[j];
                m[i][n] += x[i] * s[0];
            }
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++) {
                if (Math.abs(m[r][col]) > Math.abs(m[pivot][col])) pivot = r;
            }
            if (Math.abs(m[pivot][col]) < 1e-9) return null;
            double[] tmp = m[col]; m[col] = m[pivot]; m[pivot] = tmp;
            for (int r = 0; r < n; r++) {
                if (r == col) continue;
                double f = m[r][col] / m[col][col];
                for (int c = col; c <= n; c++) m[r][c] -= f * m[col][c];
            }
        }
        double[] coef = new double[n];
        for (int i = 0; i < n; i++) coef[i] = m[i][n] / m[i][i];
        return coef;
    }

    private double[] readGains() {
        return new double[] {nonNeg("Gains/kG"), nonNeg("Gains/kS"), nonNeg("Gains/kV"), nonNeg("Gains/kA"),
            nonNeg("Gains/kP"), nonNeg("Gains/kI"), nonNeg("Gains/kD")};
    }

    private double[] readProfile() {
        return new double[] {Math.max(0.05, num("Profile/Cruise Velocity")),
            Math.max(0.05, num("Profile/Acceleration")), nonNeg("Profile/Jerk")};
    }

    private double[] readLimits() {
        return new double[] {MathUtil.clamp(num("Limits/Stator Current"), 10, 120),
            MathUtil.clamp(num("Limits/Supply Current"), 10, 80)};
    }

    private void report(String what, StatusCode code) {
        status(code.isOK() ? what + " applied" : what + " NOT applied: " + code);
    }

    private static void put(String key, double value) { SmartDashboard.putNumber(ROOT + key, value); }
    private static double num(String key) { return SmartDashboard.getNumber(ROOT + key, 0.0); }
    private static double nonNeg(String key) { return Math.max(0.0, num(key)); }
    private static boolean valid(double x) { return !Double.isNaN(x) && x > 0; }
    private static double round(double x, double scale) { return Math.round(x * scale) / scale; }
    private static void status(String message) { SmartDashboard.putString(ROOT + "Results/Status", message); }
}
