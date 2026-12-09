# Compatibility check — 0.4.3

Target environment: Minecraft 1.20.1, Forge 47.x, Elections Mod 0.7.3.

- `mods.toml` now requires Elections Mod `[0.7.3,0.7.4)`.
- The add-on remains reflection-based and does not add a compile-time dependency on Elections Mod.
- Checked the 0.7.3 bytecode for `ElectionsMenuScreen`: panel width is `min(900, screen.width - 24)`, panel height is `min(292, max(220, screen.height - 12))`, and the autonomy row is `min(360, panelWidth - 40)` wide at `panelTop + panelHeight - 62`, height 22.
- These values match the add-on's menu overlay and hitbox calculations.
- Checked the 0.7.3 presence/signatures of the main reflected API used by the add-on: `ClientEvents` autonomy/election/party fields and party methods, candidate record accessors, `WorldCalendar` accessors, `ParliamentColors.color(int)`, and the autonomy/referendum/menu screen classes and panel methods.

This is a bytecode/API and source-level geometry check. A full Gradle build and in-game Forge client/server test are still required to confirm runtime behavior.
