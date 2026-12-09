# Regional Elections Addon 0.4.1

- Updated required Elections Mod dependency to `[0.7.2,0.7.3)`.
- Confirmed the add-on's reflected entry points against the supplied Elections Mod 0.7.2 JAR: `ClientEvents`, candidate records, `WorldCalendar`, the autonomy/referendum state fields, `ParliamentColors`, and the election/menu screens.
- Elections Mod 0.7.2 retains the public methods and fields used by the add-on. Its changes to debate state (`DEBATE_STEP_TICKS` and additional debate fields) do not alter the add-on's map API.
- Updated project version and installation instructions to 0.4.1 / 0.7.2.

This is an API/metadata compatibility pass. It does not claim an in-game runtime test; build and test with Minecraft 1.20.1, Forge 47.2.0, and Elections Mod 0.7.2 before release.
