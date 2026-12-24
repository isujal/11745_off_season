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
import edu.wpi.first.wpilibj.GenericHID.RumbleType;
import edu.wpi.first.wpilibj.smartdashboard.SendableChooser;
import edu.wpi.first.wpilibj.smartdashboard.SmartDashboard;
import edu.wpi.first.wpilibj2.command.Command;
import edu.wpi.first.wpilibj2.command.CommandScheduler;
import edu.wpi.first.wpilibj2.command.Commands;
import edu.wpi.first.wpilibj2.command.button.CommandXboxController;
import edu.wpi.first.wpilibj2.command.button.RobotModeTriggers;
import edu.wpi.first.wpilibj2.command.button.Trigger;
import edu.wpi.first.wpilibj2.command.sysid.SysIdRoutine.Direction;
import frc.robot.Superstructure.Setpoint;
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
    /* Second controller (port 1): zeroing, logging and drivetrain SysId */
    private final CommandXboxController operator = new CommandXboxController(1);

    public final CommandSwerveDrivetrain drivetrain = TunerConstants.createDrivetrain();
    
    private final Elevator elevator = new Elevator();
    private final Arm arm = new Arm();
    /* Elevator + arm together: all poses and safe move order live here */
    private final Superstructure superstructure = new Superstructure(elevator, arm);
    /*
     * Elevator tuning dashboard (Elastic tab "Elevator Tuning"): live gains and test buttons.
     * Set to false for competition so nobody can change gains from the dashboard.
     */
    private static final boolean ELEVATOR_TUNING_MODE = true;

    /* Arm tuning dashboard (Elastic tabs "Arm Tuning", "Arm Tests", "Arm Graphs"). False for competition. */
    private static final boolean ARM_TUNING_MODE = true;

    /* Longest an auto waits for a superstructure move before giving up and carrying on */
    private static final double AUTO_MOVE_TIMEOUT = 3.0;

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
        /* ---------------- Driving (works during every mechanism move: those never require the drivetrain) ---------------- */
        // X is forward and Y is left (WPILib convention). Speed is scaled down while the elevator is up.
        drivetrain.setDefaultCommand(
            drivetrain.applyRequest(() -> {
                double scale = superstructure.driveSpeedScale();
                return drive.withVelocityX(-joystick.getLeftY() * MaxSpeed * scale)
                    .withVelocityY(-joystick.getLeftX() * MaxSpeed * scale)
                    .withRotationalRate(-joystick.getRightX() * MaxAngularRate);
            })
        );

        // Idle while disabled so the configured neutral mode is applied to the drive motors.
        final var idle = new SwerveRequest.Idle();
        RobotModeTriggers.disabled().whileTrue(
            drivetrain.applyRequest(() -> idle).ignoringDisable(true)
        );

        // Reset the field-centric heading.
        joystick.leftBumper().onTrue(drivetrain.runOnce(drivetrain::seedFieldCentric));

        /* ---------------- Superstructure poses (safe order: see Superstructure.goTo) ---------------- */
        // Two buttons: always clear what will happen, never gets out of sync.
        joystick.y().onTrue(superstructure.score());
        joystick.a().onTrue(superstructure.stow());
        // Or hold right bumper to score, release to stow.
        joystick.rightBumper()
            .onTrue(superstructure.score())
            .onFalse(superstructure.stow());

        /* ---------------- Small manual corrections ---------------- */
        // Elevator: triggers drive it with voltage while held, then it holds where you let go.
        joystick.rightTrigger().whileTrue(elevator.manualVoltage(1.0));
        joystick.leftTrigger().whileTrue(elevator.manualVoltage(-1.0));
        // D-pad up/down nudges the elevator target, left/right nudges the arm target.
        joystick.povUp().onTrue(elevator.nudge(1.0));
        joystick.povDown().onTrue(elevator.nudge(-1.0));
        joystick.povRight().onTrue(arm.nudge(2.0));
        joystick.povLeft().onTrue(arm.nudge(-2.0));

        /* ---------------- Driver feedback ---------------- */
        // Short rumble when the superstructure reaches its pose (teleop only).
        new Trigger(superstructure::atTarget).debounce(0.1)
            .and(RobotModeTriggers.teleop())
            .onTrue(Commands.startEnd(
                    () -> joystick.getHID().setRumble(RumbleType.kBothRumble, 0.5),
                    () -> joystick.getHID().setRumble(RumbleType.kBothRumble, 0.0))
                .withTimeout(0.3)
                .withName("Arrived rumble"));

        /* ---------------- Operator / pit controller (port 1) ---------------- */
        operator.back().onTrue(Commands.runOnce(elevator::zeroElevator, elevator).ignoringDisable(true));
        operator.start().onTrue(Commands.runOnce(SignalLogger::stop).ignoringDisable(true));

        // Arm homing: automatically on the first teleop/test enable (retried next enable if it failed).
        // Autos home first in getAutonomousCommand(). Operator A re-homes any time.
        // While homing (about 1 s) nothing can interrupt it, so score/stow presses are ignored.
        RobotModeTriggers.teleop().or(RobotModeTriggers.test())
            .and(() -> !arm.isHomed())
            .onTrue(arm.home());
        operator.a().onTrue(arm.home());

        // Drivetrain SysId (moved off the driver's Y/X, which now score/stow). Run each routine once per log.
        operator.leftBumper().and(operator.y()).whileTrue(drivetrain.sysIdDynamic(Direction.kForward));
        operator.leftBumper().and(operator.x()).whileTrue(drivetrain.sysIdDynamic(Direction.kReverse));
        operator.rightBumper().and(operator.y()).whileTrue(drivetrain.sysIdQuasistatic(Direction.kForward));
        operator.rightBumper().and(operator.x()).whileTrue(drivetrain.sysIdQuasistatic(Direction.kReverse));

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
        // Markers in Lpath / Lpath2: start the elevator move and finish immediately (the path keeps driving).
        // Safe on their own because the arm stays tucked.
        NamedCommands.registerCommand("elevator_up", elevator.setTarget(Setpoint.SCORE.elevatorRot));
        NamedCommands.registerCommand("elevator_init", elevator.setTarget(Setpoint.STOW.elevatorRot));

        // Full poses in the safe order. They finish when both mechanisms arrive (or after the timeout).
        //  - As a PathPlanner auto block: the auto waits for it.
        //  - As a marker: runs while driving; it is cancelled if the path ends first, so leave it time.
        NamedCommands.registerCommand("score", superstructure.score().withTimeout(AUTO_MOVE_TIMEOUT));
        NamedCommands.registerCommand("stow", superstructure.stow().withTimeout(AUTO_MOVE_TIMEOUT));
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
        /*
         * Home the arm first if needed (only after a code restart/power-up), then run the selected auto.
         * Both run as proxies so the auto keeps its own requirements and homing can't be cut off by it.
         */
        Command auto = autoChooser.getSelected();
        return Commands.sequence(arm.homeIfNeeded().asProxy(), auto.asProxy())
            .withName("Auto: " + auto.getName());
    }
}
