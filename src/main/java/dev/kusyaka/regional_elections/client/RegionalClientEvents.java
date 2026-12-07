package dev.kusyaka.regional_elections.client;

import dev.kusyaka.regional_elections.RegionalElectionsAddon;
import dev.kusyaka.regional_elections.RegionalNationState;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;

@Mod.EventBusSubscriber(modid = RegionalElectionsAddon.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RegionalClientEvents {
    private RegionalClientEvents() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RegionalNationState.clear();
    }
}
