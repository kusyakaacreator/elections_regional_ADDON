package dev.kusyaka.regional_elections.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** Shared Elections Mod party-colour lookup for candidate cards and map markers. */
public final class PartyColorUtil {
    private static final int[] FALLBACK_COLORS = {
            0xFF4EA5D9, 0xFFE16A6A, 0xFF70B77E, 0xFFB18BD2,
            0xFFE1B85A, 0xFF56B8AE, 0xFFCE83B5, 0xFF9AA7B5,
            0xFFE58B4C, 0xFF8799E3, 0xFFB5A642, 0xFF6FA1A1,
            0xFF5C78B8, 0xFFB85C5C, 0xFF62A68A, 0xFF9B6BC1,
            0xFFD08B35, 0xFF3F9CA6, 0xFFCA6E91, 0xFF7D8B4A,
            0xFF5B8CBA, 0xFFAC7945, 0xFF668B55, 0xFF8D6F9D
    };

    private PartyColorUtil() {}

    public static int colorForParty(CompoundTag directory, String partyId) {
        // Elections Mod 0.7.5 exposes this exact resolver publicly. Use it first so
        // candidate labels, city markers, region fills and the main mod's own UI
        // follow precisely the same party lookup and fallback rules.
        if (partyId != null) {
            try {
                Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
                Object value = events.getMethod("partyColor", String.class).invoke(null, partyId.trim());
                if (value instanceof Number number) return number.intValue() | 0xFF000000;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Continue with the directory + palette fallback for older or changed APIs.
            }
        }

        int index = colorIndex(directory, partyId);
        if (index < 0) {
            String key = partyId == null ? "" : partyId.trim().toLowerCase(java.util.Locale.ROOT);
            index = Math.floorMod(key.hashCode(), FALLBACK_COLORS.length);
        }
        return colorForIndex(index);
    }

    public static int colorForIndex(int index) {
        int safeIndex = Math.floorMod(index, FALLBACK_COLORS.length);
        try {
            Class<?> palette = Class.forName("dev.kusyaka.elections_mod.data.ParliamentColors");
            Object color = palette.getMethod("color", int.class).invoke(null, safeIndex);
            if (color instanceof Number number) return number.intValue() | 0xFF000000;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The embedded fallback palette is aligned with the Elections Mod palette.
        }
        return FALLBACK_COLORS[safeIndex];
    }

    public static int colorIndex(CompoundTag directory, String partyId) {
        if (directory == null || partyId == null || partyId.isBlank()) return -1;
        ListTag parties = directory.getList("parties", 10);
        String requested = partyId.trim();
        for (int i = 0; i < parties.size(); i++) {
            CompoundTag party = parties.getCompound(i);
            if (requested.equalsIgnoreCase(party.getString("id").trim())
                    && party.contains("parliamentColor")) {
                return Math.floorMod(party.getInt("parliamentColor"), FALLBACK_COLORS.length);
            }
        }
        return -1;
    }
}
