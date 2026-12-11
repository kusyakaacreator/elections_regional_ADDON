# Compatibility audit — Regional Elections Addon 0.4.6

Target: **Elections Mod 0.7.5**, Minecraft 1.20.1, Forge 47.2.x.
Supplied main-mod artifact: `elections_mod-0.7.5.jar` (manifest `Implementation-Version: 0.7.5`).

## Verified APIs

- `ClientEvents.partyDirectory`, `ClientEvents.candidates`, `ClientEvents.parliamentParties`, `ClientEvents.parliamentSeats`, autonomy state fields, and `ClientEvents.spectatorNation` are present.
- `ClientEvents.partyColor(String)` is public in 0.7.5. Its implementation reads `partyDirectory.parties[].id/parliamentColor` and resolves through `ParliamentColors.color(int)`, with a main-mod hash fallback. The add-on now calls this public resolver first for party-ID-based rendering.
- `ParliamentColors.size()` and `ParliamentColors.color(int)` remain present.
- `PoliticalData.Nation` and `AutonomyElectionData.Region` remain present. `AutonomyElectionData.forHostNation(PoliticalData.Nation)` still returns `Optional<Region>`. The current 0.7.5 registry includes Crimea/Ukraine, Gagauzia/Moldova, and Vojvodina/Serbia or Yugoslavia.
- `WorldCalendar.get(Level, String)`, `WorldCalendar.getForPlayer(ServerPlayer)`, `WorldCalendar.partyDirectory(UUID)`, and the private autonomy/referendum state fields accessed reflectively are present. `partyDirectory(UUID)` still writes its `nation` key.
- `ReferendumMath.governmentShare(int, int, int)` remains present.
- `ParliamentElectionScreen` and `ModNetwork.ParliamentPartyState` remain present with the `partyId`, `seats`, and `colorIndex` accessors used by the add-on. The 0.7.5 screen removes the old colour-preview widget, but the central party/seat data contract remains intact for the add-on's custom centre-panel rendering.

## Screen geometry

- `ElectionsMenuScreen`, `AutonomyElectionScreen`, `ReferendumScreen`, and `ParliamentColors` bytecode are unchanged between the supplied 0.7.2 and 0.7.5 JARs. The add-on's shared map/autonomy button row remains aligned to the main menu layout.
- `ElectionScreen` changed its opening animation/backdrop in 0.7.5. Its candidate panel/list formulas still use the same panel width/height, list top/bottom, row-height calculation, and portrait rectangle (`panelLeft + 10`, vertically centered, size `min(30, max(16, rowHeight - 4))`). The add-on's party-colour tile uses that same rectangle.

## Build metadata

- `mods.toml` dependency range: `[0.7.5,0.7.6)`.
- Gradle project version: `0.4.6`.
- CI artifact path: `build/libs/regional_elections-0.4.6.jar`.

The compatibility audit is based on inspecting the supplied JAR bytecode and the add-on source. It does not replace a full Gradle compile or in-game Forge test; those remain required before treating the release as runtime-tested.
