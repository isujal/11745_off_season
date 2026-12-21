package frc.robot;

import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.Commands;

import frc.robot.subsystems.Elevator;

/**
 * All the actions an autonomous routine can use, in one place.
 *
 * This is the ChoreoLib version of PathPlanner's "named commands": instead of
 * registering a command under a string, you write a method here that builds the
 * command, and the routines in {@link AutoRoutines} call these methods.
 *
 * Every method returns a NEW command each time it is called. Never store one
 * command and reuse it in two places (WPILib does not allow a command to be in
 * two compositions).
 *
 * The robot has two subsystems: the swerve drivetrain and the elevator. Only the
 * elevator is used here, through its existing methods (Elevator.java is not
 * changed). The "score" step is a placeholder until a scoring mechanism exists.
 *
 * Rule: none of these commands may require the drivetrain. A command that
 * requires the drivetrain would cancel the path that is driving the robot.
 */
public class AutoCommands {

    /* Elevator positions, in motor rotations (same units as Elevator.java) */
    public static final double ELEVATOR_LOW = 3.0;   // same as driver B button
    public static final double ELEVATOR_HIGH = 25.0; // same as driver A button

    /* The longest an auto will wait for the elevator before moving on anyway */
    private static final double ELEVATOR_TIMEOUT_SECONDS = 2.0;

    /* Placeholder time for "scoring" until a scoring mechanism exists */
    private static final double SCORE_TIME_SECONDS = 0.5;

    private final Elevator m_elevator;

    public AutoCommands(Elevator elevator) {
        m_elevator = elevator;
    }

    /* ---------------------------------------------------------------------
     * Building blocks
     * --------------------------------------------------------------------- */

    /**
     * Sends the elevator to a position and finishes once it gets there
     * (or after the timeout, so the auto can never get stuck).
     * Use this when the next step must wait for the elevator.
     */
    public Command elevatorTo(double position) {
        return Commands.runOnce(() -> m_elevator.setElevatorPosition(position), m_elevator)
            .andThen(Commands.waitUntil(m_elevator::isAtTarget))
            .withTimeout(ELEVATOR_TIMEOUT_SECONDS)
            .withName("Elevator to " + position);
    }

    /**
     * Starts moving the elevator and finishes immediately (does not wait).
     * Use this from event markers, so the elevator moves while the robot drives.
     */
    public Command elevatorStartMovingTo(double position) {
        return Commands.runOnce(() -> m_elevator.setElevatorPosition(position), m_elevator)
            .withName("Elevator start to " + position);
    }

    /* ---------------------------------------------------------------------
     * One method per event marker
     * (the marker NAME is what ChoreoLib uses - see AutoRoutines)
     * --------------------------------------------------------------------- */

    /** Lpath, marker "Marker" (t = 0.5 s): raise the elevator while driving. */
    public Command elevatorUp() {
        return Commands.print("[Auto] elevator_up")
            .andThen(elevatorStartMovingTo(ELEVATOR_HIGH))
            .withName("elevator_up");
    }

    /** Lpath2, marker "Marker2" (t = 0.5 s): bring the elevator back down while driving. */
    public Command elevatorInit() {
        return Commands.print("[Auto] elevator_init")
            .andThen(elevatorStartMovingTo(ELEVATOR_LOW))
            .withName("elevator_init");
    }

    /* ---------------------------------------------------------------------
     * Full sequence, used while the robot is stopped
     * --------------------------------------------------------------------- */

    /**
     * A complete score while standing still: raise the elevator and wait until it
     * is there, score (placeholder wait), then lower it and wait until it is down.
     */
    public Command scoreSequence() {
        return Commands.sequence(
            elevatorTo(ELEVATOR_HIGH),
            Commands.print("[Auto] score (placeholder)"),
            Commands.waitSeconds(SCORE_TIME_SECONDS),
            elevatorTo(ELEVATOR_LOW)
        ).withName("Score sequence");
    }
}
