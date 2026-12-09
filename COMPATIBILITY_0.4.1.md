# Compatibility check — 0.4.1

Target environment: Minecraft 1.20.1, Forge 47.2.0, Elections Mod 0.7.2.

The add-on requires Elections Mod `[0.7.2,0.7.3)` in `mods.toml`. The add-on remains reflection-based and does not add a compile-time dependency on Elections Mod.

Compared the supplied 0.7.1 and 0.7.2 JAR class signatures. The members used by this add-on remain present in 0.7.2: `ClientEvents` election/spectator/autonomy fields, `ClientEvents.partyDisplayName` and `refreshPartyDirectory`, candidate record accessors, `ParliamentColors.color(int)`, `WorldCalendar.get(Level,String)`, `getForPlayer(ServerPlayer)`, `currentDate()`, `partyDirectory(UUID)`, autonomy and referendum state fields, and the relevant election/menu screen classes and panel methods.

The visible API change in `WorldCalendar` is the internal debate tick constant rename from `DEBATE_ROUND_TICKS` to `DEBATE_STEP_TICKS`, alongside debate-related fields/methods. The add-on does not use that constant or the new debate implementation. The public methods used for maps, party data, autonomy and referendum snapshots are unchanged.

The 0.7.2 jar reports `Implementation-Version: 0.7.2`. The check is based on bytecode signatures (`javap`) and source reflection-call inventory. It is not a substitute for running a Forge client/server integration test.
