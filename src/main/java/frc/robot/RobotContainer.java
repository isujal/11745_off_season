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

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import edu.wpi.first.math.geometry.Rotation2d;
import edu.wpi.first.wpilibj.Filesystem;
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
    private double MaxAngularRate =  RotationsPerSecond.of(0.75).in(RadiansPerSecond); // 3/4 of a rotation per second max angular velocity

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

   
    private void registerMarkerCommands() {

        autoFactory.bind("Marker",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_HIGH), elevator));

        
        autoFactory.bind("Marker2",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_LOW), elevator));

        // Example of an extra delay in code: 0.3 s after the marker, then raise
        // autoFactory.bind("Marker",
        //     new WaitCommand(0.3).andThen(
        //         new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_HIGH), elevator)));

    }


    private void configureAutos() {

        // Every .traj file in deploy/choreo appears in the chooser as "Path: <name>",
        // with no code. Its markers run on their own (registerMarkerCommands()).
        addEveryPathAsAuto();

        // Several paths in a row: one line. Markers in each path still run on their own.
        autoChooser.addRoutine("Lpath + Lpath2", () -> pathAuto("Lpath + Lpath2", "Lpath", "Lpath2"));

        // Custom auto with extra steps between the paths (waits, scoring...)
        autoChooser.addRoutine("LPath", () -> {
            AutoRoutine routine = autoFactory.newRoutine("LPath_auto");
            AutoTrajectory lpath = routine.trajectory("Lpath");
            AutoTrajectory lpath2 = routine.trajectory("Lpath2");

            routine.active().onTrue(Commands.sequence(
                lpath.resetOdometry(),
                lpath.cmd(),
                new WaitUntilCommand(elevator::isAtTarget).withTimeout(2.0), // elevator up?
                new InstantCommand(() -> System.out.println("[Auto] score (placeholder)")),
                new WaitCommand(2),                                      
                lpath2.cmd(),
                new WaitUntilCommand(elevator::isAtTarget).withTimeout(2.0) // elevator down?
            ));
            return routine;
        });

        
        SmartDashboard.putData("Auto Chooser", autoChooser);
        CommandScheduler.getInstance().schedule(autoFactory.warmupCmd());
    }

    /**
     * Builds an auto that drives the given Choreo paths one after another,
     * starting from the first path's start pose. Markers fire by themselves,
     * because autoFactory.bind() applies to every path this factory loads.
     */
    private AutoRoutine pathAuto(String autoName, String... pathNames) {
        AutoRoutine routine = autoFactory.newRoutine(autoName);
        List<Command> steps = new ArrayList<>();
        for (int i = 0; i < pathNames.length; i++) {
            AutoTrajectory path = routine.trajectory(pathNames[i]);
            if (i == 0) {
                steps.add(path.resetOdometry()); // robot pose = start of the first path
            }
            steps.add(path.cmd());
        }
        routine.active().onTrue(Commands.sequence(steps.toArray(new Command[0])));
        return routine;
    }

    /** Adds one chooser entry, "Path: <name>", for each .traj file in deploy/choreo. */
    private void addEveryPathAsAuto() {
        File[] files = new File(Filesystem.getDeployDirectory(), "choreo")
            .listFiles((dir, fileName) -> fileName.endsWith(".traj"));
        if (files == null) {
            return; // no choreo folder deployed
        }
        Arrays.sort(files);
        for (File file : files) {
            String name = file.getName().replace(".traj", "");
            autoChooser.addRoutine("Path: " + name, () -> pathAuto(name, name));
        }
    }

    public Command getAutonomousCommand() {
        return autoChooser.selectedCommand();
    }
}
