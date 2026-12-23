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
import edu.wpi.first.wpilibj2.command.SubsystemBase;

public class Arm extends SubsystemBase {

    /* ===================== TUNING CONSTANTS (all in motor rotations) ===================== */
    // Feedforward
    public static final double kG = 0.1; // 0.154 + 0.141 + 0.178
    public static final double kS = 0.1;  //0.218 + 0.198 + 0.150
    public static final double kV = 0.1;  
    public static final double kA = 0.00; 
    // Feedback
    public static final double kP = 0.1;  
    public static final double kI = 0.0;   
    public static final double kD = 0.0;   
    // Motion Magic profile
    public static final double CRUISE_VELOCITY = 350;  
    public static final double ACCELERATION = 350;   
    public static final double JERK = 0;          
    // Safety
    public static final double STATOR_CURRENT_LIMIT = 60;
    public static final double SUPPLY_CURRENT_LIMIT = 40; 
    /* ===================================================================================== */

    public static final double MIN_DEG = 0.0;  
    public static final double MAX_DEG = 209.0; 
    public static final double gearRatio = 47.25;
    public static final double AT_TARGET_TOLERANCE = 0.5; 

    private static final CANBus kCANBus = new CANBus("canivore");
    private final TalonFX arm = new TalonFX(23, kCANBus);

    private final MotionMagicVoltage mmRequest = new MotionMagicVoltage(0).withSlot(0).withEnableFOC(false);
    private final VoltageOut voltageRequest = new VoltageOut(0).withEnableFOC(false);
    private final StaticBrake brakeRequest = new StaticBrake();

    private double armTargetPos = 0.0;

