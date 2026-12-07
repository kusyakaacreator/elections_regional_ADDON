package dev.kusyaka.regional_elections;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** Small server-to-client channel used to keep the map bound to the live world profile. */
public final class RegionalNationNetwork {
    private static final String PROTOCOL = "1";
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
                NetworkDirection.PLAY_TO_CLIENT);
        registered = true;
    }

    public static void send(ServerPlayer player, String nation, boolean complete) {
        // The add-on remains optional on either endpoint; never send to a client
        // that does not have this packet channel registered.
        if (!CHANNEL.isRemotePresent(player.connection.connection)) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new NationSnapshot(nation == null ? "" : nation, complete));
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
}
