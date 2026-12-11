# Regional Elections Addon 0.4.6

Compatibility update based on the 0.4.5 feature set for Elections Mod 0.7.5.

- Updated the required main-mod version to `[0.7.5,0.7.6)`.
- Party colours now prefer the public `ClientEvents.partyColor(String)` resolver introduced in Elections Mod 0.7.5, with the existing directory/palette fallback retained.
- Updated map and candidate colour resolution to use the same main-mod party-colour source.
- Re-audited the autonomy registry, world-calendar history methods, referendum calculation API, election/menu screens, and parliamentary result data against the supplied `elections_mod-0.7.5.jar`.
- Confirmed that the menu button row geometry is unchanged from 0.7.2, while the 0.7.5 executive election screen retains the candidate-row and portrait-slot geometry used by the add-on overlay.
- Fixed GitHub Actions artifact upload to use `regional_elections-0.4.6.jar` instead of the obsolete 0.3.4 artifact path.

A complete Gradle build and Minecraft runtime test still need to be run by GitHub Actions or in a local Forge development environment.
