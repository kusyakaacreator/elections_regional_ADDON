package dev.kusyaka.regional_elections.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;

@Mod.EventBusSubscriber(modid = "regional_elections", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RegionalAddonEvents {
    private static final String ELECTION_MENU = "dev.kusyaka.elections_mod.client.ElectionsMenuScreen";
    private static final String ELECTION_SCREEN = "dev.kusyaka.elections_mod.client.ElectionScreen";
    private static final Map<String, Integer> FALLBACK_PARTY_COLORS = new HashMap<>();
    private static final String AUTONOMY_SCREEN = "dev.kusyaka.elections_mod.client.AutonomyElectionScreen";
    private static final String REFERENDUM_SCREEN = "dev.kusyaka.elections_mod.client.ReferendumScreen";
    private static final Component BUTTON_TEXT = Component.literal("Карта выборов  →");
    private static final String DENIAL_LINE_1 = "Вы не можете посмотреть карту,";
    private static final String DENIAL_LINE_2 = "пока не проведёте выборы.";
    private static long denialMessageUntil;

    private RegionalAddonEvents() {}

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (isElectionScreen(screen)) {
            drawMainElectionPartyColors(event);
            return;
        }
        if (isAutonomyScreen(screen) || isReferendumScreen(screen)) {
            drawSpecialMapButton(event);
            return;
        }
        if (!isElectionMenu(screen)) return;

        int buttonWidth = Math.max(80, Math.min(250, screen.width - 24));
        int x = (screen.width - buttonWidth) / 2;
        int y = panelTop(screen) + 225;
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        boolean hovered = mouseX >= x && mouseX <= x + buttonWidth && mouseY >= y && mouseY <= y + 20;
        boolean parliamentActive = isParliamentaryElectionActive();

        GuiGraphics g = event.getGuiGraphics();
        g.fill(x, y, x + buttonWidth, y + 20, parliamentActive ? 0xFF343A40 : hovered ? 0xFF2E5666 : 0xFF233E4B);
        g.fill(x, y + 18, x + buttonWidth, y + 20, parliamentActive ? 0xFF68727A : 0xFF67C6D9);
        Component label = parliamentActive ? Component.literal("Карта выборов — недоступна во время выборов в парламент") : BUTTON_TEXT;
        g.drawCenteredString(Minecraft.getInstance().font, Minecraft.getInstance().font.plainSubstrByWidth(label.getString(), buttonWidth - 8), screen.width / 2, y + 6, parliamentActive ? 0xFFB2BAC0 : 0xFFF1F5F7);

        if (Util.getMillis() < denialMessageUntil) {
            int warningY = y + 25;
            g.fill(x, warningY, x + buttonWidth, warningY + 30, 0xEE5A2B2B);
            String line1 = isParliamentaryElectionActive() ? "Карта временно недоступна:" : DENIAL_LINE_1;
            String line2 = isParliamentaryElectionActive() ? "идут парламентские выборы." : DENIAL_LINE_2;
            g.drawCenteredString(Minecraft.getInstance().font, line1,
                    screen.width / 2, warningY + 4, 0xFFFFE7D6);
            g.drawCenteredString(Minecraft.getInstance().font, line2,
                    screen.width / 2, warningY + 16, 0xFFFFE7D6);
        }
    }

    @SubscribeEvent
    public static void onMouseButtonPressed(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (event.getButton() != 0) return;
        if (isAutonomyScreen(screen) || isReferendumScreen(screen)) {
            if (specialButtonClicked(screen, event.getMouseX(), event.getMouseY())) {
                event.setCanceled(true);
                openSpecialMap(screen);
            }
            return;
        }
        if (!isElectionMenu(screen)) return;

        int buttonWidth = Math.max(80, Math.min(250, screen.width - 24));
        int x = (screen.width - buttonWidth) / 2;
        int y = panelTop(screen) + 225;
        double mouseX = event.getMouseX();
        double mouseY = event.getMouseY();
        if (mouseX < x || mouseX > x + buttonWidth || mouseY < y || mouseY > y + 20) return;

        event.setCanceled(true);
        if (isParliamentaryElectionActive()) {
            denialMessageUntil = Util.getMillis() + 4_000L;
            return;
        }
        if (!hasElectionAccess(screen)) {
            denialMessageUntil = Util.getMillis() + 4_000L;
            return;
        }
        denialMessageUntil = 0L;
        Minecraft.getInstance().setScreen(new RegionalMapScreen(screen));
    }



    /** Draw the main-mod party palette chip before each candidate's party label. */
    private static void drawMainElectionPartyColors(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        try {
            Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
            Object value = events.getField("candidates").get(null);
            if (!(value instanceof List<?> candidates) || candidates.isEmpty()) return;
            Object dir = events.getField("partyDirectory").get(null);
            CompoundTag directory = dir instanceof CompoundTag tag ? tag : new CompoundTag();
            int age = readScreenInt(screen, "age", 0);
            int scroll = readScreenInt(screen, "scrollOffset", 0);

            int panelW = Math.max(320, Math.min(screen.width - 32, screen.width * 88 / 100));
            int panelH = Math.max(216, Math.min(screen.height - 24, screen.height * 78 / 100));
            int panelX = (screen.width - panelW) / 2;
            int panelY = (screen.height - panelH) / 2;
            int listTop = panelY + 36;
            int visible = Math.min(6, candidates.size());
            int listBottom = panelY + panelH - 22;
            int rowHeight = visible == 0 ? 0 : Math.max(1, (listBottom - listTop) / visible);
            int labelHeight = Math.max(8, Math.min(11, (rowHeight - 2) / 3));
            int maxScroll = Math.max(0, candidates.size() - visible);
            scroll = Math.max(0, Math.min(maxScroll, scroll));

            GuiGraphics g = event.getGuiGraphics();
            for (int visibleIndex = 0; visibleIndex < visible; visibleIndex++) {
                Object candidate = candidates.get(visibleIndex + scroll);
                String partyId = String.valueOf(candidate.getClass().getMethod("party").invoke(candidate));
                if (partyId.isBlank() || partyId.equals("null")) continue;
                int colorIndex = partyColorIndex(directory, partyId);
                int color = mainPartyColor(partyId, colorIndex);
                int rowY = listTop + visibleIndex * rowHeight;
                int labelY = rowY + Math.max(0, (rowHeight - 3 * labelHeight) / 2);
                int partyY = labelY + 2 * labelHeight;
                int chipX = panelX + 34;
                int chipY = partyY + 2;
                g.fill(chipX, chipY, chipX + 8, chipY + 8, 0xFFE8EDF0);
                g.fill(chipX + 1, chipY + 1, chipX + 7, chipY + 7, color);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Keep the original Elections Mod screen fully functional if its UI changes.
        }
    }

    private static int readScreenInt(Screen screen, String name, int fallback) {
        try {
            java.lang.reflect.Field field = screen.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.getInt(screen);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return fallback; }
    }

    private static int partyColorIndex(CompoundTag directory, String partyId) {
        ListTag parties = directory.getList("parties", 10);
        for (int i = 0; i < parties.size(); i++) {
            CompoundTag party = parties.getCompound(i);
            if (partyId.equals(party.getString("id"))) return party.getInt("parliamentColor");
        }
        return -1;
    }

    private static int mainPartyColor(String partyId, int colorIndex) {
        String key = partyId.toLowerCase(java.util.Locale.ROOT);
        int index = colorIndex;
        if (index < 0) index = fallbackPartyColorIndex(key);
        try {
            Class<?> palette = Class.forName("dev.kusyaka.elections_mod.data.ParliamentColors");
            Object color = palette.getMethod("color", int.class).invoke(null, index);
            if (color instanceof Number number) return number.intValue() | 0xFF000000;
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        return 0xFF9AA7B5;
    }

    private static int fallbackPartyColorIndex(String key) {
        Integer existing = FALLBACK_PARTY_COLORS.get(key);
        if (existing != null) return existing;
        boolean[] used = new boolean[24];
        for (int assigned : FALLBACK_PARTY_COLORS.values()) used[Math.floorMod(assigned, used.length)] = true;
        int start = Math.floorMod(key.hashCode(), used.length);
        for (int offset = 0; offset < used.length; offset++) {
            int candidate = (start + offset) % used.length;
            if (!used[candidate]) {
                FALLBACK_PARTY_COLORS.put(key, candidate);
                return candidate;
            }
        }
        return start;
    }

    private static boolean isElectionScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(ELECTION_SCREEN);
    }

    private static void drawSpecialMapButton(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        int buttonWidth = 150;
        int x = (screen.width - buttonWidth) / 2;
        int y = screen.height - 38;
        boolean hovered = event.getMouseX() >= x && event.getMouseX() <= x + buttonWidth
                && event.getMouseY() >= y && event.getMouseY() <= y + 22;
        String label = isAutonomyScreen(screen) ? "Карта автономии →" : "Карта референдума →";
        GuiGraphics g = event.getGuiGraphics();
        g.fill(x, y, x + buttonWidth, y + 22, hovered ? 0xFF2E5666 : 0xFF233E4B);
        g.fill(x, y + 20, x + buttonWidth, y + 22, 0xFF67C6D9);
        g.drawCenteredString(Minecraft.getInstance().font, label, screen.width / 2, y + 7, 0xFFF1F5F7);
    }

    private static boolean specialButtonClicked(Screen screen, double mouseX, double mouseY) {
        int x = (screen.width - 150) / 2;
        int y = screen.height - 38;
        return mouseX >= x && mouseX <= x + 150 && mouseY >= y && mouseY <= y + 22;
    }

    private static void openSpecialMap(Screen parent) {
        String mode = isAutonomyScreen(parent) ? "autonomy" : "referendum";
        String region = "";
        try {
            if (mode.equals("autonomy")) {
                Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
                Object value = events.getField("autonomyRegion").get(null);
                if (value != null) region = String.valueOf(value);
            } else {
                java.lang.reflect.Field field = parent.getClass().getDeclaredField("region");
                field.setAccessible(true);
                Object value = field.get(parent);
                if (value != null) region = String.valueOf(value);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        if (region.isBlank()) return;
        Minecraft.getInstance().setScreen(new RegionalMapScreen(parent, mode, region));
    }

    private static boolean isAutonomyScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(AUTONOMY_SCREEN);
    }

    private static boolean isReferendumScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(REFERENDUM_SCREEN);
    }

    /**
     * The button is always shown. Access is checked only after it is clicked,
     * so players get an on-screen explanation before the first election.
     * Spectators may open another country's live campaign and saved results
     * remain available after a campaign has ended.
     */
    private static boolean hasElectionAccess(Screen screen) {
        try {
            Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
            if (readStaticBoolean(events, "parliamentaryElectionActive")) return false;
            if (readStaticBoolean(events, "electionActive") || readStaticBoolean(events, "spectatingElection")) return true;
            Object directory = events.getField("partyDirectory").get(null);
            if (directory instanceof net.minecraft.nbt.CompoundTag tag) {
                return !tag.getString("latestPresidentialDate").isBlank()
                        || !tag.getString("latestParliamentaryDate").isBlank()
                        || !tag.getList("candidateHistory", 10).isEmpty()
                        || !tag.getList("parliamentaryResults", 10).isEmpty();
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Safe when the compatible main mod is not loaded.
        }
        return false;
    }

    private static boolean isParliamentaryElectionActive() {
        try {
            Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
            return readStaticBoolean(events, "parliamentaryElectionActive");
        } catch (ReflectiveOperationException | RuntimeException ignored) {
    return false;
}
    }

    private static boolean readStaticBoolean(Class<?> type, String fieldName) {
        try {
            Object value = type.getField(fieldName).get(null);
            return value instanceof Boolean flag && flag;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isElectionMenu(Screen screen) {
        return screen != null && screen.getClass().getName().equals(ELECTION_MENU);
    }

    /** Follow the main mod's bottom-sheet animation so the add-on button moves with it. */
    private static int panelTop(Screen screen) {
        try {
            Field ageField = screen.getClass().getDeclaredField("age");
            ageField.setAccessible(true);
            int age = ageField.getInt(screen);
            double progress = Math.min(1.0D, age / 14.0D);
            return screen.height - (int) (292 * progress);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return screen.height - 292;
        }
    }
}
