# Regional Elections Addon 0.3.9 — compatibility

Target: Minecraft 1.20.1, Forge 47.2.0, Elections Mod 0.7.1.

The add-on declares the dependency range `[0.7.1,0.7.2)`, uses add-on network protocol 3, and uses reflection for Elections Mod data. The compatibility pass checked the 0.7.1 client fields, party directory structure, autonomy/refendum screens, world-calendar fields and palette accessor used by this add-on.

The add-on reads national candidate and party data from Elections Mod 0.7.1. Local city/region results are a deterministic model because the main mod does not expose per-city or per-region ballot totals. Parliamentary seat counts are exact at national party level; regional seat/MP allocation is not exposed by the main mod and is therefore not presented as factual local data.

The full JAR was not built or runtime-tested in the preparation environment. Compile and test it in a Forge 1.20.1 workspace with Elections Mod 0.7.1 before distributing it.
