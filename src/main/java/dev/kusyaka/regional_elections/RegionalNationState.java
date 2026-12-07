package dev.kusyaka.regional_elections;

import java.util.Locale;

/** Client-visible snapshot of the nation selected in the active Elections Mod world profile. */
public final class RegionalNationState {
    private static volatile String nation = "";
    private static volatile boolean profileComplete;
    private static volatile boolean received;

    private RegionalNationState() {}

    public static void update(String value, boolean complete) {
        nation = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        profileComplete = complete;
        received = true;
    }

    public static String nation() {
        return nation;
    }

    public static boolean profileComplete() {
        return profileComplete;
    }

    public static boolean hasReceived() {
        return received;
    }

    public static void clear() {
        nation = "";
        profileComplete = false;
        received = false;
    }
}
