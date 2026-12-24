package frc.robot.subsystems;

import com.ctre.phoenix6.BaseStatusSignal;
import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.StatusCode;
import com.ctre.phoenix6.configs.CurrentLimitsConfigs;
import com.ctre.phoenix6.configs.MotionMagicConfigs;
import com.ctre.phoenix6.configs.Slot0Configs;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.Follower;
import com.ctre.phoenix6.controls.MotionMagicVoltage;
import com.ctre.phoenix6.controls.StaticBrake;
import com.ctre.phoenix6.controls.VoltageOut;
import com.ctre.phoenix6.hardware.TalonFX;
import com.ctre.phoenix6.signals.GravityTypeValue;
import com.ctre.phoenix6.signals.InvertedValue;
import com.ctre.phoenix6.signals.MotorAlignmentValue;
import com.ctre.phoenix6.signals.NeutralModeValue;
import com.ctre.phoenix6.signals.StaticFeedforwardSignValue;

import edu.wpi.first.math.MathUtil;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

public class Elevator extends SubsystemBase {

    /* ===================== TUNING CONSTANTS (all in motor rotations) ===================== */
    // Feedforward
    public static final double kG = 0.19; // 0.154 + 0.141 + 0.178
    public static final double kS = 0.2;  //0.218 + 0.198 + 0.150
    public static final double kV = 0.1136;  
    public static final double kA = 0.00; 
    // Feedback
    public static final double kP = 1.3;  
    public static final double kI = 0.0;   
    public static final double kD = 0.0;   
    // Motion Magic profile
    public static final double CRUISE_VELOCITY = 85;  
    public static final double ACCELERATION = 150;   
    public static final double JERK = 1500;          
    // Safety
    public static final double STATOR_CURRENT_LIMIT = 60;
    public static final double SUPPLY_CURRENT_LIMIT = 40; 
    /* ===================================================================================== */

    public static final double MIN_DEG = 0.0;  
    public static final double MAX_DEG = 30.0; 
    public static final double AT_TARGET_TOLERANCE = 0.5; 

    private static final CANBus kCANBus = new CANBus("canivore");
    private final TalonFX elevator = new TalonFX(21, kCANBus);
    private final TalonFX elevator_follower = new TalonFX(20, kCANBus);

    private final MotionMagicVoltage mmRequest = new MotionMagicVoltage(0).withSlot(0).withEnableFOC(false);
    private final VoltageOut voltageRequest = new VoltageOut(0).withEnableFOC(false);
    private final StaticBrake brakeRequest = new StaticBrake();

    private double elevTargetPos = 0.0;

