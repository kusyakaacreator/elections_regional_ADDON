# Compatibility check — 0.4.2

Target main mod: Elections Mod 0.7.2.

The menu row geometry was checked against the 0.7.2 `ElectionsMenuScreen` bytecode:
- panel width: `min(900, screen.width - 24)`
- autonomy row width: `min(360, panelWidth - 40)`
- row x: `screen.width / 2 - rowWidth / 2`
- row y: `panelTop + panelHeight - 62`
- row height: `22`

The add-on overlays the native autonomy row with two adjacent hit areas. Only the left map area is intercepted by the add-on. The right autonomy area remains handled by the main mod.

This is a source-level geometry/API check. A full Gradle build and in-game Forge test are still required to confirm runtime behavior.
