# Team 11745 robot code: notes for Claude sessions

- Read `docs/FRC_Software_Playbook.pdf` before writing robot code. It is the team's architecture and patterns guide
  (subsystems with command factories, Superstructure, Triggers, teleop bindings, autos, homing, tuning dashboards).
- Whenever you add something reusable to the code, update the playbook (source: `docs/playbook/make_playbook.py`,
  see `docs/playbook/README.md`): add the pattern/lessons, a row in Appendix C and the change log. Push the updated
  PDF and generator to **main** only.
- Stack: WPILib 2026 (Java 17), Phoenix 6, CTRE swerve, PathPlannerLib, ChoreoLib. Build with `./gradlew build`.
- Do not change PathPlanner/Choreo path or auto files unless asked.
