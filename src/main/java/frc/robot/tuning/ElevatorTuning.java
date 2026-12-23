package frc.robot.tuning;

import java.util.ArrayList;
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

import frc.robot.subsystems.Elevator;

/**
 * Live elevator tuning from the Elastic dashboard (tab "Elevator Tuning").
 *
 * Everything lives under SmartDashboard/ElevatorTuning:
 *  - Gains/, Profile/, Limits/ : type a new value in Elastic and submit; it is applied to the
 *    TalonFX within one loop (no redeploy). Values reset to the constants in Elevator.java on reboot.
 *  - Settings/ : test settings (setpoints, ramp rate, test voltages...).
 *  - Tests/    : buttons. Click to run, click again to stop. The robot must be ENABLED (teleop).
 *  - Results/  : what the tests measured, plus a Status line.
 *
 * All positions are motor rotations, like Elevator.java.
 */
public class ElevatorTuning extends SubsystemBase {
    private static final String ROOT = "ElevatorTuning/";

    /* Safety limits for the voltage tests */
    private static final double KGKS_TEST_TOP = 10.0;   // kG/kS test aborts above this position
    private static final double MAX_RAMP_VOLTS = 4.0;   // kG/kS test aborts if nothing moved by this voltage
    private static final double MAX_TEST_VOLTS = 8.0;   // kV test voltages are capped here
    private static final double MANUAL_VOLTS_MIN = -3.0;
    private static final double MANUAL_VOLTS_MAX = 6.0;
    private static final double EDGE_MARGIN = 1.0;      // manual voltage stops this close to the soft limits

    private final Elevator elevator;

    private double[] appliedGains;
    private double[] appliedProfile;
    private double[] appliedLimits;

    /* Last results, used by "Apply Measured FF" */
    private double measuredKG = Double.NaN;
    private double measuredKS = Double.NaN;
    private double measuredKV = Double.NaN;
    private double measuredKA = Double.NaN;

    public ElevatorTuning(Elevator elevator) {
        this.elevator = elevator;

        // Editable values start at the constants in Elevator.java
        put("Gains/kG", Elevator.kG);
        put("Gains/kS", Elevator.kS);
        put("Gains/kV", Elevator.kV);
        put("Gains/kA", Elevator.kA);
        put("Gains/kP", Elevator.kP);
        put("Gains/kI", Elevator.kI);
        put("Gains/kD", Elevator.kD);
        put("Profile/Cruise Velocity", Elevator.CRUISE_VELOCITY);
        put("Profile/Acceleration", Elevator.ACCELERATION);
        put("Profile/Jerk", Elevator.JERK);
        put("Limits/Stator Current", Elevator.STATOR_CURRENT_LIMIT);
        put("Limits/Supply Current", Elevator.SUPPLY_CURRENT_LIMIT);

        put("Settings/Setpoint A", 3.0);
        put("Settings/Setpoint B", 25.0);
        put("Settings/Manual Volts", 0.5);
        put("Settings/Ramp Rate", 0.2);         // volts per second, kG/kS test
        put("Settings/kV Volts 1", 2.0);
        put("Settings/kV Volts 2", 3.0);
        put("Settings/kV Volts 3", 4.0);
        put("Settings/kV Stop Position", 15.0); // kV test brakes when it gets here
        put("Settings/Step Repeats", 3.0);
        put("Settings/Settle Tolerance", 0.25); // rotations

        appliedGains = readGains();
        appliedProfile = readProfile();
        appliedLimits = readLimits();

        for (String key : new String[] {"kG", "kS", "V_up", "V_down", "kV", "kA", "kG+kS (fit)",
                "Fit R2", "Fit Samples", "Up Move Time", "Down Move Time", "Profile Time (approx)",
                "Max Overshoot", "Peak Current", "Peak Voltage", "Final Error", "Drift Velocity"}) {
            SmartDashboard.putNumber(ROOT + "Results/" + key, 0.0);
        }
        SmartDashboard.putString(ROOT + "Results/Java Constants", "");
        status("Ready. Enable the robot (teleop), then run a test.");

        SmartDashboard.putData(ROOT + "Tests/0 Zero Elevator",
            Commands.runOnce(elevator::zeroElevator, elevator).ignoringDisable(true).withName("Zero Elevator"));
        SmartDashboard.putData(ROOT + "Tests/Stop and Hold",
            Commands.runOnce(elevator::stopElevator, elevator).withName("Stop and Hold"));
        SmartDashboard.putData(ROOT + "Tests/1 Go To A", goTo(() -> num("Settings/Setpoint A")).withName("Go To A"));
        SmartDashboard.putData(ROOT + "Tests/2 Go To B", goTo(() -> num("Settings/Setpoint B")).withName("Go To B"));
        SmartDashboard.putData(ROOT + "Tests/3 Step Test A-B", new StepTest().withName("Step Test A-B"));
        SmartDashboard.putData(ROOT + "Tests/4 kG-kS Test", new KgKsTest().withName("kG-kS Test"));
        SmartDashboard.putData(ROOT + "Tests/5 kV-kA Test", new KvKaTest().withName("kV-kA Test"));
        SmartDashboard.putData(ROOT + "Tests/6 Manual Voltage", manualVoltage().withName("Manual Voltage"));
        SmartDashboard.putData(ROOT + "Tests/7 Hold kG Only", holdKgOnly().withName("Hold kG Only"));
        SmartDashboard.putData(ROOT + "Tests/8 Apply Measured FF",
            Commands.runOnce(this::applyMeasuredFeedforward).ignoringDisable(true).withName("Apply Measured FF"));
        SmartDashboard.putData(ROOT + "Tests/9 Print Constants",
            Commands.runOnce(this::printConstants).ignoringDisable(true).withName("Print Constants"));
    }

