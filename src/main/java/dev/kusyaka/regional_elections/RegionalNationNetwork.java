package dev.kusyaka.regional_elections;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Small network channel for the live nation profile and saved election history. */
public final class RegionalNationNetwork {
    private static final String PROTOCOL = "2";
    private static final Set<String> SUPPORTED_NATIONS = Set.of(
            "UKRAINE", "BELARUS", "RUSSIA", "TURKEY", "FRANCE", "USA", "GERMANY",
            "ITALY", "SPAIN", "POLAND", "CZECHIA", "SLOVAKIA", "ROMANIA", "HUNGARY",
            "BULGARIA", "GREECE", "SERBIA"
    );
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RegionalElectionsAddon.MOD_ID, "nation_sync"),
            () -> PROTOCOL, NetworkRegistry.acceptMissingOr(PROTOCOL::equals),
            NetworkRegistry.acceptMissingOr(PROTOCOL::equals)
    );
    private static boolean registered;

    private RegionalNationNetwork() {}

    public static synchronized void register() {
        if (registered) return;
        CHANNEL.registerMessage(0, NationSnapshot.class,
                NationSnapshot::encode, NationSnapshot::decode, NationSnapshot::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, RequestElectionHistory.class,
                RequestElectionHistory::encode, RequestElectionHistory::decode, RequestElectionHistory::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, ElectionHistorySnapshot.class,
                ElectionHistorySnapshot::encode, ElectionHistorySnapshot::decode, ElectionHistorySnapshot::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        registered = true;
    }

    public static void send(ServerPlayer player, String nation, boolean complete) {
        // The add-on remains optional on either endpoint; never send to a client
        // that does not have this packet channel registered.
        if (!CHANNEL.isRemotePresent(player.connection.connection)) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new NationSnapshot(nation == null ? "" : nation, complete));
    }

    /** Request the latest saved election results when the player opens the map. */
    public static boolean isRemotePresent(Connection connection) {
        return connection != null && CHANNEL.isRemotePresent(connection);
    }

    public static void requestElectionHistory(String nation) {
        CHANNEL.sendToServer(new RequestElectionHistory(nation == null ? "" : nation));
    }

    private record NationSnapshot(String nation, boolean complete) {
        private static void encode(NationSnapshot packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.nation(), 64);
            buffer.writeBoolean(packet.complete());
        }

        private static NationSnapshot decode(FriendlyByteBuf buffer) {
            return new NationSnapshot(buffer.readUtf(64), buffer.readBoolean());
        }

        private static void handle(NationSnapshot packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> RegionalNationState.update(packet.nation(), packet.complete()));
            context.setPacketHandled(true);
        }
    }

    private record RequestElectionHistory(String nation) {
        private static void encode(RequestElectionHistory packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.nation(), 64);
        }

        private static RequestElectionHistory decode(FriendlyByteBuf buffer) {
            return new RequestElectionHistory(buffer.readUtf(64));
        }

        private static void handle(RequestElectionHistory packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            ServerPlayer player = context.getSender();
            context.enqueueWork(() -> {
                if (player == null || !CHANNEL.isRemotePresent(player.connection.connection)) return;
                try {
                    // Keep the add-on independent of Elections Mod's compile-time API.
                    // The main mod owns the world-saved history and provides a viewer-filtered directory.
                    Class<?> calendarType = Class.forName("dev.kusyaka.elections_mod.world.WorldCalendar");
                    String requestedNation = packet.nation() == null ? "" : packet.nation().trim().toUpperCase(java.util.Locale.ROOT);
                    if (!requestedNation.isBlank() && !SUPPORTED_NATIONS.contains(requestedNation)) return;
                    CompoundTag playerProfile = player.getPersistentData().getCompound("elections_mod_profile");
                    String playerNation = playerProfile.getString("nation").trim().toUpperCase(java.util.Locale.ROOT);
                    Object calendar;
                    UUID viewerId;
                    if (!requestedNation.isBlank() && !requestedNation.equals(playerNation)) {
                        // The map may be opened while spectating another country's election.
                        calendar = calendarType.getMethod("get", Level.class, String.class)
                                .invoke(null, player.level(), requestedNation);
                        viewerId = null;
                    } else {
                        calendar = calendarType.getMethod("getForPlayer", ServerPlayer.class).invoke(null, player);
                        viewerId = player.getUUID();
                    }
                    Object value = calendarType.getMethod("partyDirectory", UUID.class).invoke(calendar, viewerId);
                    if (value instanceof CompoundTag directory) {
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                new ElectionHistorySnapshot(requestedNation.isBlank() ? playerNation : requestedNation,
                                        directory.copy()));
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Elections Mod may be absent or have a different API; the map remains usable.
                }
            });
            context.setPacketHandled(true);
        }
    }

    private record ElectionHistorySnapshot(String nation, CompoundTag directory) {
        private static void encode(ElectionHistorySnapshot packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.nation(), 64);
            buffer.writeNbt(packet.directory());
        }

        private static ElectionHistorySnapshot decode(FriendlyByteBuf buffer) {
            String nation = buffer.readUtf(64);
            CompoundTag value = buffer.readNbt();
            return new ElectionHistorySnapshot(nation, value == null ? new CompoundTag() : value);
        }

        private static void handle(ElectionHistorySnapshot packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                try {
                    // Let the map verify that this response still matches the country currently being viewed.
                    Class<?> mapScreen = Class.forName("dev.kusyaka.regional_elections.client.RegionalMapScreen");
                    mapScreen.getMethod("applyHistorySnapshot", String.class, CompoundTag.class)
                            .invoke(null, packet.nation(), packet.directory());
                } catch (ReflectiveOperationException ignored) { }
            });
            context.setPacketHandled(true);
        }
    }
}
