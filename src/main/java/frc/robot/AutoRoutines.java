package frc.robot;

import choreo.auto.AutoFactory;
import choreo.auto.AutoRoutine;
import choreo.auto.AutoTrajectory;

import edu.wpi.first.wpilibj2.command.Commands;

/**
 * The autonomous routines, from simplest to most complete.
 *
 * Trajectories (in src/main/deploy/choreo):
 *   Lpath  - 2 m straight forward, facing 0 deg, up to 2 m/s.  Marker "Marker"  at 0.5 s
 *   Lpath2 - 1 m to the left while turning to 90 deg, up to 1 m/s. Marker "Marker2" at 0.5 s
 *   Both start and end with a Stop Point, and Lpath2 starts where Lpath ends.
 *
 * How a ChoreoLib routine works:
 *  1. routine.trajectory("Lpath") loads src/main/deploy/choreo/Lpath.traj
 *     (the name is the file name without ".traj").
 *  2. You attach commands to TRIGGERS:
 *       routine.active()        - the routine just started (auto began)
 *       traj.atTime("Marker")   - the robot reached the event marker named "Marker"
 *       traj.atTime(1.0)        - 1.0 s into this trajectory
 *       traj.done()             - the trajectory just finished
 *       traj.active()           - this trajectory is currently being driven
 *  3. The AutoChooser in RobotContainer shows each routine on the dashboard.
 *
 * Event markers: the string in atTime("...") must be EXACTLY the marker's NAME in
 * Choreo (case-sensitive): "Marker" in Lpath and "Marker2" in Lpath2. The command
 * typed inside each marker in Choreo (elevator_up, elevator_init) is NOT used by
 * ChoreoLib - it only exists for PathPlanner. If you rename a marker in Choreo,
 * rename it here too.
 *
 * Only the FIRST trajectory resets odometry. Lpath2 starts where Lpath ends, so
 * resetting again would hide any drift instead of correcting it.
 */
public class AutoRoutines {
    private final AutoFactory m_factory;
    private final AutoCommands m_commands;

    public AutoRoutines(AutoFactory factory, AutoCommands commands) {
        m_factory = factory;
        m_commands = commands;
    }

    /**
     * Routine 1 - the simplest possible auto: drive Lpath only (2 m straight).
     * No elevator, no markers. Run this first to check the path following itself.
     */
    public AutoRoutine lpathOnly() {
        final AutoRoutine routine = m_factory.newRoutine("Lpath only");
        final AutoTrajectory lpath = routine.trajectory("Lpath");

        // When the auto starts: put the robot's pose at the path's start, then drive it
        routine.active().onTrue(
            lpath.resetOdometry()
                .andThen(lpath.cmd())
        );
        return routine;
    }

    /**
     * Routine 2 - the same as PathPlanner's LPath_auto: Lpath, then Lpath2.
     * Uses a trigger to start the second path: "when Lpath is done, drive Lpath2".
     * No elevator, no markers.
     */
    public AutoRoutine lpathAuto() {
        final AutoRoutine routine = m_factory.newRoutine("LPath_auto");
        final AutoTrajectory lpath = routine.trajectory("Lpath");
        final AutoTrajectory lpath2 = routine.trajectory("Lpath2");

        routine.active().onTrue(
            lpath.resetOdometry()
                .andThen(lpath.cmd())
        );
        lpath.done().onTrue(lpath2.cmd());

        return routine;
    }

    /**
     * Routine 3 - LPath_auto plus the event markers.
     * The elevator goes up during Lpath and comes back down during Lpath2,
     * while the robot keeps driving.
     */
    public AutoRoutine lpathAutoWithMarkers() {
        final AutoRoutine routine = m_factory.newRoutine("LPath_auto with markers");
        final AutoTrajectory lpath = routine.trajectory("Lpath");
        final AutoTrajectory lpath2 = routine.trajectory("Lpath2");

        routine.active().onTrue(
            lpath.resetOdometry()
                .andThen(lpath.cmd())
        );
        lpath.done().onTrue(lpath2.cmd());

        // Marker name in Choreo  ->  what to do
        lpath.atTime("Marker").onTrue(m_commands.elevatorUp());     // Lpath,  t = 0.5 s
        lpath2.atTime("Marker2").onTrue(m_commands.elevatorInit()); // Lpath2, t = 0.5 s

        return routine;
    }

    /**
     * Routine 4 - actions OUTSIDE the paths, written as one plain command sequence
     * (the same idea as blocks in a PathPlanner auto):
     *   drive Lpath -> stop and score (elevator up, wait, down) -> drive Lpath2
     *   -> make sure the elevator is down.
     * No markers here, so each step starts only after the previous one finishes.
     */
    public AutoRoutine lpathAutoWithSequence() {
        final AutoRoutine routine = m_factory.newRoutine("LPath_auto with score sequence");
        final AutoTrajectory lpath = routine.trajectory("Lpath");
        final AutoTrajectory lpath2 = routine.trajectory("Lpath2");

        routine.active().onTrue(
            Commands.sequence(
                lpath.resetOdometry(),
                lpath.cmd(),
                m_commands.scoreSequence(),
                lpath2.cmd(),
                m_commands.elevatorTo(AutoCommands.ELEVATOR_LOW)
            )
        );
        return routine;
    }
}