    /* Apply edited gains, profile and limits (only when something changed) */
    @Override
    public void periodic() {
        double[] gains = readGains();
        if (!java.util.Arrays.equals(gains, appliedGains)) {
            report("Gains", elevator.applyGains(gains[0], gains[1], gains[2], gains[3], gains[4], gains[5], gains[6]));
            appliedGains = gains;
        }
        double[] profile = readProfile();
        if (!java.util.Arrays.equals(profile, appliedProfile)) {
            report("Profile", elevator.applyProfile(profile[0], profile[1], profile[2]));
            appliedProfile = profile;
        }
        double[] limits = readLimits();
        if (!java.util.Arrays.equals(limits, appliedLimits)) {
            report("Current limits", elevator.applyCurrentLimits(limits[0], limits[1]));
            appliedLimits = limits;
        }
    }

    /* ============================== Simple tools ============================== */

    private Command goTo(DoubleSupplier position) {
        return Commands.runOnce(() -> elevator.setElevatorPosition(position.getAsDouble()), elevator);
    }

    /** Applies "Settings/Manual Volts" while running (live editable). Stops near the soft limits. */
    private Command manualVoltage() {
        return Commands.runEnd(() -> {
            double volts = MathUtil.clamp(num("Settings/Manual Volts"), MANUAL_VOLTS_MIN, MANUAL_VOLTS_MAX);
            double pos = elevator.getElevatorDeg();
            boolean tooHigh = volts > 0 && pos > Elevator.MAX_DEG - EDGE_MARGIN;
            boolean tooLow = volts < 0 && pos < Elevator.MIN_DEG + EDGE_MARGIN;
            if (tooHigh || tooLow) {
                elevator.stopElevator();
                status("Manual voltage: stopped near the end of travel");
            } else {
                elevator.setElevatorVoltage(volts);
                status(String.format("Manual voltage: %.2f V, velocity %.2f rps", volts, elevator.getVelocity()));
            }
        }, elevator::stopElevator, elevator);
    }

    /** Applies only kG (from Gains/kG). A correct kG holds the carriage still at any height. */
    private Command holdKgOnly() {
        LinearFilter drift = LinearFilter.movingAverage(25);
        return Commands.runEnd(() -> {
            elevator.setElevatorVoltage(num("Gains/kG"));
            double v = drift.calculate(elevator.getVelocity());
            SmartDashboard.putNumber(ROOT + "Results/Drift Velocity", v);
            String verdict = Math.abs(v) < 0.1 ? "holding (kG good)" : (v > 0 ? "creeping UP (kG too high)" : "sliding DOWN (kG too low)");
            status(String.format("Hold kG only: %.2f V, drift %.2f rps, %s", num("Gains/kG"), v, verdict));
        }, elevator::stopElevator, elevator).beforeStarting(drift::reset);
    }

