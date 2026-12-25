"""Diagrams for the playbook, drawn as inline SVG. Use one in a chapter with a line: !FIG:name"""
import math

INK, MUTED, GRID = "#1f2933", "#5f6c7b", "#dde3ea"
BLUE, RED, GREEN, AMBER = "#1557b0", "#c62828", "#2e7d32", "#b26a00"


def _svg(w, h, body, caption):
    return (f'<figure><svg viewBox="0 0 {w} {h}" font-family="Inter, sans-serif">'
            '<defs>' + "".join(
                f'<marker id="a{i}" markerWidth="9" markerHeight="9" refX="7" refY="3" orient="auto">'
                f'<path d="M0,0 L7,3 L0,6 z" fill="{c}"/></marker>'
                for i, c in enumerate((INK, BLUE, RED, GREEN)))
            + f'</defs>{body}</svg><figcaption>{caption}</figcaption></figure>')


def _t(x, y, s, size=12, color=INK, anchor="start", weight=400):
    return (f'<text x="{x}" y="{y}" font-size="{size}" fill="{color}" text-anchor="{anchor}" '
            f'font-weight="{weight}">{s}</text>')


def _arrow(x1, y1, x2, y2, i=0, width=2):
    c = (INK, BLUE, RED, GREEN)[i]
    return (f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{c}" stroke-width="{width}" '
            f'marker-end="url(#a{i})"/>')


def frames():
    b = []
    # field, blue origin
    b.append(f'<rect x="20" y="34" width="330" height="160" fill="#f7f9fb" stroke="{INK}"/>')
    b.append(f'<rect x="20" y="34" width="6" height="160" fill="{BLUE}"/><rect x="344" y="34" width="6" height="160" fill="{RED}"/>')
    b.append(_t(20, 22, "Field, blue origin (2023 to 2026)", 13, weight=600))
    b.append(_arrow(26, 194, 96, 194, 1, 3) + _arrow(26, 194, 26, 124, 1, 3))
    b.append(_t(100, 190, "+X", 12, BLUE, weight=600) + _t(32, 122, "+Y", 12, BLUE, weight=600))
    b.append(_t(32, 212, "(0, 0)", 11, MUTED) + _t(338, 50, "red wall", 11, RED, "end"))
    # robot on the field
    b.append('<g transform="translate(212,112) rotate(-30)">'
             f'<rect x="-24" y="-20" width="48" height="40" rx="4" fill="#e3ecf8" stroke="{INK}"/></g>')
    b.append(_arrow(212, 112, 256, 87) + f'<line x1="212" y1="112" x2="272" y2="112" stroke="{MUTED}" stroke-dasharray="4 3"/>')
    b.append(f'<path d="M252,112 A40,40 0 0 0 246,92" fill="none" stroke="{GREEN}" stroke-width="2"/>')
    b.append(_t(262, 106, "heading +30°", 11, GREEN))
    # robot frame
    b.append(_t(400, 22, "Robot frame, seen from above", 13, weight=600))
    b.append(f'<rect x="440" y="90" width="100" height="84" rx="6" fill="#e3ecf8" stroke="{INK}"/>')
    b.append(_t(490, 192, "top of the picture = front of the robot", 10, MUTED, "middle"))
    b.append(_arrow(490, 132, 490, 50, 1, 3) + _arrow(490, 132, 412, 132, 1, 3) + _arrow(490, 132, 568, 132, 2, 3))
    b.append(_t(498, 58, "+X forward", 12, BLUE, weight=600))
    b.append(_t(432, 116, "+Y left", 12, BLUE, "end", 600) + _t(432, 152, "WPILib,", 10, MUTED, "end") + _t(432, 165, "PhotonVision", 10, MUTED, "end"))
    b.append(_t(548, 116, "+Y right", 12, RED, weight=600) + _t(548, 152, "Limelight only", 10, MUTED))
    return _svg(690, 220, "".join(b), "Left: field coordinates with a robot at heading +30° (counter-clockwise). "
                "Right: the side axis is the one place where Limelight differs.")