    public Elevator() {
        
        TalonFXConfiguration eleCfg = new TalonFXConfiguration();
        eleCfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        eleCfg.MotorOutput.Inverted = InvertedValue.Clockwise_Positive;

        eleCfg.Slot0.GravityType = GravityTypeValue.Elevator_Static;
        eleCfg.Slot0.StaticFeedforwardSign = StaticFeedforwardSignValue.UseVelocitySign;
        eleCfg.Slot0.kG = kG;
        eleCfg.Slot0.kS = kS;
        eleCfg.Slot0.kV = kV;
        eleCfg.Slot0.kA = kA;
        eleCfg.Slot0.kP = kP;
        eleCfg.Slot0.kI = kI;
        eleCfg.Slot0.kD = kD;

        eleCfg.MotionMagic.MotionMagicCruiseVelocity = CRUISE_VELOCITY;
        eleCfg.MotionMagic.MotionMagicAcceleration = ACCELERATION;
        eleCfg.MotionMagic.MotionMagicJerk = JERK;

        eleCfg.CurrentLimits.StatorCurrentLimit = STATOR_CURRENT_LIMIT;
        eleCfg.CurrentLimits.StatorCurrentLimitEnable = true;
        eleCfg.CurrentLimits.SupplyCurrentLimit = SUPPLY_CURRENT_LIMIT;
        eleCfg.CurrentLimits.SupplyCurrentLimitEnable = true;

        // Software limits: the motor refuses to drive past these positions
        eleCfg.SoftwareLimitSwitch.ForwardSoftLimitThreshold = MAX_DEG;
        eleCfg.SoftwareLimitSwitch.ForwardSoftLimitEnable = true;
        eleCfg.SoftwareLimitSwitch.ReverseSoftLimitThreshold = MIN_DEG;
        eleCfg.SoftwareLimitSwitch.ReverseSoftLimitEnable = true;

        applyConfig(elevator, eleCfg);

        TalonFXConfiguration followerCfg = new TalonFXConfiguration();
        followerCfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        followerCfg.CurrentLimits = eleCfg.CurrentLimits;
        applyConfig(elevator_follower, followerCfg);

        elevator_follower.setControl(new Follower(elevator.getDeviceID(), MotorAlignmentValue.Opposed));

        // 100 Hz on the signals the tuning dashboard and tests read (smoother graphs, better data)
        BaseStatusSignal.setUpdateFrequencyForAll(100,
            elevator.getPosition(), elevator.getVelocity(), elevator.getAcceleration(),
            elevator.getMotorVoltage(), elevator.getStatorCurrent(), elevator.getSupplyVoltage(),
            elevator.getClosedLoopReference(), elevator.getClosedLoopReferenceSlope(),
            elevator.getClosedLoopError(), elevator_follower.getStatorCurrent());
    }

    /* Apply a config, retrying a few times so a busy CAN bus at boot doesn't skip it */
    private static void applyConfig(TalonFX motor, TalonFXConfiguration cfg) {
        StatusCode status = StatusCode.StatusCodeNotInitialized;
        for (int i = 0; i < 5; i++) {
            status = motor.getConfigurator().apply(cfg, 0.1);
            if (status.isOK()) break;
        }
        if (!status.isOK()) {
            System.out.println("Elevator config failed on ID " + motor.getDeviceID() + ": " + status);
        }
    }

    public void setElevatorPosition(double pos) {
        elevTargetPos = MathUtil.clamp(pos, MIN_DEG, MAX_DEG);
        elevator.setControl(mmRequest.withPosition(elevTargetPos));
    }

    public void nudgeElevator(double deltaPos) {
        setElevatorPosition(elevTargetPos + deltaPos);
    }

    public void setElevatorVoltage(double volts) {
        elevator.setControl(voltageRequest.withOutput(volts));
    }

    public void stopElevator() {
        setElevatorPosition(getElevatorDeg());
    }

    public void zeroElevator() {
        elevator.setPosition(0);
        elevTargetPos = 0;
    }

    public boolean isAtTarget() {
        return Math.abs(getElevatorDeg() - elevTargetPos) < AT_TARGET_TOLERANCE;
    }

    public double getElevatorDeg() {
        return elevator.getPosition().getValueAsDouble();
    }

    /* ===================== Commands (each one requires this elevator) ===================== */

    /** Start a move to a height (motor rotations) and finish right away. The TalonFX keeps moving/holding. */
    public Command setTarget(double rot) {
        return runOnce(() -> setElevatorPosition(rot)).withName("Elevator target " + rot);
    }

    /** Move to a height (motor rotations) and finish when it gets there. It keeps holding afterwards. */
    public Command moveTo(double rot) {
        return runOnce(() -> setElevatorPosition(rot))
            .andThen(Commands.waitUntil(this::isAtTarget))
            .withName("Elevator to " + rot);
    }

    /** Move the target up or down by a small amount (motor rotations). */
    public Command nudge(double deltaRot) {
        return runOnce(() -> nudgeElevator(deltaRot)).withName("Elevator nudge " + deltaRot);
    }

