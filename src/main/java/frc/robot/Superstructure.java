package frc.robot;

import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.Commands;

import frc.robot.subsystems.Arm;
import frc.robot.subsystems.Elevator;

/**
 * Elevator + arm together. All robot poses (setpoints) live here, and every move between them is done
 * in a safe order so the arm never swings into the frame while the elevator is low.
 *
 * This is NOT a subsystem: its commands require the Elevator and the Arm, so anything else that uses
 * either of them (a nudge, a tuning test, another pose) cleanly interrupts a move in progress. Nothing
 * retracts on its own when interrupted; the mechanisms just hold where they are.
 *
 * Use the same commands in teleop and in auto (see RobotContainer.registerNamedCommands).
 */
public class Superstructure {

    /** Robot poses: elevator height in motor rotations, arm angle in degrees from rest. Add more here. */
    public enum Setpoint {
        STOW(3.0, 10.5),
        SCORE(25.0, 188.0);

        public final double elevatorRot;
        public final double armDeg;

        Setpoint(double elevatorRot, double armDeg) {
            this.elevatorRot = elevatorRot;
            this.armDeg = armDeg;
        }
    }

    /* ======================= SAFETY ZONES: MEASURE THESE ON THE ROBOT (move slowly!) ======================= */
    /** Elevator height (motor rotations) at which the arm can swing out without hitting the robot. */
    public static final double ELEVATOR_CLEAR_ROT = 15.0;
    /** Arm angle (degrees from rest) at or below which the arm is tucked inside and the elevator can move. */
    public static final double ARM_TUCKED_DEG = 60.0;
    /* ======================================================================================================= */

    /** Above this elevator height the driver's speed is scaled down (tipping). */
    public static final double SLOW_DRIVE_ELEVATOR_ROT = 15.0;
    public static final double SLOW_DRIVE_SCALE = 0.4;

    private final Elevator elevator;
    private final Arm arm;
    private Setpoint goal = Setpoint.STOW;

    public Superstructure(Elevator elevator, Arm arm) {
        this.elevator = elevator;
        this.arm = arm;

        // Dashboard buttons for pit testing (Elastic: drag "Superstructure" commands onto a tab)
        SmartDashboard.putData("Superstructure/Score", score());
        SmartDashboard.putData("Superstructure/Stow", stow());
    }

    /**
     * Go to a pose and finish when both mechanisms are there.
     *  - Arm ends OUTSIDE the robot: the elevator starts right away; the arm starts swinging once the
     *    elevator is high enough (ELEVATOR_CLEAR_ROT, or near its target if that is lower).
     *  - Arm ends INSIDE the robot: the arm starts tucking right away; the elevator starts once the
     *    arm is tucked (ARM_TUCKED_DEG).
     * Both still overlap, so it stays fast.
     */
    public Command goTo(Setpoint target) {
        Command motion;
        if (target.armDeg > ARM_TUCKED_DEG) {
            double clearHeight = Math.min(ELEVATOR_CLEAR_ROT, target.elevatorRot - 0.5);
            motion = Commands.parallel(
                elevator.moveTo(target.elevatorRot),
                Commands.waitUntil(() -> elevator.getElevatorDeg() >= clearHeight)
                    .andThen(arm.moveTo(target.armDeg)));
        } else {
            motion = Commands.parallel(
                arm.moveTo(target.armDeg),
                Commands.waitUntil(() -> arm.getArmDeg() <= ARM_TUCKED_DEG)
                    .andThen(elevator.moveTo(target.elevatorRot)));
        }
        return Commands.runOnce(() -> {
                goal = target;
                SmartDashboard.putString("Superstructure/Goal", target.name());
            })
            .andThen(motion)
            .withName("Superstructure to " + target.name());
    }

    public Command score() {
        return goTo(Setpoint.SCORE);
    }

    public Command stow() {
        return goTo(Setpoint.STOW);
    }

    /** True when both mechanisms are at their current targets. */
    public boolean atTarget() {
        return elevator.isAtTarget() && arm.isAtTarget();
    }

    /** The last pose that was asked for. */
    public Setpoint getGoal() {
        return goal;
    }

    /** Multiply driver speeds by this (slows the robot when the elevator is up). */
    public double driveSpeedScale() {
        return elevator.getElevatorDeg() > SLOW_DRIVE_ELEVATOR_ROT ? SLOW_DRIVE_SCALE : 1.0;
    }
}
