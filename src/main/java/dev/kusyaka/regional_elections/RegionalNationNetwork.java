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
    private static final String PROTOCOL = "3";
    private static final Set<String> SUPPORTED_NATIONS = Set.of(
            "UKRAINE", "BELARUS", "RUSSIA", "TURKEY", "FRANCE", "USA", "GERMANY",
            "ITALY", "SPAIN", "POLAND", "CZECHIA", "SLOVAKIA", "ROMANIA", "HUNGARY",
            "BULGARIA", "GREECE", "SERBIA", "ALBANIA", "SLOVENIA", "CROATIA",
            "ESTONIA", "LITHUANIA", "MOLDOVA", "ISRAEL", "CYPRUS", "GEORGIA", "ARMENIA",
            "KAZAKHSTAN", "AUSTRALIA", "LATVIA", "BOSNIA_HERZEGOVINA", "UNITED_KINGDOM",
            "DENMARK", "AZERBAIJAN", "MONTENEGRO", "YUGOSLAVIA", "CANADA", "PAPUA_NEW_GUINEA"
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
        CHANNEL.registerMessage(3, RequestSpecialSnapshot.class,
                RequestSpecialSnapshot::encode, RequestSpecialSnapshot::decode, RequestSpecialSnapshot::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, SpecialSnapshot.class,
                SpecialSnapshot::encode, SpecialSnapshot::decode, SpecialSnapshot::handle,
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

    /** Request authoritative autonomy or referendum state for the active map. */
    public static void requestSpecialSnapshot(String mode, String region, String nation) {
        if (mode == null || region == null || nation == null) return;
        CHANNEL.sendToServer(new RequestSpecialSnapshot(mode, region, nation));
    }

    private static Object readField(Object target, String name) {
        if (target == null) return null;
        try {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    private static int numberField(Object target, String name) {
        Object value = readField(target, name);
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static boolean booleanField(Object target, String name) {
        Object value = readField(target, name);
        return value instanceof Boolean flag && flag;
    }

    private static String stringField(Object target, String name) {
        Object value = readField(target, name);
        return value == null ? "" : String.valueOf(value);
    }

    private static int daysBetween(Object start, Object end) {
        if (start instanceof java.time.LocalDate from && end instanceof java.time.LocalDate to) {
            return (int) Math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(from, to));
        }
        return 0;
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

    private record RequestSpecialSnapshot(String mode, String region, String nation) {
        private static void encode(RequestSpecialSnapshot packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.mode(), 24);
            buffer.writeUtf(packet.region(), 64);
            buffer.writeUtf(packet.nation(), 64);
        }

        private static RequestSpecialSnapshot decode(FriendlyByteBuf buffer) {
            return new RequestSpecialSnapshot(buffer.readUtf(24), buffer.readUtf(64), buffer.readUtf(64));
        }

        private static void handle(RequestSpecialSnapshot packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            ServerPlayer player = context.getSender();
            context.enqueueWork(() -> {
                if (player == null || !CHANNEL.isRemotePresent(player.connection.connection)) return;
                String mode = packet.mode().toLowerCase(java.util.Locale.ROOT);
                if (!mode.equals("autonomy") && !mode.equals("referendum")) return;
                if (!SUPPORTED_NATIONS.contains(packet.nation().toUpperCase(java.util.Locale.ROOT))) return;
                try {
                    Class<?> calendarType = Class.forName("dev.kusyaka.elections_mod.world.WorldCalendar");
                    Object calendar = calendarType.getMethod("get", Level.class, String.class)
                            .invoke(null, player.level(), packet.nation().toUpperCase(java.util.Locale.ROOT));
                    CompoundTag payload = new CompoundTag();
                    payload.putString("region", packet.region());
                    payload.putString("nation", packet.nation());
                    Object currentDate = calendarType.getMethod("currentDate").invoke(calendar);
                    if (currentDate instanceof java.time.LocalDate date) payload.putString("currentDate", date.toString());

                    if (mode.equals("autonomy")) {
                        String actualRegion = stringField(calendar, "autonomyRegion");
                        boolean active = booleanField(calendar, "autonomyElectionActive");
                        Object endDate = readField(calendar, "autonomyElectionEndDate");
                        boolean matchesRegion = actualRegion.equalsIgnoreCase(packet.region());
                        payload.putBoolean("active", active);
                        payload.putBoolean("hasData", matchesRegion && !actualRegion.isBlank());
                        payload.putString("actualRegion", actualRegion);
                        payload.putInt("daysRemaining", daysBetween(currentDate, endDate));
                        Object candidates = readField(calendar, "autonomyCandidates");
                        if (matchesRegion && candidates instanceof java.util.List<?> list) {
                            net.minecraft.nbt.ListTag nbt = new net.minecraft.nbt.ListTag();
                            for (Object item : list) if (item instanceof CompoundTag tag) nbt.add(tag.copy());
                            payload.put("candidates", nbt);
                        }
                        payload.putString("lastWinner", stringField(calendar, "autonomyLastWinner"));
                        payload.putInt("lastWinnerSupport", numberField(calendar, "autonomyLastWinnerSupport"));
                    } else {
                        String actualRegion = stringField(calendar, "separatistReferendumRegion");
                        boolean active = booleanField(calendar, "separatistReferendumActive");
                        boolean resolved = booleanField(calendar, "separatistReferendumResolved");
                        int base = numberField(calendar, "separatistReferendumBaseUnity");
                        int unity = numberField(calendar, "separatistReferendumUnityBonus");
                        int independence = numberField(calendar, "separatistReferendumIndependenceBonus");
                        int governmentShare = 50;
                        try {
                            Class<?> math = Class.forName("dev.kusyaka.elections_mod.world.ReferendumMath");
                            governmentShare = ((Number) math.getMethod("governmentShare", int.class, int.class, int.class)
                                    .invoke(null, base, unity, independence)).intValue();
                        } catch (ReflectiveOperationException ignored) { }
                        Object closeDate = readField(calendar, "separatistReferendumCloseDate");
                        payload.putString("actualRegion", actualRegion);
                        payload.putBoolean("active", active);
                        payload.putBoolean("resolved", resolved);
                        payload.putBoolean("hasData", actualRegion.equalsIgnoreCase(packet.region())
                                && !actualRegion.isBlank() && (active || resolved));
                        payload.putInt("governmentShare", governmentShare);
                        payload.putInt("independenceShare", 100 - governmentShare);
                        payload.putInt("daysRemaining", daysBetween(currentDate, closeDate));
                    }
                    CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                            new SpecialSnapshot(mode, packet.region(), packet.nation(), payload));
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // If the main-mod internals change, the special map remains unavailable rather than inventing results.
                }
            });
            context.setPacketHandled(true);
        }
    }

    private record SpecialSnapshot(String mode, String region, String nation, CompoundTag payload) {
        private static void encode(SpecialSnapshot packet, FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.mode(), 24);
            buffer.writeUtf(packet.region(), 64);
            buffer.writeUtf(packet.nation(), 64);
            buffer.writeNbt(packet.payload());
        }

        private static SpecialSnapshot decode(FriendlyByteBuf buffer) {
            String mode = buffer.readUtf(24);
            String region = buffer.readUtf(64);
            String nation = buffer.readUtf(64);
            CompoundTag payload = buffer.readNbt();
            return new SpecialSnapshot(mode, region, nation, payload == null ? new CompoundTag() : payload);
        }

        private static void handle(SpecialSnapshot packet, Supplier<NetworkEvent.Context> contextSupplier) {
            NetworkEvent.Context context = contextSupplier.get();
            context.enqueueWork(() -> {
                try {
                    Class<?> mapScreen = Class.forName("dev.kusyaka.regional_elections.client.RegionalMapScreen");
                    mapScreen.getMethod("applySpecialSnapshot", String.class, String.class, CompoundTag.class)
                            .invoke(null, packet.mode(), packet.region(), packet.payload());
                } catch (ReflectiveOperationException ignored) { }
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