    private void applyMeasuredFeedforward() {
        StringBuilder applied = new StringBuilder();
        if (valid(measuredKG) && valid(measuredKS)) {
            put("Gains/kG", round(measuredKG));
            put("Gains/kS", round(measuredKS));
            applied.append(" kG kS");
        }
        if (valid(measuredKV)) {
            put("Gains/kV", round(measuredKV));
            applied.append(" kV");
        }
        if (valid(measuredKA)) {
            put("Gains/kA", round(measuredKA));
            applied.append(" kA");
        }
        status(applied.length() == 0 ? "Nothing measured yet: run tests 4 and 5 first" : "Applied measured:" + applied);
    }

    private void printConstants() {
        String text = String.format(
            "kG = %.4f; kS = %.4f; kV = %.4f; kA = %.4f; kP = %.3f; kI = %.3f; kD = %.3f; "
                + "CRUISE_VELOCITY = %.1f; ACCELERATION = %.1f; JERK = %.1f; "
                + "STATOR_CURRENT_LIMIT = %.0f; SUPPLY_CURRENT_LIMIT = %.0f;",
            num("Gains/kG"), num("Gains/kS"), num("Gains/kV"), num("Gains/kA"),
            num("Gains/kP"), num("Gains/kI"), num("Gains/kD"),
            num("Profile/Cruise Velocity"), num("Profile/Acceleration"), num("Profile/Jerk"),
            num("Limits/Stator Current"), num("Limits/Supply Current"));
        SmartDashboard.putString(ROOT + "Results/Java Constants", text);
        System.out.println("[ElevatorTuning] Copy into Elevator.java: " + text);
        status("Constants printed (Results/Java Constants and the Driver Station console)");
    }

    /* ============================== Test 4: kG and kS ============================== */

    /**
     * From the bottom: ramp the voltage up slowly until the carriage starts rising (V_up = kG + kS),
     * then ramp down until it starts falling (V_down = kG - kS).
     * kG = (V_up + V_down) / 2, kS = (V_up - V_down) / 2.
     */
    private class KgKsTest extends Command {
        private enum Phase { GO_BOTTOM, SETTLE, RAMP_UP, RAMP_DOWN, DONE }

        private final Timer timer = new Timer();
        private static final double MOVE_VELOCITY = 0.08;  // rps: counts as "started moving"
        private static final double STILL_VELOCITY = 0.02; // rps: counts as "stopped"
        private Phase phase;
        private double candidateVolts = Double.NaN;
        private double volts;
        private double startPos;
        private double peakPos;
        private double vUp;
        private double lastTime;

        KgKsTest() {
            addRequirements(elevator);
        }

        @Override
        public void initialize() {
            phase = Phase.GO_BOTTOM;
            candidateVolts = Double.NaN;
            lastTime = Timer.getFPGATimestamp();
            elevator.setElevatorPosition(Elevator.MIN_DEG);
            timer.restart();
            status("kG/kS test: going to the bottom");
        }

