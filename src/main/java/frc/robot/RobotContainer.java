// Copyright (c) FIRST and other WPILib contributors.
// Open Source Software; you can modify and/or share it under the terms of
// the WPILib BSD license file in the root directory of this project.

package frc.robot;

import static edu.wpi.first.units.Units.*;

import com.ctre.phoenix6.SignalLogger;
import com.ctre.phoenix6.swerve.SwerveModule.DriveRequestType;
import com.ctre.phoenix6.swerve.SwerveRequest;

import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import choreo.auto.AutoChooser;
import choreo.auto.AutoFactory;
import choreo.auto.AutoRoutine;
import choreo.auto.AutoTrajectory;

import edu.wpi.first.math.geometry.Rotation2d;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.CommandScheduler;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.InstantCommand;
import edu.wpi.first.wpilibj2.command.button.CommandXboxController;
import edu.wpi.first.wpilibj2.command.button.RobotModeTriggers;
import edu.wpi.first.wpilibj2.command.sysid.SysIdRoutine.Direction;

import frc.robot.generated.TunerConstants;
import frc.robot.subsystems.CommandSwerveDrivetrain;
import frc.robot.subsystems.Elevator;

public class RobotContainer {
    public double speed = 0.2;
    private double MaxSpeed = speed * 1.0 * TunerConstants.kSpeedAt12Volts.in(MetersPerSecond); // kSpeedAt12Volts desired top speed
    private double MaxAngularRate = speed * RotationsPerSecond.of(0.75).in(RadiansPerSecond); // 3/4 of a rotation per second max angular velocity

    /* Setting up bindings for necessary control of the swerve drive platform */
    private final SwerveRequest.FieldCentric drive = new SwerveRequest.FieldCentric()
            .withDeadband(MaxSpeed * 0.1).withRotationalDeadband(MaxAngularRate * 0.1) // Add a 10% deadband
            .withDriveRequestType(DriveRequestType.OpenLoopVoltage); // Use open-loop control for drive motors
    private final SwerveRequest.SwerveDriveBrake brake = new SwerveRequest.SwerveDriveBrake();
    private final SwerveRequest.PointWheelsAt point = new SwerveRequest.PointWheelsAt();

    private final Telemetry logger = new Telemetry(MaxSpeed);

    private final CommandXboxController joystick = new CommandXboxController(0);
    /* Second controller (port 1), used only for elevator SysId */
    private final CommandXboxController operator = new CommandXboxController(1);

    public final CommandSwerveDrivetrain drivetrain = TunerConstants.createDrivetrain();
    
    private final Elevator elevator = new Elevator();

    /* Choreo: connects Choreo paths to the drivetrain, and the dashboard auto picker */
    private final AutoFactory autoFactory = drivetrain.createAutoFactory();
    private final AutoChooser autoChooser = new AutoChooser();

    public RobotContainer() {
        configureBindings();
        configureAutos();
    }

