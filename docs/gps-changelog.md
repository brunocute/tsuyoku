# GPS tracking changelog

Numbers come from `GpsReplayReport` (`./gradlew testDebugUnitTest`, written to
`app/build/reports/gps-replay.md`). Fixtures are synthetic (tools/make_gps_fixtures.py) unless
named `real_*`. "Largest gap" is the longest time between accepted fixes; "largest jump" the
longest straight step in the drawn route.

## Chunk 1: replay report (no tracking change)

Baseline:

| fixture | distance m | expected m | error % | segments | rejected | moving s | largest gap s | largest jump m |
|---|---|---|---|---|---|---|---|---|
| bad_first_fix | 592.3 | 600 | -1.3 | 2 | 4 | 196 | 4.0 | 9.4 |
| brisk_walk_1km | 995.2 | 1000 | -0.5 | 1 | 0 | 587 | 1.0 | 4.8 |
| loop_2laps | 972.5 | 1005 | -3.2 | 2 | 5 | 327 | 4.0 | 11.0 |
| standing_5min | 0.0 | 0 | – | 1 | 3 | 0 | 2.0 | 0.0 |
| straight_1km | 995.6 | 1000 | -0.4 | 1 | 0 | 309 | 1.0 | 5.2 |
| tunnel_gap | 961.6 | 980 | -1.9 | 1 | 2 | 323 | 60.0 | 179.2 |
| walk_1km | 995.7 | 1000 | -0.4 | 1 | 2 | 768 | 2.0 | 4.3 |
| walk_slow_500m | 503.3 | 500 | +0.7 | 1 | 0 | 624 | 1.0 | 3.4 |

## Chunk 2: hard fixtures and anonymiser (no tracking change)

The eight old fixtures are unchanged (same numbers). New synthetic cases, where tracking
currently stands (before = after, no code change):

| fixture | distance m | expected m | error % | segments | rejected | moving s | largest gap s | largest jump m |
|---|---|---|---|---|---|---|---|---|
| batched_screen_off | 989.0 | 999 | -1.0 | 1 | 4 | 330 | 2.0 | 6.8 |
| cold_start | 505.5 | 600 | -15.7 | 1 | 5 | 171 | 4.0 | 15.8 |
| intervals | 760.9 | 800 | -4.9 | 2 | 7 | 158 | 4.0 | 12.5 |
| out_and_back | 1113.1 | 1119 | -0.5 | 1 | 0 | 370 | 1.0 | 8.2 |
| tree_cover | 901.5 | 999 | -9.8 | 1 | 92 | 330 | 91.0 | 192.5 |
| urban_canyon | 770.0 | 798 | -3.5 | 3 | 6 | 253 | 4.0 | 6.2 |

Real runs: `python tools/anonymise_gps_log.py export.csv` writes an anonymised
`real_*.csv` fixture. Commit only that file, never the export.

## Chunk 3: warm start

A new run is primed with the run screen's GPS-chip fixes from the last 5 s (they add no distance
or route points). Without warm-up fixes tracking is unchanged: every other column matches the
chunk 1 and 2 tables. "After" is the report's warm start column; fixtures whose first fix is poor
(bad_first_fix, cold_start) have none.

| fixture | expected m | before m | after m (warm start) |
|---|---|---|---|
| batched_screen_off | 999 | 989.0 | 995.3 |
| brisk_walk_1km | 1000 | 995.2 | 997.3 |
| intervals | 800 | 760.9 | 762.1 |
| loop_2laps | 1005 | 972.5 | 979.1 |
| out_and_back | 1119 | 1113.1 | 1117.1 |
| standing_5min | 0 | 0.0 | 0.0 |
| straight_1km | 1000 | 995.6 | 1003.3 |
| tree_cover | 999 | 901.5 | 908.0 |
| tunnel_gap | 980 | 961.6 | 970.2 |
| urban_canyon | 798 | 770.0 | 776.5 |
| walk_1km | 1000 | 995.7 | 996.6 |
| walk_slow_500m | 500 | 503.3 | 503.6 |

## cold_start fixture split (no tracking change)

