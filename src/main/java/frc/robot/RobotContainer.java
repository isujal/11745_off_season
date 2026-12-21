// Copyright (c) FIRST and other WPILib contributors.
// Open Source Software; you can modify and/or share it under the terms of
// the WPILib BSD license file in the root directory of this project.

package frc.robot;

import static edu.wpi.first.units.Units.*;

import com.ctre.phoenix6.SignalLogger;
import com.ctre.phoenix6.swerve.SwerveModule.DriveRequestType;
import com.ctre.phoenix6.swerve.SwerveRequest;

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
import edu.wpi.first.wpilibj2.command.WaitCommand;
import edu.wpi.first.wpilibj2.command.WaitUntilCommand;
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

    /* Elevator heights used in auto, in motor rotations (same as driver A and B buttons) */
    private static final double ELEVATOR_LOW = 3.0;
    private static final double ELEVATOR_HIGH = 25.0;

    public RobotContainer() {
        configureBindings();
        registerMarkerCommands(); // must come before configureAutos()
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
     * Event marker commands: ChoreoLib's version of PathPlanner's
     * NamedCommands.registerCommand.
     *
     * autoFactory.bind("name", command) runs the command when the robot reaches a
     * marker with that NAME in Choreo, in EVERY auto that drives that path.
     *  - The name must match the marker's name in Choreo exactly (case-sensitive).
     *    The command typed inside the marker in Choreo is ignored by ChoreoLib.
     *  - WHEN it runs is set in Choreo, not here: the marker's waypoint plus its
     *    offset. "Marker" = Lpath's first waypoint + 0.5 s.
     *  - To add an extra delay in code, put a WaitCommand before the action.
     *  - Never bind a command that requires the drivetrain (it would stop the path).
     */
    private void registerMarkerCommands() {
        // "Marker" in Lpath (first waypoint + 0.5 s): raise the elevator while driving
        autoFactory.bind("Marker",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_HIGH), elevator));

        // "Marker2" in Lpath2 (first waypoint + 0.5 s): lower the elevator while driving
        autoFactory.bind("Marker2",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_LOW), elevator));

        // Example of an extra delay in code: 0.3 s after the marker, then raise
        // autoFactory.bind("Marker",
        //     new WaitCommand(0.3).andThen(
        //         new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_HIGH), elevator)));
    }

    /**
     * The autos and the Auto Chooser.
     *
     * Paths live in src/main/deploy/choreo. A path's name in code is its file name
     * without ".traj" ("Lpath", "Lpath2"). The markers bound above run in every
     * auto below that drives their path.
     */
    private void configureAutos() {
        // Each addRoutine(...) is one entry in the Auto Chooser.
        // The code inside { } runs when that auto is selected.

        // Auto 1: Lpath only (2 m straight). "Marker" raises the elevator at 0.5 s.
        autoChooser.addRoutine("1 - Lpath", () -> {
            AutoRoutine routine = autoFactory.newRoutine("Lpath");
            AutoTrajectory lpath = routine.trajectory("Lpath");

            // When auto starts: set the robot's pose to the path start, then drive it
            routine.active().onTrue(lpath.resetOdometry().andThen(lpath.cmd()));
            return routine;
        });

        // Auto 2: Lpath, then Lpath2 (same as PathPlanner's LPath_auto).
        // "Marker" raises the elevator in Lpath, "Marker2" lowers it in Lpath2.
        autoChooser.addRoutine("2 - LPath_auto (Lpath + Lpath2)", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(lpath.resetOdometry().andThen(lpath.cmd()));
            lpath.done().onTrue(lpath2.cmd()); // when Lpath finishes, drive Lpath2
            return routine;
        });

        // Auto 3: step by step (like PathPlanner auto blocks):
        // Lpath ("Marker" raises the elevator on the way) -> stop, wait until the
        // elevator is up, score -> Lpath2 ("Marker2" lowers it) -> wait until it is down.
        autoChooser.addRoutine("3 - LPath_auto with score sequence", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto with score sequence");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(Commands.sequence(
                lpath.resetOdometry(),
                lpath.cmd(),
                new WaitUntilCommand(elevator::isAtTarget).withTimeout(2.0), // elevator up?
                new InstantCommand(() -> System.out.println("[Auto] score (placeholder)")),
                new WaitCommand(0.5),                                       // scoring time
                lpath2.cmd(),
                new WaitUntilCommand(elevator::isAtTarget).withTimeout(2.0) // elevator down?
            ));
            return routine;
        });

        // Auto 4: TIME-based actions (Lpath is 1.67 s long, Lpath2 is 2.0 s long;
        // a time past the end never fires). Markers still run as above.
        autoChooser.addRoutine("4 - LPath_auto with timers", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto with timers");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            // Wait 1 s after auto starts (robot stays still), then drive Lpath
            routine.active().onTrue(Commands.sequence(
                lpath.resetOdometry(),
                new WaitCommand(1.0),
                lpath.cmd()
            ));

            // 1.2 s into Lpath: an action at a set time, without a marker
            lpath.atTime(1.2).onTrue(
                new InstantCommand(() -> System.out.println("[Auto] 1.2 s into Lpath")));

            // 1.5 s AFTER Lpath finishes (robot stopped at its end): drive Lpath2
            lpath.doneDelayed(1.5).onTrue(lpath2.cmd());

            // 0.5 s BEFORE Lpath2 ends
            lpath2.atTimeBeforeEnd(0.5).onTrue(
                new InstantCommand(() -> System.out.println("[Auto] 0.5 s before the end of Lpath2")));
            return routine;
        });

        // Show the chooser on the dashboard ("Nothing" is the default)
        SmartDashboard.putData("Auto Chooser", autoChooser);

        // Warm up Choreo so the first auto does not start late
        CommandScheduler.getInstance().schedule(autoFactory.warmupCmd());
    }

    public Command getAutonomousCommand() {
        /* Run the routine selected from the auto chooser */
        return autoChooser.selectedCommand();
    }
}