    private void configureBindings() {
        // Note that X is defined as forward according to WPILib convention,
        // and Y is defined as to the left according to WPILib convention.
        drivetrain.setDefaultCommand(
            // Drivetrain will execute this command periodically
            drivetrain.applyRequest(() ->
                drive.withVelocityX(-joystick.getLeftY() * MaxSpeed) // Drive forward with negative Y (forward)
                    .withVelocityY(-joystick.getLeftX() * MaxSpeed) // Drive left with negative X (left)
                    .withRotationalRate(-joystick.getRightX() * MaxAngularRate) // Drive counterclockwise with negative X (left)
            )
        );

        // Idle while the robot is disabled. This ensures the configured
        // neutral mode is applied to the drive motors while disabled.
        final var idle = new SwerveRequest.Idle();
        RobotModeTriggers.disabled().whileTrue(
            drivetrain.applyRequest(() -> idle).ignoringDisable(true)
        );

        // joystick.a().whileTrue(drivetrain.applyRequest(() -> brake));
        // joystick.b().whileTrue(drivetrain.applyRequest(() ->
        //     point.withModuleDirection(new Rotation2d(-joystick.getLeftY(), -joystick.getLeftX()))
        // ));

        // Run SysId routines when holding back/start and X/Y.
        // Note that each routine should be run exactly once in a single log.

        joystick.back().and(joystick.y()).whileTrue(drivetrain.sysIdDynamic(Direction.kForward));
        joystick.back().and(joystick.x()).whileTrue(drivetrain.sysIdDynamic(Direction.kReverse));
        joystick.start().and(joystick.y()).whileTrue(drivetrain.sysIdQuasistatic(Direction.kForward));
        joystick.start().and(joystick.x()).whileTrue(drivetrain.sysIdQuasistatic(Direction.kReverse));

        // Reset the field-centric heading on left bumper press.
        joystick.leftBumper().onTrue(drivetrain.runOnce(drivetrain::seedFieldCentric));

        joystick.rightTrigger().whileTrue(new InstantCommand(() -> elevator.setElevatorVoltage(1)));
        joystick.rightTrigger().whileFalse(new InstantCommand(() -> elevator.stopElevator()));
        joystick.leftTrigger().whileTrue(new InstantCommand(() -> elevator.setElevatorVoltage(-1)));
        joystick.leftTrigger().whileFalse(new InstantCommand(() -> elevator.stopElevator()));

        joystick.povUp().onTrue(Commands.runOnce(() -> elevator.nudgeElevator(1), elevator));
        joystick.povDown().onTrue(Commands.runOnce(() -> elevator.nudgeElevator(-1), elevator));

        joystick.a().onTrue(new InstantCommand(() -> elevator.setElevatorPosition(25)));
        joystick.b().onTrue(new InstantCommand(() -> elevator.setElevatorPosition(3)));

        operator.back().onTrue(Commands.runOnce(elevator::zeroElevator, elevator).ignoringDisable(true));
        operator.start().onTrue(Commands.runOnce(SignalLogger::stop).ignoringDisable(true));

        drivetrain.registerTelemetry(logger::telemeterize);

    }

    /**
     * Everything for autonomous: elevator actions, the autos, their event markers,
     * and the Auto Chooser.
     *
     * Paths live in src/main/deploy/choreo. A path's name in code is its file name
     * without ".traj" ("Lpath", "Lpath2"). A marker's name in code is the marker's
     * name in Choreo ("Marker", "Marker2"), exact and case-sensitive. The command
     * typed inside a marker in Choreo (elevator_up, elevator_init) is ignored by
     * ChoreoLib; only PathPlanner reads it.
     */
    private void configureAutos() {
        /* ------------------------------------------------------------------
         * 1. Elevator actions used by the autos
         *    Each one builds a NEW command every time it is called.
         *    None of them may require the drivetrain (that would stop the path).
         * ------------------------------------------------------------------ */
        final double ELEVATOR_LOW = 3.0;   // motor rotations, same as driver B button
        final double ELEVATOR_HIGH = 25.0; // motor rotations, same as driver A button

        // Move the elevator and finish when it arrives (max 2 s, so the auto never gets stuck)
        DoubleFunction<Command> elevatorTo = position ->
            Commands.runOnce(() -> elevator.setElevatorPosition(position), elevator)
                .andThen(Commands.waitUntil(elevator::isAtTarget))
                .withTimeout(2.0);

        // Start moving the elevator and finish immediately (for markers, while driving)
        DoubleFunction<Command> elevatorStartMovingTo = position ->
            Commands.runOnce(() -> elevator.setElevatorPosition(position), elevator);

        // Score while standing still: up (wait until there), score, down (wait until there).
        // The "score" step is a placeholder wait until a scoring mechanism exists.
        Supplier<Command> scoreSequence = () -> Commands.sequence(
            elevatorTo.apply(ELEVATOR_HIGH),
            Commands.print("[Auto] score (placeholder)"),
            Commands.waitSeconds(0.5),
            elevatorTo.apply(ELEVATOR_LOW)
        );

        /*
         * Optional: GLOBAL marker bindings (like PathPlanner named commands).
         * A bind runs for EVERY path with a marker of that name, in every auto.
         * Do not also use atTime("same name") below, or the command runs twice.
         *
         * autoFactory.bind("Marker", elevatorStartMovingTo.apply(ELEVATOR_HIGH));
         * autoFactory.bind("Marker2", elevatorStartMovingTo.apply(ELEVATOR_LOW));
         */

        /* ------------------------------------------------------------------
         * 2. The autos. Each addRoutine(...) is one entry in the Auto Chooser.
         *    The code inside { } runs when that auto is selected.
         * ------------------------------------------------------------------ */

        // Auto 1: Lpath only (2 m straight). No elevator, no markers. Test this first.
        autoChooser.addRoutine("1 - Lpath only", () -> {
            AutoRoutine routine = autoFactory.newRoutine("Lpath only");
            AutoTrajectory lpath = routine.trajectory("Lpath");

            // When auto starts: set the robot's pose to the path start, then drive it
            routine.active().onTrue(lpath.resetOdometry().andThen(lpath.cmd()));
            return routine;
        });

        // Auto 2: Lpath, then Lpath2 (same as PathPlanner's LPath_auto). No elevator.
        autoChooser.addRoutine("2 - LPath_auto (Lpath + Lpath2)", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(lpath.resetOdometry().andThen(lpath.cmd()));
            lpath.done().onTrue(lpath2.cmd()); // when Lpath finishes, drive Lpath2
            return routine;
        });

