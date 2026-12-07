package dev.kusyaka.regional_elections;

import net.minecraftforge.fml.common.Mod;

@Mod(RegionalElectionsAddon.MOD_ID)
public final class RegionalElectionsAddon {
    public static final String MOD_ID = "regional_elections";

    public RegionalElectionsAddon() {
        // Client integration is registered through the Forge event bus subscriber.
    }
}
