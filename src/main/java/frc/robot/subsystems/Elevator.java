package frc.robot.subsystems;

import static edu.wpi.first.units.Units.Second;
import static edu.wpi.first.units.Units.Seconds;
import static edu.wpi.first.units.Units.Volts;

import com.ctre.phoenix6.BaseStatusSignal;
import com.ctre.phoenix6.CANBus;
import com.ctre.phoenix6.SignalLogger;
import com.ctre.phoenix6.configs.TalonFXConfiguration;
import com.ctre.phoenix6.controls.Follower;
import com.ctre.phoenix6.controls.MotionMagicDutyCycle;
import com.ctre.phoenix6.controls.VelocityVoltage;
import com.ctre.phoenix6.controls.VoltageOut;
import com.ctre.phoenix6.hardware.TalonFX;
import com.ctre.phoenix6.signals.InvertedValue;
import com.ctre.phoenix6.signals.MotorAlignmentValue;
import com.ctre.phoenix6.signals.NeutralModeValue;

import edu.wpi.first.math.MathUtil;
import edu.wpi.first.units.measure.Voltage;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.SubsystemBase;
import edu.wpi.first.wpilibj2.command.sysid.SysIdRoutine;

public class Elevator extends SubsystemBase {

    private final TalonFX elevator = new TalonFX(21, "canivore");
    private final TalonFX elevator_follower = new TalonFX(20, "canivore");

    private final MotionMagicDutyCycle mmRequest = new MotionMagicDutyCycle(0);
    private final VelocityVoltage vvRequest = new VelocityVoltage(0).withSlot(0).withEnableFOC(true);
    public static final double MIN_DEG = 0.0;
    public static final double MAX_DEG = 30.0;
    private double elevTargetPos = 0.0;

    /* ---------------- SysId characterization ---------------- */

    /* A test stops automatically once the elevator is this many rotations from MIN_DEG or MAX_DEG */
    private static final double SYSID_SAFETY_MARGIN = 3.0;

    /* Raw voltage request used only by SysId (FOC, same as the final closed-loop control) */
    private final VoltageOut sysIdRequest = new VoltageOut(0).withEnableFOC(true);

    private final SysIdRoutine sysIdRoutine = new SysIdRoutine(
        new SysIdRoutine.Config(
            Volts.of(1).per(Second), // Quasistatic ramp rate: 1 V/s
            Volts.of(3),             // Dynamic step voltage: small, because the travel is short
            Seconds.of(5),           // Timeout per test
            // Log the test state with SignalLogger (hoot file) so SysId can split the tests
            state -> SignalLogger.writeString("SysIdElevator_State", state.toString())
        ),
        new SysIdRoutine.Mechanism(
            // The follower follows the leader, so commanding the leader drives both motors
            volts -> elevator.setControl(sysIdRequest.withOutput(volts)),
            null, // Position, velocity and voltage are already recorded in the hoot log
            this
        )
    );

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

        /* Log the signals SysId needs at a high rate for clean characterization data */
        BaseStatusSignal.setUpdateFrequencyForAll(250,
            elevator.getPosition(),
            elevator.getVelocity(),
            elevator.getMotorVoltage());
    }

    /* True once the elevator is close enough to the end of travel in the test's direction */
    private boolean isAtSysIdLimit(SysIdRoutine.Direction direction) {
        double pos = getElevatorDeg();
        return direction == SysIdRoutine.Direction.kForward
            ? pos >= MAX_DEG - SYSID_SAFETY_MARGIN
            : pos <= MIN_DEG + SYSID_SAFETY_MARGIN;
    }

    /**
     * Quasistatic SysId test (slow voltage ramp). Hold the button to run; it also
     * stops by itself near the end of travel. Forward = up, reverse = down.
     */
    public Command sysIdQuasistatic(SysIdRoutine.Direction direction) {
        return sysIdRoutine.quasistatic(direction)
            .beforeStarting(SignalLogger::start)
            .until(() -> isAtSysIdLimit(direction));
    }

    /**
     * Dynamic SysId test (voltage step). Hold the button to run; it also
     * stops by itself near the end of travel. Forward = up, reverse = down.
     */
    public Command sysIdDynamic(SysIdRoutine.Direction direction) {
        return sysIdRoutine.dynamic(direction)
            .beforeStarting(SignalLogger::start)
            .until(() -> isAtSysIdLimit(direction));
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
