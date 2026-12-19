package frc.robot.subsystems;

import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.Follower;
import com.ctre.phoenix6.controls.MotionMagicDutyCycle;
import com.ctre.phoenix6.controls.VelocityVoltage;
import com.ctre.phoenix6.hardware.TalonFX;
import com.ctre.phoenix6.signals.InvertedValue;
import com.ctre.phoenix6.signals.MotorAlignmentValue;
import com.ctre.phoenix6.signals.NeutralModeValue;

import edu.wpi.first.math.MathUtil;
import edu.wpi.first.units.measure.Voltage;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.SubsystemBase;

public class Elevator extends SubsystemBase {

    private final TalonFX elevator = new TalonFX(21, "canivore");
    private final TalonFX elevator_follower = new TalonFX(20, "canivore");

    private final MotionMagicDutyCycle mmRequest = new MotionMagicDutyCycle(0);
    private final VelocityVoltage vvRequest = new VelocityVoltage(0).withSlot(0).withEnableFOC(true);
    public static final double MIN_DEG = 0.0;
    public static final double MAX_DEG = 30.0;
    private double elevTargetPos = 0.0;

    public Elevator() {

        TalonFXConfiguration eleCfg = new TalonFXConfiguration();
        eleCfg.MotorOutput.NeutralMode = NeutralModeValue.Brake;
        eleCfg.MotorOutput.Inverted = InvertedValue.Clockwise_Positive;
        eleCfg.MotorOutput.PeakForwardDutyCycle = 1;
        eleCfg.MotorOutput.PeakReverseDutyCycle = -1;
        eleCfg.Slot0.kP = 0.1;
        eleCfg.Slot0.kI = 0.0;
        eleCfg.Slot0.kD = 0;
        eleCfg.Slot0.kS = 0.0;
        eleCfg.Slot0.kV = 0.0;
        eleCfg.Slot0.kA = 0.0;
        eleCfg.Slot0.kG = 0.1;


        eleCfg.MotionMagic.withMotionMagicAcceleration(250)
                .withMotionMagicCruiseVelocity(300)
                .withMotionMagicJerk(0);
        elevator.getConfigurator().apply(eleCfg, 0.050);
        elevator_follower.setControl(new Follower(elevator.getDeviceID(), MotorAlignmentValue.Opposed));
        elevator_follower.getConfigurator().apply(eleCfg, 0.050);

    }

    public void setElevatorPosition(double pos) {
        elevTargetPos = MathUtil.clamp(pos, MIN_DEG, MAX_DEG);
        elevator.setControl(mmRequest.withPosition(elevTargetPos));
    }

    public void nudgeElevator(double deltaPos) {
        setElevatorPosition(elevTargetPos + deltaPos);
    }


    public void setElevatorVoltage(double value) {
        elevator.setVoltage(value);
    }

    public void stopElevator() {
        elevator.setVoltage(0);
    }

    public double getElevatorDeg() {
        return elevator.getPosition().getValueAsDouble();
    }

    @Override
    public void periodic() {
        SmartDashboard.putNumber("Elevator/ElevatorDeg", getElevatorDeg());
        SmartDashboard.putNumber("Elevator/ElevatorCurrent", elevator.getStatorCurrent().getValueAsDouble());
    }
}
