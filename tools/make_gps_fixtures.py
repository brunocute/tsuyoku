"""Generates the GPS replay fixtures (test resources) and matching GPX routes for the emulator.

Synthetic, deterministic (fixed seed): these are test inputs, never shown in the app. GPS error
is modelled as correlated noise (AR(1), about 4 m), like real receivers, plus Doppler speed with
its own small error. Run from the repo root:  python tools/make_gps_fixtures.py
"""
import math
import random
import os

R = 6_371_008.8
M_PER_DEG = R * math.pi / 180
LAT0, LON0 = 51.5000, -0.1000
KX = math.cos(math.radians(LAT0))
T0_WALL = 1_764_000_000_000  # an arbitrary fixed wall-clock start

OUT_CSV = "app/src/test/resources/gps"
OUT_GPX = "tools/gpx"


def to_latlon(x, y):
    return LAT0 + y / M_PER_DEG, LON0 + x / (KX * M_PER_DEG)


class Noise:
    """AR(1) position error per axis with stationary standard deviation sigma."""

    def __init__(self, rng, sigma=4.0, rho=0.9):
        self.rng, self.sigma, self.rho = rng, sigma, rho
        self.ex = rng.gauss(0, sigma)
        self.ey = rng.gauss(0, sigma)

    def step(self):
        w = self.sigma * math.sqrt(1 - self.rho ** 2)
        self.ex = self.rho * self.ex + self.rng.gauss(0, w)
        self.ey = self.rho * self.ey + self.rng.gauss(0, w)
        return self.ex, self.ey


def row(t, x, y, acc, speed=None, speed_acc=None, bearing=None):
    lat, lon = to_latlon(x, y)
    f = lambda v: "" if v is None else f"{v:.2f}"
    return f"{t},{T0_WALL + t},{lat:.7f},{lon:.7f},{acc:.2f},{f(speed)},{f(speed_acc)},{f(bearing)},,gps"


def doppler(rng, vx, vy):
    s = math.hypot(vx, vy)
    sm = max(0.0, s + rng.gauss(0, 0.15))
    b = (math.degrees(math.atan2(vx, vy)) + 360) % 360 if s > 0.3 else None
    return sm, rng.uniform(0.3, 0.6), (None if b is None else (b + rng.gauss(0, 4)) % 360)


