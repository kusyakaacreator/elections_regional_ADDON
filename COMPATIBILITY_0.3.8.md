# Regional Elections Addon 0.3.8 — compatibility

Target main mod: Elections Mod 0.7.0  
Minecraft: 1.20.1  
Forge: 47.2.0  
Java: 17

## Main-mod API checks

The add-on accesses the main mod through reflection. The following entry points were checked against the Elections Mod 0.7.0 source:

- `dev.kusyaka.elections_mod.world.WorldCalendar`
  - `get(Level, String)`
  - `getForPlayer(ServerPlayer)`
  - `partyDirectory(UUID)`
- `dev.kusyaka.elections_mod.client.ClientEvents`
  - `electionActive`
  - `spectatingElection`
  - `spectatorNation`
  - `partyDirectory`
  - `partyDisplayName(String)`
  - `refreshPartyDirectory(CompoundTag)`
- `dev.kusyaka.elections_mod.client.ElectionsMenuScreen`

The main mod still uses Minecraft 1.20.1 and Forge 47.2.0, matching this add-on's build target.

## Dependency gate

`mods.toml` now requires Elections Mod `[0.7.0,0.7.1)`. The add-on will not declare compatibility with 0.6.6.

## Validation limits

This is a source/API compatibility review. A successful ForgeGradle build and in-game multiplayer test are still required before treating the JAR as runtime-verified.