`cold_start` now stands 25 s while GPS settles, then runs 600 m: 581.1 m (-3.1%), was 505.5 m
(-15.7%) when it ran from the first fix. That old case is `cold_start_running`: reported only,
with no pass/fail limit, since nothing before the first lock can be counted.

## Chunk 4: soft accuracy gate (25-50 m fixes)

| fixture | distance m (before → after) | error % | rejected | largest gap s | largest jump m |
|---|---|---|---|---|---|
| tree_cover | 901.5 → 977.9 | -9.8 → -2.1 | 92 → 2 | 91 → 3 | 192.5 → 10.0 |

The route passes within 15 m of the covered bend. Every other fixture is unchanged. One existing
text test changed with the spec: 25-50 m now reads "Weak GPS" or "Weak GPS, still counting";
"distance paused" is only above 50 m.

## Chunk 5: reflections between buildings

| fixture | distance m (before → after) | error % | segments | rejected |
|---|---|---|---|---|
| urban_canyon | 770.0 → 794.3 | -3.5 → -0.5 | 3 → 1 | 6 → 25 |

No route point is more than 20 m off the street. Every other fixture is unchanged, including
bad_first_fix and tunnel_gap. Beyond the plan: the anchor needs 10 Doppler fixes behind it before
it can overrule positions (otherwise bad_first_fix keeps its stale first lock), and positions are
believed again after 60 reflections, or after 10 with no trusted Doppler.

## Chunk 6: asserts for intervals, cold start, out-and-back, batched delivery

The 43 km/h jump test was rejecting ordinary noisy fixes (at 5 m/s a few metres of scatter is
enough), then re-anchoring. Like the gate, it now never rejects a fix within 15 m.

| fixture | distance m (before → after) | error % | segments | rejected |
|---|---|---|---|---|
| intervals | 760.9 → 799.5 | -4.9 → -0.1 | 2 → 1 | 7 → 0 |
| loop_2laps | 972.5 → 992.8 | -3.2 → -1.2 | 2 → 1 | 5 → 0 |
| cold_start | 581.1 → 590.1 | -3.1 → -1.7 | 1 | 3 → 0 |
| cold_start_running | 505.5 → 520.3 | -15.7 → -13.3 | 1 | 5 → 0 |
| tree_cover | 977.9 → 983.9 | -2.1 → -1.5 | 1 | 2 → 0 |
| tunnel_gap | 961.6 → 967.5 | -1.9 → -1.3 | 1 | 2 → 0 |
| batched_screen_off | 989.0 → 992.1 | -1.0 → -0.7 | 1 | 4 → 3 (the duplicates) |
| walk_1km | 995.7 → 998.6 | -0.4 → -0.1 | 1 | 2 → 0 |
| bad_first_fix | 592.3 → 595.0 | -1.3 → -0.8 | 2 | 4 → 3 |

Other rows are unchanged. Also: current pace starts over when you set off again (4 s into a rep
it read 27 min/km from the standing time), and a fix delivered twice while locking is ignored
rather than restarting the lock.

## Chunk 7: smoothed saved route

At stop the raw log is replayed, smoothed backwards (Rauch-Tung-Striebel) and simplified at 2 m;
the live distance is kept. Replay numbers are unchanged.

| fixture | mean error m (live → saved) | points | saved length vs live distance |
|---|---|---|---|
| loop_2laps | 2.56 → 2.14 | 333 → 37 | +0.9% |
| out_and_back | 2.19 → 1.74 | 370 → 23 | -0.6% |
| tree_cover | 1.82 → 1.15 | 331 → 19 | +0.5% |

The simplification measures each point against where the straight line would have had you at that
moment, so stops survive for the ghost and the 1 km / 5 km records.

## Chunk 8: satellite status

Satellites used and the mean signal of the strongest four now show in the GPS details, go into the
raw log as two trailing columns (older logs still read), and after 20 s with none the run screen
says "Go outside for GPS". Replay numbers: unchanged (the fixtures carry no satellite data).

## Gaps while running

No usable fix for more than 5 s: the filter locks again, and the straight line across the gap is
counted if you were moving on one side of it, it was no faster than walking (2.5 m/s) or running
(7 m/s), and it lasted at most 15 min. Otherwise nothing is added and a new segment starts.
Estimated metres are shown on the finish screen and drawn dashed.