        @Override
        public void execute() {
            double now = Timer.getFPGATimestamp();
            double dt = MathUtil.clamp(now - lastTime, 0.0, 0.05);
            lastTime = now;
            double pos = elevator.getElevatorDeg();
            double rawVel = elevator.getVelocity();
            double rate = MathUtil.clamp(num("Settings/Ramp Rate"), 0.05, 1.0);

            boolean ramping = phase == Phase.RAMP_UP || phase == Phase.RAMP_DOWN;
            if (ramping && pos > KGKS_TEST_TOP) {
                abort("kG/kS test stopped: went above " + KGKS_TEST_TOP + " rotations");
                return;
            }
            switch (phase) {
                case GO_BOTTOM -> {
                    if (pos < 0.5 || timer.hasElapsed(4.0)) {
                        elevator.brakeElevator();
                        timer.restart();
                        phase = Phase.SETTLE;
                    }
                }
                case SETTLE -> {
                    if (timer.hasElapsed(0.5)) {
                        startPos = pos;
                        volts = 0.0;
                        phase = Phase.RAMP_UP;
                        status("kG/kS test: ramping up until it rises");
                    }
                }
                case RAMP_UP -> {
                    volts += rate * dt;
                    elevator.setElevatorVoltage(volts);
                    // remember the voltage at the first sign of upward motion; confirm it with real travel
                    if (Double.isNaN(candidateVolts) && rawVel > MOVE_VELOCITY) {
                        candidateVolts = volts;
                    } else if (!Double.isNaN(candidateVolts) && rawVel < STILL_VELOCITY && pos < startPos + 0.05) {
                        candidateVolts = Double.NaN; // it was noise
                    }
                    if (!Double.isNaN(candidateVolts) && pos > startPos + 0.15) {
                        vUp = candidateVolts;
                        candidateVolts = Double.NaN;
                        peakPos = pos;
                        phase = Phase.RAMP_DOWN;
                        SmartDashboard.putNumber(ROOT + "Results/V_up", vUp);
                        status(String.format("kG/kS test: V_up = %.3f V, ramping down until it falls", vUp));
                    } else if (volts > MAX_RAMP_VOLTS) {
                        abort("kG/kS test stopped: nothing moved up to " + MAX_RAMP_VOLTS + " V (check zero / mechanism)");
                    }
                }
                case RAMP_DOWN -> {
                    volts -= rate * dt;
                    elevator.setElevatorVoltage(volts);
                    peakPos = Math.max(peakPos, pos);
                    // remember the voltage at the first sign of downward motion; confirm it with real travel
                    if (Double.isNaN(candidateVolts) && rawVel < -MOVE_VELOCITY) {
                        candidateVolts = volts;
                    } else if (!Double.isNaN(candidateVolts) && rawVel > -STILL_VELOCITY) {
                        candidateVolts = Double.NaN;
                    }
                    if (!Double.isNaN(candidateVolts) && pos < peakPos - 0.15) {
                        double vDown = candidateVolts;
                        measuredKG = (vUp + vDown) / 2.0;
                        measuredKS = (vUp - vDown) / 2.0;
                        SmartDashboard.putNumber(ROOT + "Results/V_down", vDown);
                        SmartDashboard.putNumber(ROOT + "Results/kG", measuredKG);
                        SmartDashboard.putNumber(ROOT + "Results/kS", measuredKS);
                        status(String.format("kG/kS test done: kG = %.3f, kS = %.3f (V_up %.3f, V_down %.3f)",
                            measuredKG, measuredKS, vUp, vDown));
                        phase = Phase.DONE;
                    } else if (volts < -1.0) {
                        abort("kG/kS test stopped: it never slid down (check for binding)");
                    }
                }
                case DONE -> { }
            }
        }

        private void abort(String message) {
            status(message);
            phase = Phase.DONE;
        }

        @Override
        public boolean isFinished() {
            return phase == Phase.DONE;
        }

        @Override
        public void end(boolean interrupted) {
            elevator.stopElevator();
            if (interrupted && phase != Phase.DONE) {
                status("kG/kS test cancelled");
            }
        }

    }

    /* ============================== Test 5: kV and kA ============================== */

    /**
     * Drives up from the bottom at each test voltage, records (voltage, velocity, acceleration)
     * while moving, brakes at the stop position, and returns to the bottom.
     * Then fits: voltage = c + kV * velocity + kA * acceleration, where c is kG + kS (going up).
     */
    private class KvKaTest extends Command {
        private enum Phase { GO_BOTTOM, SETTLE, DRIVE, BRAKE, DONE }

        private final Timer timer = new Timer();
        private final List<double[]> samples = new ArrayList<>();
        private Phase phase;
        private int run;
        private double[] testVolts;

        KvKaTest() {
            addRequirements(elevator);
        }

        @Override
        public void initialize() {
            samples.clear();
            run = 0;
            testVolts = new double[] {
                MathUtil.clamp(num("Settings/kV Volts 1"), 0.5, MAX_TEST_VOLTS),
                MathUtil.clamp(num("Settings/kV Volts 2"), 0.5, MAX_TEST_VOLTS),
                MathUtil.clamp(num("Settings/kV Volts 3"), 0.5, MAX_TEST_VOLTS)};
            startGoBottom();
        }

        private void startGoBottom() {
            elevator.setElevatorPosition(Elevator.MIN_DEG);
            timer.restart();
            phase = Phase.GO_BOTTOM;
            status(String.format("kV/kA test: run %d of 3, going to the bottom", run + 1));
        }