def track(name, path, seed, expected_m, sigma=4.0, extra=None):
    """path: list of (t_ms, x, y, vx, vy) truth samples at 1 Hz; extra(rows, rng) may edit.
    expected_m: the true distance, written into the header for the replay report."""
    rng = random.Random(seed)
    noise = Noise(rng, sigma)
    rows, truth = [], []
    for (t, x, y, vx, vy) in path:
        ex, ey = noise.step()
        acc = max(3.0, rng.gauss(6.0, 1.5))
        s, sa, b = doppler(rng, vx, vy)
        rows.append(row(t, x + ex, y + ey, acc, s, sa, b))
        truth.append((t, x, y))
    if extra:
        rows = extra(rows, rng)
    os.makedirs(OUT_CSV, exist_ok=True)
    with open(f"{OUT_CSV}/{name}.csv", "w", newline="\n") as fh:
        fh.write("# tsuyoku raw gps log v1 (synthetic replay fixture: " + name + ")\n")
        fh.write(f"# expected_m={expected_m}\n")
        fh.write("elapsedMs,wallMs,lat,lon,accM,speedMps,speedAccMps,bearingDeg,altM,provider\n")
        fh.write("\n".join(rows) + "\n")
    os.makedirs(OUT_GPX, exist_ok=True)
    with open(f"{OUT_GPX}/{name}.gpx", "w", newline="\n") as fh:
        fh.write('<?xml version="1.0" encoding="UTF-8"?>\n<gpx version="1.1" creator="tsuyoku-fixtures">\n<trk><name>' + name + "</name><trkseg>\n")
        import datetime
        for (t, x, y) in truth:
            lat, lon = to_latlon(x, y)
            ts = datetime.datetime.fromtimestamp((T0_WALL + t) / 1000, datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
            fh.write(f'<trkpt lat="{lat:.7f}" lon="{lon:.7f}"><time>{ts}</time></trkpt>\n')
        fh.write("</trkseg></trk>\n</gpx>\n")


def straight():
    v = 3.2  # m/s, 1 km in about 312 s, heading north-east
    hx, hy = math.sin(math.radians(45)), math.cos(math.radians(45))
    n = int(1000 / v)
    return [(i * 1000, v * i * hx, v * i * hy, v * hx, v * hy) for i in range(n + 1)]


def loop():
    r, v = 80.0, 3.0  # two laps of an 80 m radius loop = 1005 m
    total = 2 * 2 * math.pi * r
    n = int(total / v)
    out = []
    for i in range(n + 1):
        a = v * i / r
        out.append((i * 1000, r * math.sin(a), r - r * math.cos(a), v * math.cos(a), v * math.sin(a)))
    return out


def standing():
    return [(i * 1000, 0.0, 0.0, 0.0, 0.0) for i in range(300)]


def standing_extra(rows, rng):
    # Three wild multipath fixes, 40-60 m off, claiming decent accuracy.
    out = list(rows)
    for k in (70, 150, 230):
        c = out[k].split(",")
        lat, lon = float(c[2]) + rng.uniform(40, 60) / M_PER_DEG, float(c[3])
        c[2], c[3], c[4] = f"{lat:.7f}", f"{lon:.7f}", "12.00"
        out[k] = ",".join(c)
    return out


def tunnel():
    # 400 m, then 60 s with no fixes while still running (180 m), then 400 m more. Total 980 m.
    v = 3.0
    out = []
    t = 0
    y = 0.0
    while y <= 980.0 + 1e-6:
        out.append((t, 0.0, y, 0.0, v))
        t += 1000
        y += v
    return out


def tunnel_extra(rows, rng):
    kept = []
    for r in rows:
        t = int(r.split(",")[0])
        if 133_000 < t < 193_000:
            continue  # inside the tunnel
        c = r.split(",")
        if 128_000 <= t <= 133_000 or 193_000 <= t <= 198_000:
            c[4] = f"{rng.uniform(15, 24):.2f}"  # weak signal at the portals
        kept.append(",".join(c))
    return kept


def bad_first():
    v = 3.0  # 600 m straight north after 5 stale fixes
    return [(i * 1000, 0.0, v * max(0, i - 5), 0.0, v if i >= 5 else 0.0) for i in range(206)]


def bad_first_extra(rows, rng):
    out = list(rows)
    for k in range(5):
        c = out[k].split(",")
        lat, lon = to_latlon(150.0, -60.0)  # a stale fix about 160 m away, claiming 20 m accuracy
        c[2], c[3], c[4], c[5], c[6], c[7] = f"{lat + rng.gauss(0, 1) / M_PER_DEG:.7f}", f"{lon:.7f}", "20.00", "", "", ""
        out[k] = ",".join(c)
    return out


def walk(v, dist, turn_at=None, stand_s=60):
    """Walk [dist] m at [v] m/s (turning 90 degrees right at [turn_at] m), then stand still."""
    out, t, x, y, d = [], 0, 0.0, 0.0, 0.0
    while d <= dist + 1e-6:
        east = turn_at is not None and d > turn_at
        out.append((t, x, y, v if east else 0.0, 0.0 if east else v))
        t += 1000
        if east:
            x += v
        else:
            y += v
        d += v
    for _ in range(stand_s):
        out.append((t, x, y, 0.0, 0.0))
        t += 1000
    return out


# Hard cases. Each path starts at (0, 0); x is east, y north, in metres.

def along(points, v):
    """1 Hz truth samples at v m/s along straight legs between [points]."""
    legs = [(a, b, math.dist(a, b)) for a, b in zip(points, points[1:])]
    out = []
    for i in range(int(sum(d for _, _, d in legs) / v + 1e-9) + 1):
        s = v * i
        for k, (a, b, d) in enumerate(legs):
            if s <= d or k == len(legs) - 1:
                break
            s -= d
        ux, uy = (b[0] - a[0]) / d, (b[1] - a[1]) / d
        out.append((i * 1000, a[0] + ux * s, a[1] + uy * s, v * ux, v * uy))
    return out


def shift(c, dx, dy):
    """Moves a split row's position by metres."""
    c[2] = f"{float(c[2]) + dy / M_PER_DEG:.7f}"
    c[3] = f"{float(c[3]) + dx / (KX * M_PER_DEG):.7f}"


def urban_canyon_extra(rows, rng):
    # 25 s where reflections off buildings put every fix 25-40 m to one side, while the phone still
    # claims 8-12 m. Doppler stays right.
    out, bias = list(rows), 30.0
    for k in range(100, 125):
        c = out[k].split(",")
        bias = min(40.0, max(25.0, bias + rng.gauss(0, 2.0)))
        shift(c, bias, 0.0)
        c[4] = f"{rng.uniform(8, 12):.2f}"
        out[k] = ",".join(c)
    return out


def tree_cover_extra(rows, rng):
    # 90 s of heavy cover over the first bend (at 111 s): 28-45 m accuracy, noisier positions and
    # Doppler that still works but is less sure of itself.
    out, noise = list(rows), Noise(rng, 11.0)
    for k in range(66, 156):
        c = out[k].split(",")
        shift(c, *noise.step())
        c[4] = f"{rng.uniform(28, 45):.2f}"
        c[5] = f"{max(0.0, float(c[5]) + rng.gauss(0, 0.4)):.2f}"
        c[6] = f"{rng.uniform(0.8, 1.2):.2f}"
        if c[7]:
            c[7] = f"{(float(c[7]) + rng.gauss(0, 10)) % 360:.2f}"
        out[k] = ",".join(c)
    return out


def intervals():
    out, y = [], 0.0

    def still(seconds):
        for _ in range(seconds):
            out.append((len(out) * 1000, 0.0, y, 0.0, 0.0))

    still(5)
    for _ in range(4):  # 200 m at 5 m/s, then 60 s standing
        for _ in range(40):
            y += 5.0
            out.append((len(out) * 1000, 0.0, y, 0.0, 5.0))
        still(60)
    return out


def cold_start_extra(rows, rng):
    # A receiver with no recent satellite data, started on the move: accuracy 60 -> 5 m over 40 s,
    # the first 5 fixes 40-80 m off with no Doppler, then Doppler that firms up.
    out = list(rows)
    bearing = rng.uniform(0, 2 * math.pi)
    noise = Noise(rng, 1.0)
    for k in range(40):
        c = out[k].split(",")
        acc = 60.0 - 55.0 * k / 40
        ex, ey = noise.step()
        shift(c, ex * acc * 0.3, ey * acc * 0.3)
        c[4] = f"{acc:.2f}"
        if k < 5:
            off, b = rng.uniform(40, 80), bearing + rng.gauss(0, 0.15)
            shift(c, off * math.sin(b), off * math.cos(b))
            c[5], c[6], c[7] = "", "", ""
        else:
            c[6] = f"{max(0.4, 2.0 - 1.6 * k / 40):.2f}"
        out[k] = ",".join(c)
    return out


def settle_then(seconds, path):
    """Stand at the start for [seconds], then follow [path]."""
    still = [(i * 1000, 0.0, 0.0, 0.0, 0.0) for i in range(seconds)]
    return still + [(t + seconds * 1000, x, y, vx, vy) for t, x, y, vx, vy in path]


def batched_extra(rows, rng):
    # Screen off from 100 s to 220 s: the phone hands over 10 fixes at once every 10 s. The log
    # keeps delivery order, so the batching only shows as 3 fixes delivered a second time.
    out = list(rows)
    for k in (189, 149, 109):  # from the end, so earlier indexes stay put
        out.insert(k + 2, rows[k])
    return out


def cut(from_s, to_s):
    """No fixes between these times (seconds), as in a tunnel or indoors."""
    def extra(rows, rng):
        return [r for r in rows if not from_s < int(r.split(",")[0]) / 1000 < to_s]
    return extra


def counting_steps(path, stride, gap):
    """Cuts the gap and adds the step counter column, one step per [stride] metres walked."""
    walked, steps = 0.0, {}
    for k, (t, x, y, _, _) in enumerate(path):
        if k:
            walked += math.hypot(x - path[k - 1][1], y - path[k - 1][2])
        steps[t] = 5000 + int(walked / stride)

    def extra(rows, rng):
        return [f"{r},,,{steps[int(r.split(',')[0])]}" for r in cut(*gap)(rows, rng)]
    return extra


def stretches(*parts):
    """1 Hz truth heading north: (seconds, m/s) one after the other."""
    out, t, y = [(0, 0.0, 0.0, 0.0, parts[0][1])], 0, 0.0
    for seconds, v in parts:
        for _ in range(seconds):
            t += 1000
            y += v
            out.append((t, 0.0, y, 0.0, v))
    return out


if __name__ == "__main__":
    track("straight_1km", straight(), seed=1, expected_m=1000)
    track("loop_2laps", loop(), seed=2, expected_m=1005)
    track("standing_5min", standing(), seed=3, expected_m=0, extra=standing_extra)
    track("tunnel_gap", tunnel(), seed=4, expected_m=980, extra=tunnel_extra)
    track("bad_first_fix", bad_first(), seed=5, expected_m=600, extra=bad_first_extra)
    # Walks (FIXES.md item 2): slow (2.9 km/h), normal (4.7 km/h) and brisk (6.1 km/h), each
    # ending with a minute standing still, which must add nothing.
    track("walk_slow_500m", walk(0.8, 500), seed=6, expected_m=500)
    track("walk_1km", walk(1.3, 1000, turn_at=500), seed=7, expected_m=1000)
    track("brisk_walk_1km", walk(1.7, 1000, turn_at=400), seed=8, expected_m=1000)
    # Hard cases (docs/gps-changelog.md).
    track("urban_canyon", along([(0, 0), (0, 800)], 3.0), seed=9, expected_m=798, extra=urban_canyon_extra)
    track("tree_cover", along([(0, 0), (0, 333), (334, 333), (334, 666)], 3.0), seed=10, expected_m=999, extra=tree_cover_extra)
    zigzag = [(0, 0), (0, 500), (0, 0), (20, 0), (20, -20), (40, -20), (40, -40), (60, -40), (60, -60)]
    track("out_and_back", along(zigzag, 3.0), seed=11, expected_m=1119)
    track("intervals", intervals(), seed=12, expected_m=800)
    # Waiting 25 s for GPS before setting off, and the worst case: running from the first fix
    # (reported only; no gate can count what happens before the first lock).
    cold = along([(0, 0), (0, 600)], 3.0)
    track("cold_start", settle_then(25, cold), seed=13, expected_m=600, extra=cold_start_extra)
    track("cold_start_running", cold, seed=13, expected_m=600, extra=cold_start_extra)
    track("batched_screen_off", along([(0, 0), (0, 1000)], 3.0), seed=14, expected_m=999, extra=batched_extra)
    # Gaps: run on (straight, round a corner), ride off in a bus, and a phone that stood still
    # while the signal was away and came back 60 m off.
    track("gap_straight", along([(0, 0), (0, 870)], 3.0), seed=15, expected_m=870, extra=cut(100, 190))
    track("gap_corner", along([(0, 0), (0, 300), (300, 300)], 3.0), seed=16, expected_m=600, extra=cut(70, 130))
    track("gap_vehicle", stretches((100, 3.0), (120, 10.0), (100, 3.0)), seed=17, expected_m=600, extra=cut(100, 220))
    corner = along([(0, 0), (0, 400), (300, 400)], 3.0)
    track("gap_corner_steps", corner, seed=19, expected_m=700, extra=counting_steps(corner, 0.9, (105, 165)))
    still = stretches((67, 3.0), (30, 0.0), (300, 0.0), (30, 0.0), (67, 3.0))
    still = [(t, x + (60.0 if t > 247_000 else 0.0), y, vx, vy) for t, x, y, vx, vy in still]
    track("gap_still", still, seed=18, expected_m=402, extra=cut(97, 397))
    print("written to", OUT_CSV, "and", OUT_GPX)
