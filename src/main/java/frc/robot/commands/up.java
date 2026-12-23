package frc.robot.commands;

import edu.wpi.first.wpilibj2.command.Command;
import frc.robot.subsystems.Arm;
import frc.robot.subsystems.Elevator;
/** INTAKE MODE (your original IntakeSeq): pivot out to 120 deg, roller on, shooter/feeder off, hood home. */
public class up extends Command {

    private final Elevator elevator;
    private final Arm arm;

    public up(Elevator elevator, Arm arm) {
        this.elevator = elevator;
        this.arm = arm;
        addRequirements(elevator, arm);
    }

    @Override
    public void initialize() {
        elevator.setElevatorPosition(25);
        arm.setArmPosition(188);
    }


    @Override
    public void end(boolean interrupted) {
        elevator.setElevatorPosition(3);
        arm.setArmPosition(10.5);
    }

    @Override
    public boolean isFinished() {
        return false; // stays in intake mode until another mode replaces it
    }
}