def _response(kp, kd, kv_scale, ks_missing=0.0, tau=0.02, n=300, dt=0.005):
    """Simulated position mechanism following a trapezoid profile (volts model: V = kV*v + kA*a)."""
    kv, ka, vmax, amax, goal = 4.4, 0.35, 1.4, 5.0, 1.0
    x = v = r = rv = u_f = 0.0
    xs, rs = [], []
    for _ in range(n):
        stop = rv * rv / (2 * amax)
        if goal - r > stop + 1e-4:
            rv = min(vmax, rv + amax * dt)
        else:
            rv = max(0.0, rv - amax * dt)
        r = min(goal, r + rv * dt)
        u = kp * (r - x) + kd * (rv - v) + kv_scale * kv * rv
        u_f += (u - u_f) * dt / tau
        drive = u_f - math.copysign(min(abs(u_f), ks_missing), u_f)
        v += (max(-12, min(12, drive)) - kv * v) / ka * dt
        x += v * dt
        xs.append(x)
        rs.append(r)
    return xs, rs


def responses():
    panels = [("Good", _response(45, 1.0, 1.0), "sits on the reference", GREEN),
              ("kV too low", _response(6, 0, 0.55), "late for the whole move", RED),
              ("kP too high", _response(420, 0, 1.0, tau=0.035), "rings around the target", RED),
              ("kS or kG wrong", _response(9, 0, 0.95, ks_missing=1.1), "stops short and stays there", RED)]
    b = []
    pw, ph = 158, 120
    for i, (title, (xs, rs), note, color) in enumerate(panels):
        x0, y0 = 8 + i * (pw + 14), 30
        b.append(_t(x0, 18, title, 13, weight=600))
        b.append(f'<rect x="{x0}" y="{y0}" width="{pw}" height="{ph}" fill="#fbfcfd" stroke="{GRID}"/>')
        sx, sy = pw / len(xs), ph * 0.72

        def path(data):
            pts = " ".join(f"{x0 + k * sx:.1f},{y0 + ph - 8 - max(-0.05, min(1.4, d)) * sy:.1f}" for k, d in enumerate(data))
            return pts
        b.append(f'<polyline points="{path(rs)}" fill="none" stroke="{MUTED}" stroke-width="1.6" stroke-dasharray="5 3"/>')
        b.append(f'<polyline points="{path(xs)}" fill="none" stroke="{color}" stroke-width="2.4"/>')
        b.append(_t(x0, y0 + ph + 16, note, 11, MUTED))
    return _svg(690, 176, "".join(b), "Shapes to recognise (simulated). Dashed: profile reference. Solid: actual position.")


def posepipe():
    b = []

    def box(x, y, w, h, title, lines, fill, stroke):
        s = f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="7" fill="{fill}" stroke="{stroke}" stroke-width="1.4"/>'
        s += _t(x + 10, y + 20, title, 12.5, weight=600)
        for k, line in enumerate(lines):
            s += _t(x + 10, y + 37 + 15 * k, line, 11, MUTED)
        return s
    b.append(box(8, 12, 168, 70, "Wheels + gyro", ["250 times a second", "smooth, but drifts"], "#e3ecf8", BLUE))
    b.append(box(8, 122, 168, 86, "Camera frame", ["30 to 60 times a second", "30 to 60 ms old", "noisy, never drifts"], "#fdf1e0", AMBER))
    b.append(box(214, 122, 176, 86, "Filter: reject", ["too far, ambiguous, spinning,", "off the field, off the floor", "(section 55.1)"], "#fdeaea", RED))
    b.append(box(428, 122, 120, 86, "Trust", ["std dev grows", "with distance²,", "falls with tags"], "#fdf1e0", AMBER))
    b.append(box(428, 12, 120, 70, "One pose", ["corrected at the", "photo's own time"], "#e6f3e7", GREEN))
    b.append(box(586, 12, 96, 70, "Used by", ["aim, align,", "shoot, autos"], "#f3f5f8", MUTED))
    b.append(_arrow(176, 47, 424, 47, 1) + _arrow(176, 165, 210, 165) + _arrow(390, 165, 424, 165))
    b.append(_arrow(488, 122, 488, 88, 3) + _arrow(548, 47, 582, 47, 3))
    b.append(_t(300, 40, "moves the pose", 11, BLUE, "middle") + _t(496, 108, "pose, timestamp, std devs", 11, GREEN))
    return _svg(690, 220, "".join(b), "How a tag sighting becomes a correction. A frame that fails the filter is thrown away completely.")


FIGURES = {"frames": frames, "responses": responses, "posepipe": posepipe}