    /** Apply a voltage while the command runs (e.g. while a trigger is held), then hold where it stopped. */
    public Command manualVoltage(double volts) {
        return runEnd(() -> setElevatorVoltage(volts), this::stopElevator).withName("Elevator manual " + volts + " V");
    }

    /* ===================== Live tuning (used by the Elastic tuning dashboard) ===================== */

    /** Replace the Slot 0 gains on the leader. Gravity type and kS sign stay the same as in the constructor. */
    public StatusCode applyGains(double kG, double kS, double kV, double kA, double kP, double kI, double kD) {
        Slot0Configs slot0 = new Slot0Configs()
            .withGravityType(GravityTypeValue.Elevator_Static)
            .withStaticFeedforwardSign(StaticFeedforwardSignValue.UseVelocitySign)
            .withKG(kG).withKS(kS).withKV(kV).withKA(kA)
            .withKP(kP).withKI(kI).withKD(kD);
        return elevator.getConfigurator().apply(slot0, 0.05);
    }

    /** Replace the Motion Magic profile limits (cruise velocity, acceleration, jerk). */
    public StatusCode applyProfile(double cruiseVelocity, double acceleration, double jerk) {
        MotionMagicConfigs mm = new MotionMagicConfigs()
            .withMotionMagicCruiseVelocity(cruiseVelocity)
            .withMotionMagicAcceleration(acceleration)
            .withMotionMagicJerk(jerk);
        return elevator.getConfigurator().apply(mm, 0.05);
    }

    /** Replace the stator and supply current limits on both motors. */
    public StatusCode applyCurrentLimits(double statorAmps, double supplyAmps) {
        CurrentLimitsConfigs limits = new CurrentLimitsConfigs()
            .withStatorCurrentLimit(statorAmps).withStatorCurrentLimitEnable(true)
            .withSupplyCurrentLimit(supplyAmps).withSupplyCurrentLimitEnable(true);
        StatusCode leader = elevator.getConfigurator().apply(limits, 0.05);
        StatusCode follower = elevator_follower.getConfigurator().apply(limits, 0.05);
        return leader.isOK() ? follower : leader;
    }

    /** Short the motor leads: the strongest neutral brake (used to stop after a voltage test). */
    public void brakeElevator() {
        elevator.setControl(brakeRequest);
    }

    public double getTargetPosition() { return elevTargetPos; }
    public double getVelocity() { return elevator.getVelocity().getValueAsDouble(); }
    public double getAcceleration() { return elevator.getAcceleration().getValueAsDouble(); }
    public double getMotorVoltage() { return elevator.getMotorVoltage().getValueAsDouble(); }
    public double getLeaderCurrent() { return elevator.getStatorCurrent().getValueAsDouble(); }
    public double getFollowerCurrent() { return elevator_follower.getStatorCurrent().getValueAsDouble(); }
    public double getSupplyVoltage() { return elevator.getSupplyVoltage().getValueAsDouble(); }
    public double getProfileReference() { return elevator.getClosedLoopReference().getValueAsDouble(); }
    public double getProfileVelocity() { return elevator.getClosedLoopReferenceSlope().getValueAsDouble(); }

    @Override
    public void periodic() {
        SmartDashboard.putNumber("Elevator/Position", getElevatorDeg());
        SmartDashboard.putNumber("Elevator/Target", elevTargetPos);
        SmartDashboard.putNumber("Elevator/ProfileReference", elevator.getClosedLoopReference().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/ProfileError", elevator.getClosedLoopError().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/Velocity", elevator.getVelocity().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/ProfileVelocity", elevator.getClosedLoopReferenceSlope().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/Battery", elevator.getSupplyVoltage().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/MotorVoltage", elevator.getMotorVoltage().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/LeaderCurrent", elevator.getStatorCurrent().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/FollowerCurrent", elevator_follower.getStatorCurrent().getValueAsDouble());
        SmartDashboard.putBoolean("Elevator/AtTarget", isAtTarget());
    }
}