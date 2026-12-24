// Copyright (c) FIRST and other WPILib contributors.
// Open Source Software; you can modify and/or share it under the terms of
// the WPILib BSD license file in the root directory of this project.

package frc.robot;

import static edu.wpi.first.units.Units.*;

import com.ctre.phoenix6.SignalLogger;
import com.ctre.phoenix6.swerve.SwerveModule.DriveRequestType;
import com.ctre.phoenix6.swerve.SwerveRequest;

import com.pathplanner.lib.auto.AutoBuilder;
import com.pathplanner.lib.auto.NamedCommands;
import com.pathplanner.lib.commands.FollowPathCommand;

import edu.wpi.first.wpilibj.DriverStation;
import edu.wpi.first.wpilibj.smartdashboard.SendableChooser;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.CommandScheduler;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.InstantCommand;
import edu.wpi.first.wpilibj2.command.button.CommandXboxController;
import edu.wpi.first.wpilibj2.command.button.RobotModeTriggers;
import edu.wpi.first.wpilibj2.command.button.Trigger;
import edu.wpi.first.wpilibj2.command.sysid.SysIdRoutine.Direction;
import frc.robot.commands.up;
import frc.robot.generated.TunerConstants;
import frc.robot.subsystems.Arm;
import frc.robot.subsystems.CommandSwerveDrivetrain;
import frc.robot.subsystems.Elevator;
import frc.robot.tuning.ArmTuning;
import frc.robot.tuning.ElevatorTuning;

public class RobotContainer {
    public double speed = 0.2;
    private double MaxSpeed = speed * 1.0 * TunerConstants.kSpeedAt12Volts.in(MetersPerSecond); // kSpeedAt12Volts desired top speed
    private double MaxAngularRate = 0.5 * RotationsPerSecond.of(0.75).in(RadiansPerSecond); // 3/4 of a rotation per second max angular velocity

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
    private final Arm arm = new Arm();
    /*
     * Elevator tuning dashboard (Elastic tab "Elevator Tuning"): live gains and test buttons.
     * Set to false for competition so nobody can change gains from the dashboard.
     */
    private static final boolean ELEVATOR_TUNING_MODE = true;

    /* Arm tuning dashboard (Elastic tabs "Arm Tuning", "Arm Tests", "Arm Graphs"). False for competition. */
    private static final boolean ARM_TUNING_MODE = true;

    /* Elevator heights used in auto, in motor rotations (same as driver A and B buttons) */
    private static final double ELEVATOR_LOW = 3.0;
    private static final double ELEVATOR_HIGH = 25.0;

    /* Auto picker on the dashboard: lists every PathPlanner auto in deploy/pathplanner/autos */
    private final SendableChooser<Command> autoChooser;

    public RobotContainer() {
        configureBindings();
        if (ELEVATOR_TUNING_MODE) {
            new ElevatorTuning(elevator);
        }
        if (ARM_TUNING_MODE) {
            new ArmTuning(arm);
        }
        registerNamedCommands(); // must come before the auto chooser is built
        autoChooser = buildAutoChooser();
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

        joystick.y().onTrue(new InstantCommand(() -> arm.setArmPosition(188)));
        joystick.x().onTrue(new InstantCommand(() -> arm.setArmPosition(10.5)));  
        joystick.rightBumper().toggleOnTrue(new up(elevator, arm));

        // joystick.y().whileTrue(new InstantCommand(() -> arm.setArmVoltage(1)));
        // joystick.y().whileFalse(new InstantCommand(() -> arm.stopArm()));
        // joystick.x().whileTrue(new InstantCommand(() -> arm.setArmVoltage(-1)));
        // joystick.x().whileFalse(new InstantCommand(() -> arm.stopArm()));

        operator.back().onTrue(Commands.runOnce(elevator::zeroElevator, elevator).ignoringDisable(true));
        operator.start().onTrue(Commands.runOnce(SignalLogger::stop).ignoringDisable(true));

        // Arm homing: automatically on the first enable (any mode; autos here don't use the arm),
        // retried on the next enable if it failed. Operator A re-homes any time.
        new Trigger(DriverStation::isEnabled).and(() -> !arm.isHomed()).onTrue(arm.home());
        operator.a().onTrue(arm.home());

        drivetrain.registerTelemetry(logger::telemeterize);

    }

    /**
     * Every command an auto can use, by name.
     *  - In a Choreo marker: set the marker's command to "named" with this name.
     *    It runs while the path keeps driving, and stops when the path ends.
     *  - In a PathPlanner auto: add a Named Command block with this name.
     *    The auto waits for it to finish before the next block.
     * Names must match exactly (case-sensitive).
     */
    private void registerNamedCommands() {
        // Used by markers in Lpath / Lpath2 (start the move, finish immediately)
        NamedCommands.registerCommand("elevator_up",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_HIGH), elevator));
        NamedCommands.registerCommand("elevator_init",
            new InstantCommand(() -> elevator.setElevatorPosition(ELEVATOR_LOW), elevator));
    }

    private SendableChooser<Command> buildAutoChooser() {
        SendableChooser<Command> chooser;
        if (AutoBuilder.isConfigured()) {
            chooser = AutoBuilder.buildAutoChooser(); // default: no auto
            CommandScheduler.getInstance().schedule(FollowPathCommand.warmupCommand());
        } else {
            DriverStation.reportError("No autos: PathPlanner is not configured (see the drivetrain error)", false);
            chooser = new SendableChooser<>();
            chooser.setDefaultOption("None", Commands.none());
        }
        SmartDashboard.putData("Auto Chooser", chooser);
        return chooser;
    }

    public Command getAutonomousCommand() {
        /* Run the auto selected on the dashboard */
        return autoChooser.getSelected();
    }
}
