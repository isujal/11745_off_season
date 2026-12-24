package frc.robot.subsystems;

import com.ctre.phoenix6.BaseStatusSignal;
import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.StatusCode;
import com.ctre.phoenix6.configs.CurrentLimitsConfigs;
import com.ctre.phoenix6.configs.MotionMagicConfigs;
import com.ctre.phoenix6.configs.Slot0Configs;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.MotionMagicVoltage;
import com.ctre.phoenix6.controls.StaticBrake;
import com.ctre.phoenix6.controls.VoltageOut;
import com.ctre.phoenix6.hardware.TalonFX;
import com.ctre.phoenix6.signals.GravityTypeValue;
import com.ctre.phoenix6.signals.InvertedValue;
import com.ctre.phoenix6.signals.NeutralModeValue;
import com.ctre.phoenix6.signals.StaticFeedforwardSignValue;

import edu.wpi.first.math.MathUtil;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.Command.InterruptionBehavior;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

import frc.robot.commands.HardStopHomingCommand;


public class Arm extends SubsystemBase {

    /* ===================== TUNING CONSTANTS (arm rotations, see units above) ===================== */
    // Feedforward
    public static final double kG = 0.028;
    public static final double kS = 0.257;
    public static final double kV = 4.387;  // was 0.1 per motor rotation = 0.1 * 47.25 per arm rotation
    public static final double kA = 0.00;
    // Feedback
    public static final double kP = 210.0;  // 1 deg of error -> 20 / 360 = 0.056 V
    public static final double kI = 0.0;
    public static final double kD = 0.0;
    // Motion Magic profile (safe starting values; tune them with the guide)
    public static final double CRUISE_VELOCITY = 70.0; // arm rot/s (360 deg/s)
    public static final double ACCELERATION = 12.0;    // arm rot/s^2
    public static final double JERK = 80.0;           // arm rot/s^3 (0.1 s ramp)
    // Safety
    public static final double STATOR_CURRENT_LIMIT = 60;
    public static final double SUPPLY_CURRENT_LIMIT = 40;
    // Gravity reference: arm position (deg from rest) where the arm is horizontal. MEASURE THIS.
    public static final double HORIZONTAL_DEG = 0.0;
    /* ============================================================================================ */

    public static final double MIN_DEG = 0.0;
    public static final double MAX_DEG = 209.0;

    /*
     * Hard-stop homing (HardStopHomingCommand). The hard stop is the rest position = 0 deg, and gravity holds
     * the arm on it. Numbers are MOTOR rotations (not arm rotations): 5 rot max travel = about 38 deg of arm.
     * After the first test, set stall amps to about 60% of Homing/Arm/PeakAmps.
     */
    private static final HardStopHomingCommand.Config HOMING = HardStopHomingCommand.Config.GENTLE
        .withSeekVolts(-0.5)          // negative = toward 0 deg (the stop)
        .withStallAmps(10.0)
        .withStallVelocity(0.3)
        .withSettle(0.05, 0.25)
        .withMaxTravel(5.0)
        .withTimeout(5.0);
    public static final double GEAR_RATIO = 47.25; // motor rotations per arm rotation
    public static final double AT_TARGET_TOLERANCE = 0.5; // degrees

    private static final CANBus kCANBus = new CANBus("canivore");
    private final TalonFX arm = new TalonFX(23, kCANBus);

    private final MotionMagicVoltage mmRequest = new MotionMagicVoltage(0).withSlot(0).withEnableFOC(false);
    private final VoltageOut voltageRequest = new VoltageOut(0).withEnableFOC(false);
    private final StaticBrake brakeRequest = new StaticBrake();

    private final BaseStatusSignal[] signals;

    private double armTargetDeg = 0.0;
    private boolean homed = false;
    private double horizontalDeg = HORIZONTAL_DEG;
    private double[] gains = {kG, kS, kV, kA, kP, kI, kD};

