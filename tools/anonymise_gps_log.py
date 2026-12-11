"""Turns an "Export raw GPS log" file into a replay fixture that doesn't say where you were.

    python tools/anonymise_gps_log.py path/to/export.csv [--name park_run]

Writes app/src/test/resources/gps/real_<name>.csv: the first and last 300 m cut off, the track
moved (in local metres, so distances stay) to start at 51.5000,-0.1000, times shifted to the
fixtures' start, positions rounded to 6 decimals, altitude and comments dropped. It refuses to
write if the original start or end still shows. The shape of the route itself is kept, so don't
commit a run whose shape alone gives you away. Never commit the export itself.
"""
import argparse
import math
import os
import re
import sys

from make_gps_fixtures import KX, LAT0, LON0, M_PER_DEG, OUT_CSV, R, T0_WALL

COLUMNS = "elapsedMs,wallMs,lat,lon,accM,speedMps,speedAccMps,bearingDeg,altM,provider,satsUsed,cn0Top4,steps"


def distance(a, b):
    p1, p2 = math.radians(a[0]), math.radians(b[0])
    h = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(b[1] - a[1]) / 2) ** 2
    return 2 * R * math.asin(math.sqrt(min(1.0, h)))


def read(path):
    """Header column line and the usable rows, in the order the phone delivered them."""
    columns, rows = COLUMNS, []
    with open(path, encoding="utf-8-sig") as fh:
        for line in fh:
            line = line.strip()
            if line.startswith("elapsedMs"):
                columns = line
            if not line or line.startswith("#") or line.startswith("elapsedMs"):
                continue
            c = line.split(",")
            try:
                int(c[0]), float(c[2]), float(c[3]), float(c[4])
            except (ValueError, IndexError):
                continue
            rows.append(c)
    return columns, rows


def travelled(rows):
    """Metres covered up to each row. Counted in steps of 10 m or more over fixes accurate to
    25 m, so noise while standing doesn't pass for distance."""
    total, anchor, out = 0.0, None, []
    for c in rows:
        if float(c[4]) <= 25:
            here = (float(c[2]), float(c[3]))
            if anchor is None:
                anchor = here
            elif distance(anchor, here) >= 10:
                total += distance(anchor, here)
                anchor = here
        out.append(total)
    return out


def anonymise(columns, rows, trim):
    if not rows:
        sys.exit("refused: no fixes in this log")
    done = travelled(rows)
    kept = [c for c, d in zip(rows, done) if trim <= d <= done[-1] - trim]
    if len(kept) < 10:
        sys.exit(f"refused: only {done[-1]:.0f} m of track, nothing left after cutting {trim:.0f} m off each end")
    lat_ref, lon_ref = float(kept[0][2]), float(kept[0][3])
    kx_ref = math.cos(math.radians(lat_ref))
    t_ref = min(int(c[0]) for c in kept)
    ends = [(float(c[2]), float(c[3])) for c in (rows[0], rows[-1])]
    out = []
    for c in kept:
        c = list(c)
        x = (float(c[3]) - lon_ref) * kx_ref * M_PER_DEG
        y = (float(c[2]) - lat_ref) * M_PER_DEG
        lat, lon = LAT0 + y / M_PER_DEG, LON0 + x / (KX * M_PER_DEG)
        if any(distance((lat, lon), end) < 100 for end in ends):
            sys.exit("refused: the original start or end coordinates would remain in the output")
        elapsed = int(c[0]) - t_ref
        c[0], c[1], c[2], c[3] = str(elapsed), str(T0_WALL + elapsed), f"{lat:.6f}", f"{lon:.6f}"
        if len(c) > 8:
            c[8] = ""  # altitude helps place a route
        out.append(",".join(c))
    return "# tsuyoku raw gps log v1 (anonymised real log)\n" + columns + "\n" + "\n".join(out) + "\n"


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("log")
    p.add_argument("--name", help="fixture name (default: the log's file name)")
    p.add_argument("--out", default=OUT_CSV, help="folder to write to")
    p.add_argument("--trim", type=float, default=300, help="metres cut off each end (less than 300 is for tests only)")
    a = p.parse_args()
    stem = a.name or os.path.splitext(os.path.basename(a.log))[0]
    stem = re.sub(r"[^a-z0-9_-]+", "_", stem.lower()).removeprefix("real_")
    text = anonymise(*read(a.log), a.trim)
    os.makedirs(a.out, exist_ok=True)
    path = os.path.join(a.out, f"real_{stem}.csv")
    with open(path, "w", newline="\n", encoding="utf-8") as fh:
        fh.write(text)
    print("written", path)


if __name__ == "__main__":
    main()