        @Override
        public void execute() {
            double pos = elevator.getElevatorDeg();
            double vel = elevator.getVelocity();
            double stopPos = MathUtil.clamp(num("Settings/kV Stop Position"), 5.0, Elevator.MAX_DEG - 8.0);

            switch (phase) {
                case GO_BOTTOM -> {
                    if (pos < 0.5 || timer.hasElapsed(5.0)) {
                        elevator.brakeElevator();
                        timer.restart();
                        phase = Phase.SETTLE;
                    }
                }
                case SETTLE -> {
                    if (timer.hasElapsed(0.4)) {
                        timer.restart();
                        phase = Phase.DRIVE;
                        status(String.format("kV/kA test: run %d of 3 at %.1f V", run + 1, testVolts[run]));
                    }
                }
                case DRIVE -> {
                    elevator.setElevatorVoltage(testVolts[run]);
                    if (vel > 1.0) {
                        samples.add(new double[] {elevator.getMotorVoltage(), vel, elevator.getAcceleration()});
                    }
                    if (pos >= stopPos || timer.hasElapsed(3.0)) {
                        elevator.brakeElevator();
                        timer.restart();
                        phase = Phase.BRAKE;
                    }
                }
                case BRAKE -> {
                    if (Math.abs(vel) < 2.0 || timer.hasElapsed(1.5)) {
                        run++;
                        if (run < testVolts.length) {
                            startGoBottom();
                        } else {
                            elevator.setElevatorPosition(Elevator.MIN_DEG);
                            fit();
                            phase = Phase.DONE;
                        }
                    }
                }
                case DONE -> { }
            }
        }