    public Arm() {
        TalonFXConfiguration armCfg = new TalonFXConfiguration();
        armCfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        armCfg.MotorOutput.Inverted = InvertedValue.CounterClockwise_Positive;

        // Positions, velocities, gains and soft limits are in ARM rotations from here on
        armCfg.Feedback.SensorToMechanismRatio = GEAR_RATIO;

        armCfg.Slot0 = slot0(kG, kS, kV, kA, kP, kI, kD, horizontalDeg);

        armCfg.MotionMagic.MotionMagicCruiseVelocity = CRUISE_VELOCITY;
        armCfg.MotionMagic.MotionMagicAcceleration = ACCELERATION;
        armCfg.MotionMagic.MotionMagicJerk = JERK;

        armCfg.CurrentLimits.StatorCurrentLimit = STATOR_CURRENT_LIMIT;
        armCfg.CurrentLimits.StatorCurrentLimitEnable = true;
        armCfg.CurrentLimits.SupplyCurrentLimit = SUPPLY_CURRENT_LIMIT;
        armCfg.CurrentLimits.SupplyCurrentLimitEnable = true;

        // Software limits (arm rotations): the motor refuses to drive past these positions
        armCfg.SoftwareLimitSwitch.ForwardSoftLimitThreshold = MAX_DEG / 360.0;
        armCfg.SoftwareLimitSwitch.ForwardSoftLimitEnable = true;
        armCfg.SoftwareLimitSwitch.ReverseSoftLimitThreshold = MIN_DEG / 360.0;
        armCfg.SoftwareLimitSwitch.ReverseSoftLimitEnable = true;

        applyConfig(arm, armCfg);

        signals = new BaseStatusSignal[] {
            arm.getPosition(), arm.getVelocity(), arm.getAcceleration(),
            arm.getMotorVoltage(), arm.getStatorCurrent(), arm.getSupplyVoltage(),
            arm.getClosedLoopReference(), arm.getClosedLoopReferenceSlope(), arm.getClosedLoopError()};
        // 100 Hz on the signals the tuning dashboard and tests read (smoother graphs, better data)
        BaseStatusSignal.setUpdateFrequencyForAll(100, signals);
    }


    private static Slot0Configs slot0(double kG, double kS, double kV, double kA,
                                      double kP, double kI, double kD, double horizontalDeg) {
        double offsetDeg = MathUtil.inputModulus(-horizontalDeg, -180.0, 180.0);
        double gravitySign = 1.0;
        if (offsetDeg > 90.0) {
            offsetDeg -= 180.0;
            gravitySign = -1.0;
        } else if (offsetDeg < -90.0) {
            offsetDeg += 180.0;
            gravitySign = -1.0;
        }
        return new Slot0Configs()
            .withGravityType(GravityTypeValue.Arm_Cosine)
            .withGravityArmPositionOffset(offsetDeg / 360.0)
            .withStaticFeedforwardSign(StaticFeedforwardSignValue.UseVelocitySign)
            .withKG(gravitySign * kG).withKS(kS).withKV(kV).withKA(kA)
            .withKP(kP).withKI(kI).withKD(kD);
    }

    /* Apply a config, retrying a few times so a busy CAN bus at boot doesn't skip it */
    private static void applyConfig(TalonFX motor, TalonFXConfiguration cfg) {
        StatusCode status = StatusCode.StatusCodeNotInitialized;
        for (int i = 0; i < 5; i++) {
            status = motor.getConfigurator().apply(cfg, 0.1);
            if (status.isOK()) break;
        }
        if (!status.isOK()) {
            System.out.println("Arm config failed on ID " + motor.getDeviceID() + ": " + status);
        }
    }

    /** Move to an angle in degrees from rest (Motion Magic). */
    public void setArmPosition(double deg) {
        armTargetDeg = MathUtil.clamp(deg, MIN_DEG, MAX_DEG);
        arm.setControl(mmRequest.withPosition(armTargetDeg / 360.0));
    }

    public void nudgeArm(double deltaDeg) {
        setArmPosition(armTargetDeg + deltaDeg);
    }

    public void setArmVoltage(double volts) {
        arm.setControl(voltageRequest.withOutput(volts));
    }

    /** Hold the current angle. */
    public void stopArm() {
        setArmPosition(getArmDeg());
    }

    /** Call with the arm resting on its hard stop. */
    public void zeroArm() {
        arm.setPosition(0);
        armTargetDeg = 0;
        homed = true;
    }

    /* ===================== Homing ===================== */

    /** Find the hard stop and call it 0 deg. Nothing can interrupt it (it takes about a second). */
    public Command home() {
        return new HardStopHomingCommand("Arm", arm, HOMING, this::onHomed, this)
            .withInterruptBehavior(InterruptionBehavior.kCancelIncoming)
            .withName("Arm home");
    }

    /** Home only if the arm has not been homed since the robot code started. */
    public Command homeIfNeeded() {
        // unless() drops the interrupt behavior of home(), so set it again here
        return home().unless(this::isHomed)
            .withInterruptBehavior(InterruptionBehavior.kCancelIncoming)
            .withName("Arm home if needed");
    }

    public boolean isHomed() {
        return homed;
    }

    private void onHomed() {
        armTargetDeg = 0;   // the arm rests on the stop; the old target is no longer valid
        homed = true;
    }

    public boolean isAtTarget() {
        return Math.abs(getArmDeg() - armTargetDeg) < AT_TARGET_TOLERANCE;
    }

    /** Degrees from rest. */
    public double getArmDeg() {
        return arm.getPosition().getValueAsDouble() * 360.0;
    }

    /** Degrees above horizontal (negative below). 90 = straight up. */
    public double getAngleFromHorizontalDeg() {
        return getArmDeg() - horizontalDeg;
    }

    /* ===================== Commands (each one requires this arm) ===================== */

    /** Start a move to an angle (degrees from rest) and finish right away. The TalonFX keeps moving/holding. */
    public Command setTarget(double deg) {
        return runOnce(() -> setArmPosition(deg)).withName("Arm target " + deg);
    }

