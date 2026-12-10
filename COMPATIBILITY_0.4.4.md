# Compatibility check — 0.4.4

Target: Minecraft 1.20.1, Forge 47.x, Elections Mod 0.7.4.

- Required dependency range: [0.7.4,0.7.5).
- The add-on continues to access Elections Mod through reflection.
- Menu selector hit areas are drawn and handled by the add-on; the autonomy action is forwarded to the native menu widget.
- US state lean is applied only when the selected map is USA and candidate party/name identifies a Democratic or Republican side.
- Regions without mapped city results use national shares rather than a neutral color.
- Runtime verification in a Forge client/server is still required.
