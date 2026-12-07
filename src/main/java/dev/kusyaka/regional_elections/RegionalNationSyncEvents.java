package dev.kusyaka.regional_elections;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Reads Elections Mod's authoritative server-side player profile and syncs only on changes. */
@Mod.EventBusSubscriber(modid = RegionalElectionsAddon.MOD_ID,
        value = {Dist.CLIENT, Dist.DEDICATED_SERVER}, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RegionalNationSyncEvents {
    private static final Map<UUID, Snapshot> LAST_SENT = new HashMap<>();

    private RegionalNationSyncEvents() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER
                || !(event.player instanceof ServerPlayer player)) return;

        CompoundTag profile = player.getPersistentData().getCompound("elections_mod_profile");
        boolean complete = profile.getBoolean("complete");
        String nation = complete ? profile.getString("nation").trim() : "";
        Snapshot current = new Snapshot(complete, nation);
        Snapshot previous = LAST_SENT.put(player.getUUID(), current);
        if (!current.equals(previous)) {
            RegionalNationNetwork.send(player, nation, complete);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT.remove(player.getUUID());
        }
    }

    private record Snapshot(boolean complete, String nation) {}
}
