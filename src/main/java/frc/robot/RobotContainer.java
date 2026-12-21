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

    /* Choreo path following */
    private final AutoFactory autoFactory;
    private final AutoCommands autoCommands;
    private final AutoRoutines autoRoutines;
    private final AutoChooser autoChooser = new AutoChooser();

    public RobotContainer() {
        autoFactory = drivetrain.createAutoFactory();
        autoCommands = new AutoCommands(elevator);
        autoRoutines = new AutoRoutines(autoFactory, autoCommands);

        /*
         * Optional: GLOBAL event marker bindings (closest thing to PathPlanner's
         * NamedCommands.registerCommand). A bind applies to EVERY trajectory that
         * has a marker with that name, in every routine. Do not also use
         * atTime("same name") in a routine, or the command runs twice.
         * The routines in AutoRoutines use atTime(...) instead, so these stay off.
         *
         * autoFactory.bind("Marker", autoCommands.elevatorUp());
         * autoFactory.bind("Marker2", autoCommands.elevatorInit());
         */

        /* Autos shown in the "Auto Chooser" on the dashboard ("Nothing" is the default) */
        autoChooser.addRoutine("1 - Lpath only", autoRoutines::lpathOnly);
        autoChooser.addRoutine("2 - LPath_auto (Lpath + Lpath2)", autoRoutines::lpathAuto);
        autoChooser.addRoutine("3 - LPath_auto with markers", autoRoutines::lpathAutoWithMarkers);
        autoChooser.addRoutine("4 - LPath_auto with score sequence", autoRoutines::lpathAutoWithSequence);
        SmartDashboard.putData("Auto Chooser", autoChooser);

        configureBindings();

        // Warmup Choreo to avoid Java pauses
        CommandScheduler.getInstance().schedule(autoFactory.warmupCmd());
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

    public Command getAutonomousCommand() {
        /* Run the routine selected from the auto chooser */
        return autoChooser.selectedCommand();
    }
}
