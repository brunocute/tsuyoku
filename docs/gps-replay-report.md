# GPS replay report

From GpsReplayReport (`app/build/reports/gps-replay.md`) after the last change.
Before/after is at the end of gps-changelog.md.

## Final

| fixture | distance m | expected m | error % | segments | rejected | moving s | largest gap s | largest jump m | warm start m | estimated m |
|---|---|---|---|---|---|---|---|---|---|---|
| bad_first_fix | 595.0 | 600 | -0.8 | 2 | 3 | 196 | 4.0 | 9.4 | – | 0.0 |
| batched_screen_off | 992.1 | 999 | -0.7 | 1 | 3 | 330 | 1.0 | 6.0 | 998.4 | 0.0 |
| brisk_walk_1km | 995.2 | 1000 | -0.5 | 1 | 0 | 587 | 1.0 | 4.8 | 997.3 | 0.0 |
| cold_start | 590.1 | 600 | -1.7 | 1 | 0 | 196 | 1.0 | 10.0 | – | 0.0 |
| cold_start_running | 520.3 | 600 | -13.3 | 1 | 0 | 171 | 1.0 | 10.7 | – | 0.0 |
| gap_corner | 532.3 | 600 | -11.3 | 1 | 0 | 197 | 62.0 | 126.7 | 538.9 | 126.7 |
| gap_corner_steps | 686.7 | 700 | -1.9 | 1 | 0 | 230 | 62.0 | 129.5 | 693.6 | 182.5 |
| gap_still | 401.9 | 402 | -0.0 | 2 | 0 | 132 | 302.0 | 13.8 | 409.3 | 0.0 |
| gap_straight | 875.4 | 870 | +0.6 | 1 | 0 | 287 | 92.0 | 288.0 | 882.0 | 288.0 |
| gap_vehicle | 587.7 | 600 | -2.1 | 2 | 0 | 195 | 122.0 | 6.6 | 592.9 | 0.0 |
| intervals | 799.5 | 800 | -0.1 | 1 | 0 | 164 | 1.0 | 12.5 | 800.7 | 0.0 |
| loop_2laps | 992.8 | 1005 | -1.2 | 1 | 0 | 332 | 1.0 | 5.3 | 999.4 | 0.0 |
| out_and_back | 1113.1 | 1119 | -0.5 | 1 | 0 | 370 | 1.0 | 8.2 | 1117.1 | 0.0 |
| standing_5min | 0.0 | 0 | – | 1 | 3 | 0 | 2.0 | 0.0 | 0.0 | 0.0 |
| straight_1km | 995.6 | 1000 | -0.4 | 1 | 0 | 309 | 1.0 | 5.2 | 1003.3 | 0.0 |
| tree_cover | 983.9 | 999 | -1.5 | 1 | 0 | 330 | 1.0 | 6.0 | 990.4 | 0.0 |
| tunnel_gap | 971.5 | 980 | -0.9 | 1 | 0 | 323 | 62.0 | 189.2 | 980.2 | 189.2 |
| urban_canyon | 794.3 | 798 | -0.5 | 1 | 25 | 263 | 4.0 | 12.0 | 800.8 | 0.0 |
| walk_1km | 998.6 | 1000 | -0.1 | 1 | 0 | 768 | 1.0 | 4.3 | 999.5 | 0.0 |
| walk_slow_500m | 503.3 | 500 | +0.7 | 1 | 0 | 624 | 1.0 | 3.4 | 503.6 | 0.0 |

## Saved route: mean distance from the true track (m)

| fixture | mean error m (live → saved) | points | length vs live distance |
|---|---|---|---|
| loop_2laps | 2.56 → 2.14 | 333 → 37 | +0.9% |
| out_and_back | 2.19 → 1.74 | 370 → 23 | -0.6% |
| tree_cover | 1.82 → 1.15 | 331 → 19 | +0.5% |

Snapped, with streets along the true tracks:

| fixture | mean error m (smoothed → snapped) |
|---|---|
| loop_2laps | 2.14 → 0.22 |
| out_and_back | 1.74 → 0.14 |
| tree_cover | 1.15 → 0.11 |

## After the gap, restart and step chunks (earlier checkpoint)

| fixture | distance m | expected m | error % | segments | rejected | moving s | largest gap s | largest jump m | warm start m | estimated m |
|---|---|---|---|---|---|---|---|---|---|---|
| bad_first_fix | 595.0 | 600 | -0.8 | 2 | 3 | 196 | 4.0 | 9.4 | – | 0.0 |
| batched_screen_off | 992.1 | 999 | -0.7 | 1 | 3 | 330 | 1.0 | 6.0 | 998.4 | 0.0 |
| brisk_walk_1km | 995.2 | 1000 | -0.5 | 1 | 0 | 587 | 1.0 | 4.8 | 997.3 | 0.0 |
| cold_start | 590.1 | 600 | -1.7 | 1 | 0 | 196 | 1.0 | 10.0 | – | 0.0 |
| cold_start_running | 520.3 | 600 | -13.3 | 1 | 0 | 171 | 1.0 | 10.7 | – | 0.0 |
| gap_corner | 532.3 | 600 | -11.3 | 1 | 0 | 197 | 62.0 | 126.7 | 538.9 | 126.7 |
| gap_corner_steps | 686.7 | 700 | -1.9 | 1 | 0 | 230 | 62.0 | 129.5 | 693.6 | 182.5 |
| gap_still | 401.9 | 402 | -0.0 | 2 | 0 | 132 | 302.0 | 13.8 | 409.3 | 0.0 |
| gap_straight | 875.4 | 870 | +0.6 | 1 | 0 | 287 | 92.0 | 288.0 | 882.0 | 288.0 |
| gap_vehicle | 587.7 | 600 | -2.1 | 2 | 0 | 195 | 122.0 | 6.6 | 592.9 | 0.0 |
| intervals | 799.5 | 800 | -0.1 | 1 | 0 | 164 | 1.0 | 12.5 | 800.7 | 0.0 |
| loop_2laps | 992.8 | 1005 | -1.2 | 1 | 0 | 332 | 1.0 | 5.3 | 999.4 | 0.0 |
| out_and_back | 1113.1 | 1119 | -0.5 | 1 | 0 | 370 | 1.0 | 8.2 | 1117.1 | 0.0 |
| standing_5min | 0.0 | 0 | – | 1 | 3 | 0 | 2.0 | 0.0 | 0.0 | 0.0 |
| straight_1km | 995.6 | 1000 | -0.4 | 1 | 0 | 309 | 1.0 | 5.2 | 1003.3 | 0.0 |
| tree_cover | 983.9 | 999 | -1.5 | 1 | 0 | 330 | 1.0 | 6.0 | 990.4 | 0.0 |
| tunnel_gap | 971.5 | 980 | -0.9 | 1 | 0 | 323 | 62.0 | 189.2 | 980.2 | 189.2 |
| urban_canyon | 794.3 | 798 | -0.5 | 1 | 25 | 263 | 4.0 | 12.0 | 800.8 | 0.0 |
| walk_1km | 998.6 | 1000 | -0.1 | 1 | 0 | 768 | 1.0 | 4.3 | 999.5 | 0.0 |
| walk_slow_500m | 503.3 | 500 | +0.7 | 1 | 0 | 624 | 1.0 | 3.4 | 503.6 | 0.0 |
