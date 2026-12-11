# Compatibility check — Regional Elections 0.4.5

Target: Elections Mod 0.7.2, Minecraft 1.20.1, Forge 47.2.x.

Verified against the supplied 0.7.2 JAR:
- `ClientEvents.partyDirectory` exposes the current country under `nation`.
- `PoliticalData.Nation` contains the host nations used by `AutonomyElectionData`.
- `AutonomyElectionData.forHostNation(PoliticalData.Nation)` is the authoritative registry lookup.
- The `ElectionScreen` portrait slot is positioned at `panelLeft + 10`, with a maximum size of 30 pixels and vertical centering in each candidate row.
- `ParliamentColors.color(int)` supplies the 24-colour palette; both candidate swatches and map markers now call the same `PartyColorUtil`.

A full Gradle compile and an in-game test have not yet been completed because the Gradle distribution host was unreachable during the local build attempt.