    /** Move to an angle (degrees from rest) and finish when it gets there. It keeps holding afterwards. */
    public Command moveTo(double deg) {
        return runOnce(() -> setArmPosition(deg))
            .andThen(Commands.waitUntil(this::isAtTarget))
            .withName("Arm to " + deg);
    }

    /** Move the target by a small angle (degrees). */
    public Command nudge(double deltaDeg) {
        return runOnce(() -> nudgeArm(deltaDeg)).withName("Arm nudge " + deltaDeg);
    }

    /** Zero the angle; the arm must be resting on its hard stop. Works while disabled. */
    public Command zero() {
        return runOnce(this::zeroArm).ignoringDisable(true).withName("Zero arm");
    }

    /* ===================== Live tuning (used by the Elastic arm tuning dashboard) ===================== */

    /** Replace the Slot 0 gains. Gravity stays Arm_Cosine, using the current horizontal angle. */
    public StatusCode applyGains(double kG, double kS, double kV, double kA, double kP, double kI, double kD) {
        gains = new double[] {kG, kS, kV, kA, kP, kI, kD};
        return arm.getConfigurator().apply(slot0(kG, kS, kV, kA, kP, kI, kD, horizontalDeg), 0.05);
    }

    /** Change where horizontal is (degrees from rest) and re-apply the gravity offset. */
    public StatusCode setHorizontalDeg(double deg) {
        horizontalDeg = deg;
        return applyGains(gains[0], gains[1], gains[2], gains[3], gains[4], gains[5], gains[6]);
    }

    public double getHorizontalDeg() { return horizontalDeg; }

    /** Motion Magic limits in arm rotations: rot/s, rot/s^2, rot/s^3. */
    public StatusCode applyProfile(double cruiseVelocity, double acceleration, double jerk) {
        MotionMagicConfigs mm = new MotionMagicConfigs()
            .withMotionMagicCruiseVelocity(cruiseVelocity)
            .withMotionMagicAcceleration(acceleration)
            .withMotionMagicJerk(jerk);
        return arm.getConfigurator().apply(mm, 0.05);
    }

    public StatusCode applyCurrentLimits(double statorAmps, double supplyAmps) {
        CurrentLimitsConfigs limits = new CurrentLimitsConfigs()
            .withStatorCurrentLimit(statorAmps).withStatorCurrentLimitEnable(true)
            .withSupplyCurrentLimit(supplyAmps).withSupplyCurrentLimitEnable(true);
        return arm.getConfigurator().apply(limits, 0.05);
    }

    /** Short the motor leads: the strongest neutral brake (used to stop after a voltage test). */
    public void brakeArm() {
        arm.setControl(brakeRequest);
    }

    public double getTargetDeg() { return armTargetDeg; }
    /** Degrees per second. */
    public double getVelocityDegPerSec() { return arm.getVelocity().getValueAsDouble() * 360.0; }
    /** Arm rotations per second (the unit kV uses). */
    public double getVelocityRps() { return arm.getVelocity().getValueAsDouble(); }
    /** Arm rotations per second^2 (the unit kA uses). */
    public double getAccelerationRps2() { return arm.getAcceleration().getValueAsDouble(); }
    public double getMotorVoltage() { return arm.getMotorVoltage().getValueAsDouble(); }
    public double getCurrent() { return arm.getStatorCurrent().getValueAsDouble(); }
    public double getSupplyVoltage() { return arm.getSupplyVoltage().getValueAsDouble(); }

    @Override
    public void periodic() {
        BaseStatusSignal.refreshAll(signals);
        SmartDashboard.putNumber("Arm/Position", getArmDeg());
        SmartDashboard.putNumber("Arm/Target", armTargetDeg);
        SmartDashboard.putNumber("Arm/AngleFromHorizontal", getAngleFromHorizontalDeg());
        SmartDashboard.putNumber("Arm/ProfileReference", arm.getClosedLoopReference().getValueAsDouble() * 360.0);
        SmartDashboard.putNumber("Arm/ProfileError", arm.getClosedLoopError().getValueAsDouble() * 360.0);
        SmartDashboard.putNumber("Arm/Velocity", getVelocityDegPerSec());
        SmartDashboard.putNumber("Arm/ProfileVelocity", arm.getClosedLoopReferenceSlope().getValueAsDouble() * 360.0);
        SmartDashboard.putNumber("Arm/GravityFF", gains[0] * Math.cos(Math.toRadians(getAngleFromHorizontalDeg())));
        SmartDashboard.putNumber("Arm/Battery", getSupplyVoltage());
        SmartDashboard.putNumber("Arm/MotorVoltage", getMotorVoltage());
        SmartDashboard.putNumber("Arm/Current", getCurrent());
        SmartDashboard.putBoolean("Arm/AtTarget", isAtTarget());
        SmartDashboard.putBoolean("Arm/Homed", homed);
    }
}
