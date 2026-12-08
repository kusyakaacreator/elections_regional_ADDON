# Regional Elections Addon 0.3.9

- Updated required main-mod range to Elections Mod `[0.7.1,0.7.2)`.
- Added map entry points for autonomy elections and referendum screens, with server-synchronized world-calendar snapshots.
- Added referendum support for the regions defined by Elections Mod 0.7.1, including Montenegro.
- Executive candidates and city/region markers now use party colors from `partyDirectory.parliamentColor` and the main mod's `ParliamentColors` palette where available.
- Added matching party-colour chips before party labels on the main presidential candidate screen.
- Bumped the add-on network protocol to version 3 for autonomy/referendum snapshot packets.
- Added visible party-color chips before candidate names in map standings.
- Added city-majority region fills and split fills for exceptionally close regional contests.
- Preserved deterministic local support patterns into the runoff; national landslides reduce local swings.
- Added region-specific terrain tint and texture motifs directly to the map, with translucent candidate colours on top.
- Reduced administrative boundary width.
- Disabled the main-menu map button during active parliamentary elections; restored map access after the vote and retained national party seat totals.
- Added countdowns for active election and special-event windows where the main mod provides a duration.
- Expanded the geography generator to Latvia, Bosnia and Herzegovina, United Kingdom, Denmark, Azerbaijan, Montenegro, Canada and Papua New Guinea.
- Preserved the 15,000 population floor for real settlements and added clearly-labelled approximate region-centre markers only for regions without qualifying settlements.

## Data and build notes

The main mod gives the add-on national support and parliamentary seat totals, but no verified per-city/per-region vote tally or constituency-level MP allocation. City and region colours are therefore a deterministic local model derived from the national result, not official local returns.

The source archive contains 17 pre-generated maps from 0.3.8. Missing country datasets are generated with `python tools/download_geography.py` (internet is needed at build-preparation time). Once the generated JSON/PNG assets are included in the JAR, gameplay map viewing is offline. The JAR was not built or runtime-tested in this environment.
