package frc.robot.subsystems;

import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.StatusCode;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.Follower;
import com.ctre.phoenix6.controls.MotionMagicVoltage;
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

public class Elevator extends SubsystemBase {

    /* ===================== TUNING CONSTANTS (all in motor rotations) ===================== */
    // Feedforward
    private static final double kG = 0.30;  
    private static final double kS = 0.10;  
    private static final double kV = 0.10;  
    private static final double kA = 0.00; 
    // Feedback
    private static final double kP = 1.2;  
    private static final double kI = 0.0;   
    private static final double kD = 0.0;   
    // Motion Magic profile
    private static final double CRUISE_VELOCITY = 80;  
    private static final double ACCELERATION = 200;   
    private static final double JERK = 2000;          
    // Safety
    private static final double STATOR_CURRENT_LIMIT = 60;
    private static final double SUPPLY_CURRENT_LIMIT = 40; 
    /* ===================================================================================== */

    public static final double MIN_DEG = 0.0;  
    public static final double MAX_DEG = 30.0; 
    private static final double AT_TARGET_TOLERANCE = 0.5; 

    private static final CANBus kCANBus = new CANBus("canivore");
    private final TalonFX elevator = new TalonFX(21, kCANBus);
    private final TalonFX elevator_follower = new TalonFX(20, kCANBus);

    private final MotionMagicVoltage mmRequest = new MotionMagicVoltage(0).withSlot(0).withEnableFOC(false);
    private final VoltageOut voltageRequest = new VoltageOut(0).withEnableFOC(false);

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

    @Override
    public void periodic() {
        SmartDashboard.putNumber("Elevator/Position", getElevatorDeg());
        SmartDashboard.putNumber("Elevator/Target", elevTargetPos);
        SmartDashboard.putNumber("Elevator/ProfileReference", elevator.getClosedLoopReference().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/ProfileError", elevator.getClosedLoopError().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/Velocity", elevator.getVelocity().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/MotorVoltage", elevator.getMotorVoltage().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/LeaderCurrent", elevator.getStatorCurrent().getValueAsDouble());
        SmartDashboard.putNumber("Elevator/FollowerCurrent", elevator_follower.getStatorCurrent().getValueAsDouble());
        SmartDashboard.putBoolean("Elevator/AtTarget", isAtTarget());
    }
}