        // Auto 3: Lpath + Lpath2 with event markers: the elevator moves while driving.
        autoChooser.addRoutine("3 - LPath_auto with markers", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto with markers");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(lpath.resetOdometry().andThen(lpath.cmd()));
            lpath.done().onTrue(lpath2.cmd());

            // Marker name in Choreo  ->  what to do
            lpath.atTime("Marker").onTrue(elevatorStartMovingTo.apply(ELEVATOR_HIGH));  // Lpath,  0.5 s
            lpath2.atTime("Marker2").onTrue(elevatorStartMovingTo.apply(ELEVATOR_LOW)); // Lpath2, 0.5 s
            return routine;
        });

        // Auto 4: a plain step-by-step sequence (like PathPlanner auto blocks):
        // drive Lpath -> stop and score -> drive Lpath2 -> make sure the elevator is down.
        autoChooser.addRoutine("4 - LPath_auto with score sequence", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto with score sequence");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(Commands.sequence(
                lpath.resetOdometry(),
                lpath.cmd(),
                scoreSequence.get(),
                lpath2.cmd(),
                elevatorTo.apply(ELEVATOR_LOW)
            ));
            return routine;
        });

        // Auto 5: TIME-based actions instead of markers.
        //   Lpath is 1.67 s long, Lpath2 is 2.0 s long. A time past the end never fires.
        autoChooser.addRoutine("5 - LPath_auto with timers", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto with timers");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            // Wait 1 s after auto starts (robot stays still), then drive Lpath
            routine.active().onTrue(Commands.sequence(
                lpath.resetOdometry(),
                Commands.waitSeconds(1.0),
                lpath.cmd()
            ));

            // 1.0 s into Lpath: start raising the elevator (no marker needed)
            lpath.atTime(1.0).onTrue(elevatorStartMovingTo.apply(ELEVATOR_HIGH));

            // 1.5 s AFTER Lpath finishes (robot stopped at its end): drive Lpath2
            lpath.doneDelayed(1.5).onTrue(lpath2.cmd());

            // 0.5 s BEFORE Lpath2 ends: start lowering the elevator
            lpath2.atTimeBeforeEnd(0.5).onTrue(elevatorStartMovingTo.apply(ELEVATOR_LOW));

            return routine;
        });

        /* ------------------------------------------------------------------
         * 3. Show the chooser on the dashboard ("Nothing" is the default),
         *    and warm up Choreo so the first auto does not start late.
         * ------------------------------------------------------------------ */
        SmartDashboard.putData("Auto Chooser", autoChooser);
        CommandScheduler.getInstance().schedule(autoFactory.warmupCmd());
    }

    public Command getAutonomousCommand() {
        /* Run the routine selected from the auto chooser */
        return autoChooser.selectedCommand();
    }
}