    public Arm() {
        
        TalonFXConfiguration armCfg = new TalonFXConfiguration();
        armCfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        armCfg.MotorOutput.Inverted = InvertedValue.CounterClockwise_Positive;

        armCfg.Slot0.GravityType = GravityTypeValue.Arm_Cosine;
        armCfg.Slot0.StaticFeedforwardSign = StaticFeedforwardSignValue.UseVelocitySign;
        armCfg.Slot0.kG = kG;
        armCfg.Slot0.kS = kS;
        armCfg.Slot0.kV = kV;
        armCfg.Slot0.kA = kA;
        armCfg.Slot0.kP = kP;
        armCfg.Slot0.kI = kI;
        armCfg.Slot0.kD = kD;
    

        armCfg.MotionMagic.MotionMagicCruiseVelocity = CRUISE_VELOCITY;
        armCfg.MotionMagic.MotionMagicAcceleration = ACCELERATION;
        armCfg.MotionMagic.MotionMagicJerk = JERK;

        armCfg.CurrentLimits.StatorCurrentLimit = STATOR_CURRENT_LIMIT;
        armCfg.CurrentLimits.StatorCurrentLimitEnable = true;
        armCfg.CurrentLimits.SupplyCurrentLimit = SUPPLY_CURRENT_LIMIT;
        armCfg.CurrentLimits.SupplyCurrentLimitEnable = true;

        // Software limits: the motor refuses to drive past these positions
        armCfg.SoftwareLimitSwitch.ForwardSoftLimitThreshold = MAX_DEG;
        armCfg.SoftwareLimitSwitch.ForwardSoftLimitEnable = true;
        armCfg.SoftwareLimitSwitch.ReverseSoftLimitThreshold = MIN_DEG;
        armCfg.SoftwareLimitSwitch.ReverseSoftLimitEnable = true;

        applyConfig(arm, armCfg);

        // 100 Hz on the signals the tuning dashboard and tests read (smoother graphs, better data)
        BaseStatusSignal.setUpdateFrequencyForAll(100,
            arm.getPosition(), arm.getVelocity(), arm.getAcceleration(),
            arm.getMotorVoltage(), arm.getStatorCurrent(), arm.getSupplyVoltage(),
            arm.getClosedLoopReference(), arm.getClosedLoopReferenceSlope(),
            arm.getClosedLoopError());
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

    public void setArmPosition(double pos) {
        armTargetPos = MathUtil.clamp(pos, MIN_DEG, MAX_DEG);
        arm.setControl(mmRequest.withPosition(armTargetPos* gearRatio / 360.0));
    }

    public void nudgeArm(double deltaPos) {
        setArmPosition(armTargetPos + deltaPos);
    }

    public void setArmVoltage(double volts) {
        arm.setControl(voltageRequest.withOutput(volts));
    }

    public void stopArm() {
        setArmPosition(getArmDeg());
    }

    public void zeroArm() {
        arm.setPosition(0);
        armTargetPos = 0;
    }

    public boolean isAtTarget() {
        return Math.abs(getArmDeg() - armTargetPos) < AT_TARGET_TOLERANCE;
    }

    public double getArmDeg() {
        return arm.getPosition().getValueAsDouble()* 360.0 / gearRatio;
    }

    /* ===================== Live tuning (used by the Elastic tuning dashboard) ===================== */

    /** Replace the Slot 0 gains on the leader. Gravity type and kS sign stay the same as in the constructor. */
    public StatusCode applyGains(double kG, double kS, double kV, double kA, double kP, double kI, double kD) {
        Slot0Configs slot0 = new Slot0Configs()
            .withGravityType(GravityTypeValue.Elevator_Static)
            .withStaticFeedforwardSign(StaticFeedforwardSignValue.UseVelocitySign)
            .withKG(kG).withKS(kS).withKV(kV).withKA(kA)
            .withKP(kP).withKI(kI).withKD(kD);
        return arm.getConfigurator().apply(slot0, 0.05);
    }

    /** Replace the Motion Magic profile limits (cruise velocity, acceleration, jerk). */
    public StatusCode applyProfile(double cruiseVelocity, double acceleration, double jerk) {
        MotionMagicConfigs mm = new MotionMagicConfigs()
            .withMotionMagicCruiseVelocity(cruiseVelocity)
            .withMotionMagicAcceleration(acceleration)
            .withMotionMagicJerk(jerk);
        return arm.getConfigurator().apply(mm, 0.05);
    }

    /** Short the motor leads: the strongest neutral brake (used to stop after a voltage test). */
    public void brakeArm() {
        arm.setControl(brakeRequest);
    }

    public double getTargetPosition() { return armTargetPos; }
    public double getVelocity() { return arm.getVelocity().getValueAsDouble(); }
    public double getAcceleration() { return arm.getAcceleration().getValueAsDouble(); }
    public double getMotorVoltage() { return arm.getMotorVoltage().getValueAsDouble(); }
    public double getLeaderCurrent() { return arm.getStatorCurrent().getValueAsDouble(); }
    public double getSupplyVoltage() { return arm.getSupplyVoltage().getValueAsDouble(); }
    public double getProfileReference() { return arm.getClosedLoopReference().getValueAsDouble(); }
    public double getProfileVelocity() { return arm.getClosedLoopReferenceSlope().getValueAsDouble(); }

    @Override
    public void periodic() {
        SmartDashboard.putNumber("Arm/Position", getArmDeg()); 
        SmartDashboard.putNumber("Arm/ActualPosition", armTargetPos* gearRatio / 360.0);
        SmartDashboard.putNumber("Arm/Target", armTargetPos);
        SmartDashboard.putNumber("Arm/ProfileReference", arm.getClosedLoopReference().getValueAsDouble());
        SmartDashboard.putNumber("Arm/ProfileError", arm.getClosedLoopError().getValueAsDouble());
        SmartDashboard.putNumber("Arm/Velocity", arm.getVelocity().getValueAsDouble());
        SmartDashboard.putNumber("Arm/ProfileVelocity", arm.getClosedLoopReferenceSlope().getValueAsDouble());
        SmartDashboard.putNumber("Arm/Battery", arm.getSupplyVoltage().getValueAsDouble());
        SmartDashboard.putNumber("Arm/MotorVoltage", arm.getMotorVoltage().getValueAsDouble());
        SmartDashboard.putNumber("Arm/LeaderCurrent", arm.getStatorCurrent().getValueAsDouble());
        SmartDashboard.putBoolean("Arm/AtTarget", isAtTarget());
    }
}