        /* Least squares: V = c + kV*v + kA*a */
        private void fit() {
            int n = samples.size();
            SmartDashboard.putNumber(ROOT + "Results/Fit Samples", n);
            if (n < 10) {
                status("kV/kA test: not enough data (" + n + " samples). Raise the stop position or voltages.");
                return;
            }
            double[][] m = new double[3][4];
            for (double[] s : samples) {
                double[] x = {1.0, s[1], s[2]};
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        m[i][j] += x[i] * x[j];
                    }
                    m[i][3] += x[i] * s[0];
                }
            }
            double[] coef = solve(m);
            if (coef == null) {
                status("kV/kA test: fit failed (data too uniform). Use three different voltages.");
                return;
            }
            double mean = 0;
            for (double[] s : samples) mean += s[0];
            mean /= n;
            double ssRes = 0, ssTot = 0;
            for (double[] s : samples) {
                double pred = coef[0] + coef[1] * s[1] + coef[2] * s[2];
                ssRes += (s[0] - pred) * (s[0] - pred);
                ssTot += (s[0] - mean) * (s[0] - mean);
            }
            double r2 = ssTot > 0 ? 1.0 - ssRes / ssTot : 0.0;
            measuredKV = coef[1];
            measuredKA = Math.max(0.0, coef[2]);
            SmartDashboard.putNumber(ROOT + "Results/kG+kS (fit)", coef[0]);
            SmartDashboard.putNumber(ROOT + "Results/kV", measuredKV);
            SmartDashboard.putNumber(ROOT + "Results/kA", measuredKA);
            SmartDashboard.putNumber(ROOT + "Results/Fit R2", r2);
            status(String.format("kV/kA test done: kV = %.4f, kA = %.4f, kG+kS = %.3f, R2 = %.3f",
                measuredKV, measuredKA, coef[0], r2));
        }

        @Override
        public boolean isFinished() {
            return phase == Phase.DONE;
        }

        @Override
        public void end(boolean interrupted) {
            if (interrupted) {
                elevator.stopElevator();
                status("kV/kA test cancelled");
            }
        }
    }

    /* ============================== Test 3: step test ============================== */

    /**
     * Moves A -> B -> A ... with the current gains and profile, and measures each move:
     * time until settled, overshoot, peak current, peak voltage, final error.
     */
    private class StepTest extends Command {
        private enum Phase { MOVING, PAUSE, DONE }

        private static final double MAX_STEP_OVERSHOOT = 2.0; // rotations
        private final Timer timer = new Timer();
        private Phase phase;
        private boolean aborted;
        private int movesLeft;
        private double target;
        private double startPos;
        private double maxOvershoot;
        private double peakCurrent;
        private double peakVoltage;
        private double upTimeSum;
        private double downTimeSum;
        private int upCount;
        private int downCount;

        StepTest() {
            addRequirements(elevator);
        }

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
            target = MathUtil.clamp(newTarget, Elevator.MIN_DEG, Elevator.MAX_DEG);
            startPos = elevator.getElevatorDeg();
            elevator.setElevatorPosition(target);
            SmartDashboard.putNumber(ROOT + "Results/Profile Time (approx)", profileTime(Math.abs(target - startPos)));
            timer.restart();
            phase = Phase.MOVING;
        }

        @Override
        public void execute() {
            double pos = elevator.getElevatorDeg();
            double vel = elevator.getVelocity();
            double direction = Math.signum(target - startPos);
            peakCurrent = Math.max(peakCurrent, Math.abs(elevator.getLeaderCurrent()));
            peakVoltage = Math.max(peakVoltage, Math.abs(elevator.getMotorVoltage()));

            switch (phase) {
                case MOVING -> {
                    maxOvershoot = Math.max(maxOvershoot, (pos - target) * direction);
                    if ((pos - target) * direction > MAX_STEP_OVERSHOOT) {
                        SmartDashboard.putNumber(ROOT + "Results/Max Overshoot", maxOvershoot);
                        aborted = true;
                        phase = Phase.DONE;
                        status(String.format("Step test STOPPED: overshoot over %.1f rotations. Lower Acceleration, or raise kV/kA/kP.",
                            MAX_STEP_OVERSHOOT));
                        return;
                    }
                    double tol = Math.max(0.05, num("Settings/Settle Tolerance"));
                    boolean settled = Math.abs(pos - target) < tol && Math.abs(vel) < 1.0;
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
                            direction > 0 ? "up" : "down", t, settled ? "" : " (did NOT settle)", movesLeft - 1));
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
        public boolean isFinished() {
            return phase == Phase.DONE;
        }

        @Override
        public void end(boolean interrupted) {
            if (aborted) {
                elevator.stopElevator();
            } else if (phase == Phase.DONE && !interrupted) {
                status(String.format("Step test done: up %.3f s, down %.3f s, overshoot %.2f rot, peak %.0f A / %.1f V",
                    upCount > 0 ? upTimeSum / upCount : 0, downCount > 0 ? downTimeSum / downCount : 0,
                    maxOvershoot, peakCurrent, peakVoltage));
            } else {
                elevator.stopElevator();
                status("Step test cancelled");
            }
        }
    }

    /* Approximate Motion Magic time for a move: trapezoid plus one jerk ramp (a / j) */
    private double profileTime(double distance) {
        double v = Math.max(1e-6, num("Profile/Cruise Velocity"));
        double a = Math.max(1e-6, num("Profile/Acceleration"));
        double j = num("Profile/Jerk");
        double t = distance * a >= v * v ? distance / v + v / a : 2.0 * Math.sqrt(distance / a);
        return t + (j > 0 ? a / j : 0.0);
    }

    /* ============================== Helpers ============================== */

    private double[] readGains() {
        return new double[] {nonNeg("Gains/kG"), nonNeg("Gains/kS"), nonNeg("Gains/kV"), nonNeg("Gains/kA"),
            nonNeg("Gains/kP"), nonNeg("Gains/kI"), nonNeg("Gains/kD")};
    }

    private double[] readProfile() {
        return new double[] {Math.max(1.0, num("Profile/Cruise Velocity")),
            Math.max(1.0, num("Profile/Acceleration")), nonNeg("Profile/Jerk")};
    }

    private double[] readLimits() {
        return new double[] {MathUtil.clamp(num("Limits/Stator Current"), 10, 120),
            MathUtil.clamp(num("Limits/Supply Current"), 10, 80)};
    }

    private void report(String what, StatusCode code) {
        status(code.isOK() ? what + " applied" : what + " NOT applied: " + code);
    }

    private static double[] solve(double[][] m) {
        int n = 3;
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
        return new double[] {m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
    }

    private static void put(String key, double value) {
        SmartDashboard.putNumber(ROOT + key, value);
    }

    private static double num(String key) {
        return SmartDashboard.getNumber(ROOT + key, 0.0);
    }

    private static double nonNeg(String key) {
        return Math.max(0.0, num(key));
    }

    private static boolean valid(double x) {
        return !Double.isNaN(x) && x > 0;
    }

    private static double round(double x) {
        return Math.round(x * 10000.0) / 10000.0;
    }

    private static void status(String message) {
        SmartDashboard.putString(ROOT + "Results/Status", message);
    }
}