| fixture | before | after (estimated) | expected |
|---|---|---|---|
| tunnel_gap | 967.5 | 971.5 (189.2) | 980 |
| gap_straight | new | 875.4 (288.0) | 870 |
| gap_corner | new | 532.3 (126.7) | 600 (the straight line cuts the corner) |
| gap_vehicle | new | 587.7 (0) | 600 |
| gap_still | new | 401.9 (0) | 402 |

Every other fixture: unchanged.

## Restarts

A run that was recording when Android closed the app carries on as recording: the time away counts
and the ground covered is judged as a gap (up to 15 min; longer starts a new segment, as before).
Replay of straight_1km with the app dead for 60 s: previously about 800 m in two segments, now
within 3% of 1000 m in one, with about 200 m shown as estimated. Fixture numbers unchanged.

## Steps for gaps

With activity access already granted, the step counter is read while recording (and logged as a
trailing column). A gap you came out of heading more than 30° differently is counted as steps ×
this run's stride (needs 200 m of good GPS first), kept between the straight line and top speed.

| fixture | line only | with steps | expected |
|---|---|---|---|
| gap_corner_steps | under 650 | 686.7 (182.5 estimated) | 700 |

Straight gaps keep the line whatever the counter says. Every other fixture: unchanged.

## Path data

The z14 OpenFreeMap tiles around a route (same source as the maps, 50 MB cache) are decoded into a
graph of walkable ways: motorways, rail and ferries left out, ground-level lines joined where they
cross. One real central-London tile: 119 km of ways, 98% of nodes in one network, 80 ms to build.
Replay numbers: unchanged.

## Snapping to roads and paths

After saving, the route is matched onto the path graph (HMM, Newson & Krumm, with an "off the
paths" choice so grass and unmapped paths stay GPS). It is stored separately: distance, ghost and
bests keep the GPS line, and "Show GPS line" brings it back on the map. Streets along the true
tracks, mean error in metres:

| fixture | smoothed → snapped |
|---|---|
| loop_2laps | 2.14 → 0.22 |
| out_and_back | 1.74 → 0.14 |
| tree_cover | 1.15 → 0.11 |

Replay distances: unchanged. The privacy policy now lists the tile download.

## Paths across gaps

A signal gap is drawn (dashed) along the ways joining its two ends when that length fits what was
counted: about the step estimate if there is one, otherwise no more than 1.5× the straight line,
and never faster than your top speed. If not, it stays a straight line. The counted distance isn't
changed. Both corner fixtures are drawn round their corner when the streets are known; replay
numbers unchanged.

## Mock locations

A run with any mocked position is marked, says so on the finish screen and summary, and wins no
medals or personal bests (debug builds still count it). Replay numbers: unchanged.

## Fixes arriving slowly

A phone that only sends a fix every 6 to 7 s (battery saver) isn't treated as losing the signal
over and over; the gap rule scales to how often fixes really come.

## Summary: first measurement to now

"Before" is the first replay of that fixture (chunk 1, or chunk 2 for the hard cases).

| fixture | expected m | before m | now m |
|---|---|---|---|
| bad_first_fix | 600 | 592.3 | 595.0 |
| batched_screen_off | 999 | 989.0 | 992.1 |
| brisk_walk_1km | 1000 | 995.2 | 995.2 |
| cold_start_running (was cold_start) | 600 | 505.5 | 520.3 |
| cold_start (waits 25 s first) | 600 | new | 590.1 |
| intervals | 800 | 760.9 | 799.5 |
| loop_2laps | 1005 | 972.5 | 992.8 |
| out_and_back | 1119 | 1113.1 | 1113.1 |
| standing_5min | 0 | 0.0 | 0.0 |
| straight_1km | 1000 | 995.6 | 995.6 |
| tree_cover | 999 | 901.5 | 983.9 |
| tunnel_gap | 980 | 961.6 | 971.5 |
| urban_canyon | 798 | 770.0 | 794.3 |
| walk_1km | 1000 | 995.7 | 998.6 |
| walk_slow_500m | 500 | 503.3 | 503.3 |
