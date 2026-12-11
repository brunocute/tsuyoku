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
