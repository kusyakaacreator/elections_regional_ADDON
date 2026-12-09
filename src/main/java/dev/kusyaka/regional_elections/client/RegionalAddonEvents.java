package dev.kusyaka.regional_elections.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;
import java.util.Comparator;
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
    private static final String PARLIAMENT_SCREEN = "dev.kusyaka.elections_mod.client.ParliamentElectionScreen";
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
        if (isParliamentScreen(screen)) {
            drawExpandedParliamentSeatChart(event);
            return;
        }
        if (isAutonomyScreen(screen) || isReferendumScreen(screen)) {
            drawSpecialMapButton(event);
            return;
        }
        if (!isElectionMenu(screen)) return;

        drawElectionMenuButtons(event);
        if (Util.getMillis() < denialMessageUntil) {
            MenuLayout layout = menuLayout(screen);
            int x = layout.mapX();
            int y = layout.mapY() + 62; // below the main menu's Exit tile
            int w = layout.mapWidth();
            GuiGraphics g = event.getGuiGraphics();
            g.fill(x, y, x + w, y + 30, 0xEE5A2B2B);
            String line1 = isParliamentaryElectionActive() ? "Карта временно недоступна:" : DENIAL_LINE_1;
            String line2 = isParliamentaryElectionActive() ? "идут парламентские выборы." : DENIAL_LINE_2;
            g.drawCenteredString(Minecraft.getInstance().font, line1, x + w / 2, y + 4, 0xFFFFE7D6);
            g.drawCenteredString(Minecraft.getInstance().font, line2, x + w / 2, y + 16, 0xFFFFE7D6);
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

        MenuLayout layout = menuLayout(screen);
        double mouseX = event.getMouseX();
        double mouseY = event.getMouseY();
        if (!layout.autonomyVisible() && inside(mouseX, mouseY, layout.autonomyX(), layout.autonomyY(),
                layout.autonomyWidth(), 30)) {
            // The main mod draws this tile in every country. Hide and disable it
            // when its synchronized autonomy lists are empty for the current nation.
            event.setCanceled(true);
            return;
        }
        if (!inside(mouseX, mouseY, layout.mapX(), layout.mapY(), layout.mapWidth(), 22)) return;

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

    private static void drawElectionMenuButtons(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        MenuLayout layout = menuLayout(screen);
        GuiGraphics g = event.getGuiGraphics();
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        boolean autonomyVisible = layout.autonomyVisible();

        if (!autonomyVisible) {
            // Paint over the main-mod autonomy tile so it is genuinely absent,
            // rather than merely disabled with a dead click target.
            g.fill(layout.autonomyX(), layout.autonomyY(),
                    layout.autonomyX() + layout.autonomyWidth(), layout.autonomyY() + 30, 0xFF101C25);
        } else if (layout.splitAutonomyTile()) {
            // On narrow GUI scales, use the right end of the original wide tile
            // for the map button and keep a visibly separate autonomy area.
            int autonomyRight = layout.mapX() - 5;
            g.fill(layout.autonomyX(), layout.autonomyY(), autonomyRight, layout.autonomyY() + 22, 0xFF1A2C39);
            g.fill(layout.autonomyX(), layout.autonomyY() + 20, autonomyRight, layout.autonomyY() + 22, 0xFF67C6D9);
            String label = "Выборы в автономии";
            g.drawCenteredString(Minecraft.getInstance().font,
                    Minecraft.getInstance().font.plainSubstrByWidth(label, Math.max(36, autonomyRight - layout.autonomyX() - 10)),
                    layout.autonomyX() + (autonomyRight - layout.autonomyX()) / 2,
                    layout.autonomyY() + 7, 0xFFEAF2F5);
        }

        boolean hovered = inside(mouseX, mouseY, layout.mapX(), layout.mapY(), layout.mapWidth(), 22);
        boolean parliamentActive = isParliamentaryElectionActive();
        int color = parliamentActive ? 0xFF343A40 : hovered ? 0xFF2E5666 : 0xFF233E4B;
        g.fill(layout.mapX(), layout.mapY(), layout.mapX() + layout.mapWidth(), layout.mapY() + 22, color);
        g.fill(layout.mapX(), layout.mapY() + 20, layout.mapX() + layout.mapWidth(), layout.mapY() + 22,
                parliamentActive ? 0xFF68727A : 0xFF67C6D9);
        String label = parliamentActive ? "Карта выборов — недоступна" : "Карта выборов →";
        g.drawCenteredString(Minecraft.getInstance().font,
                Minecraft.getInstance().font.plainSubstrByWidth(label, layout.mapWidth() - 8),
                layout.mapX() + layout.mapWidth() / 2, layout.mapY() + 7,
                parliamentActive ? 0xFFB2BAC0 : 0xFFF1F5F7);
    }

    private static MenuLayout menuLayout(Screen screen) {
        int panelHeight = Math.min(292, Math.max(220, screen.height - 12));
        int panelTop = panelTop(screen);
        int cardHeight = panelHeight < 292 ? 96 : 126;
        int autonomyWidth = Math.min(360, Math.max(100, screen.width - 64));
        int autonomyX = (screen.width - autonomyWidth) / 2;
        int autonomyY = panelTop + cardHeight - 8; // cardY + cardHeight - 62
        boolean autonomyVisible = hasAutonomyOptions();
        int mapWidth = Math.min(150, Math.max(96, screen.width - 24));
        int mapX;
        boolean split = false;
        if (!autonomyVisible) {
            mapX = (screen.width - mapWidth) / 2;
        } else {
            int rightSpace = screen.width - (autonomyX + autonomyWidth) - 8;
            int leftSpace = autonomyX - 8;
            if (rightSpace >= 104) {
                mapWidth = Math.min(mapWidth, rightSpace);
                mapX = autonomyX + autonomyWidth + 8;
            } else if (leftSpace >= 104) {
                mapWidth = Math.min(mapWidth, leftSpace);
                mapX = autonomyX - mapWidth - 8;
            } else {
                mapWidth = Math.min(118, Math.max(88, autonomyWidth - 8));
                mapX = autonomyX + autonomyWidth - mapWidth;
                split = true;
            }
        }
        mapX = Math.max(4, Math.min(mapX, screen.width - mapWidth - 4));
        return new MenuLayout(mapX, autonomyY, mapWidth, autonomyX, autonomyY,
                autonomyWidth, autonomyVisible, split);
    }

    private static boolean hasAutonomyOptions() {
        try {
            Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
            if (readStaticBoolean(events, "autonomyElectionActive")) return true;
            Object region = events.getField("autonomyRegion").get(null);
            if (region != null && !String.valueOf(region).isBlank()) return true;
            return hasItems(events, "autonomyCandidates")
                    || hasItems(events, "autonomySwitchableRegions")
                    || hasItems(events, "independentRegions");
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static boolean hasItems(Class<?> type, String fieldName) {
        try {
            Object value = type.getField(fieldName).get(null);
            return value instanceof List<?> list && !list.isEmpty();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private record MenuLayout(int mapX, int mapY, int mapWidth, int autonomyX, int autonomyY,
                              int autonomyWidth, boolean autonomyVisible, boolean splitAutonomyTile) {}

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
                String partyName = partyId;
                try {
                    Object display = events.getMethod("partyDisplayName", String.class).invoke(null, partyId);
                    if (display instanceof Component component) partyName = component.getString();
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
                String partyLine = Component.translatable("election.elections_mod.party", Component.literal(partyName)).getString();
                int partyTextX = panelX + 43;
                int partyTextEnd = partyTextX + Minecraft.getInstance().font.width(partyLine);
                int supportBarX = panelX + panelW - 142;
                int blankStart = Math.min(supportBarX - 2, partyTextEnd + 4);
                int blankEnd = supportBarX - 5;
                int chipCenter = blankEnd - blankStart >= 10 ? (blankStart + blankEnd) / 2
                        : Math.max(partyTextX + 8, supportBarX - 10);
                int chipX = chipCenter - 4;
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
            if (partyId.trim().equalsIgnoreCase(party.getString("id").trim())) {
                return party.contains("parliamentColor") ? Math.floorMod(party.getInt("parliamentColor"), 24) : -1;
            }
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
        return Math.floorMod(key.toLowerCase(java.util.Locale.ROOT).hashCode(), 24);
    }

    private static boolean isParliamentScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(PARLIAMENT_SCREEN);
    }

    /**
     * Repaint the central seat diagram after the main mod renders it. The new
     * panel grows into the 10px gutters on each side, so it does not cover the
     * party cards or their tabs. Seats use the exact 0.7.2 party colour indices.
     */
    private static void drawExpandedParliamentSeatChart(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        try {
            Class<?> events = Class.forName("dev.kusyaka.elections_mod.client.ClientEvents");
            Object value = events.getField("parliamentParties").get(null);
            if (!(value instanceof List<?> parties)) return;
            int totalSeats = Math.max(1, events.getField("parliamentSeats").getInt(null));

            int oldPanelWidth = Math.min(184, Math.max(118, screen.width * 43 / 100));
            int oldPanelX = (screen.width - oldPanelWidth) / 2;
            // The main mod leaves a 12px gutter on each side of its centre panel.
            // Use 10px of each gutter for the larger backdrop, preserving a 2px
            // separation from both party cards even on the compact GUI scales.
            int panelX = Math.max(4, oldPanelX - 10);
            int panelWidth = Math.min(screen.width - 8, oldPanelWidth + 20);
            // Fill the available central column vertically; leave the top title area
            // and bottom controls untouched. This covers the oversized white chart
            // from the base screen without repainting either candidate card.
            int top = 14;
            int bottom = screen.height - 54;
            int panelHeight = Math.max(72, bottom - top);

            GuiGraphics g = event.getGuiGraphics();
            g.fill(panelX, top, panelX + panelWidth, top + panelHeight, 0xF21A2934);
            g.fill(panelX, top, panelX + panelWidth, top + 2, 0xFF4C9BAE);
            g.fill(panelX, top + panelHeight - 1, panelX + panelWidth, top + panelHeight, 0xFF314B5B);
            String heading = "РАСПРЕДЕЛЕНИЕ МЕСТ";
            g.drawCenteredString(Minecraft.getInstance().font, heading,
                    panelX + panelWidth / 2, top + 7, 0xFFB9CDD6);

            List<Object> sorted = new ArrayList<>(parties);
            sorted.sort(Comparator.comparingDouble(RegionalAddonEvents::partySupport).reversed());
            int columns = Math.max(12, Math.min(22, panelWidth / 8));
            int rows = Math.max(1, (totalSeats + columns - 1) / columns);
            int innerX = panelX + 8;
            int innerY = top + 28;
            int innerWidth = Math.max(columns * 7, panelWidth - 16);
            int innerHeight = Math.max(40, panelHeight - 48);
            int pitchX = Math.max(7, innerWidth / columns);
            int pitchY = Math.max(8, Math.min(20, innerHeight / rows));
            int dotSize = Math.max(5, Math.min(8, Math.min(pitchX - 1, pitchY - 2)));

            int seat = 0;
            for (Object party : sorted) {
                String partyId = invokeString(party, "partyId");
                int colorIndex = invokeInt(party, "colorIndex", 0);
                int color = mainPartyColor(partyId, colorIndex);
                int partySeats = Math.max(0, invokeInt(party, "seats", 0));
                for (int i = 0; i < partySeats && seat < totalSeats; i++, seat++) {
                    int col = seat % columns;
                    int row = seat / columns;
                    int px = innerX + col * pitchX;
                    int py = innerY + row * pitchY;
                    g.fill(px, py, px + dotSize, py + dotSize, color);
                }
            }
            while (seat < totalSeats) {
                int col = seat % columns;
                int row = seat / columns;
                int px = innerX + col * pitchX;
                int py = innerY + row * pitchY;
                g.fill(px, py, px + dotSize, py + dotSize, 0xFF596874);
                seat++;
            }
            String footer = totalSeats + " мест";
            g.drawCenteredString(Minecraft.getInstance().font, footer,
                    panelX + panelWidth / 2, top + panelHeight - 12, 0xFF8EA4B0);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Keep the original main-mod parliament chart if its fields change.
        }
    }

    private static double partySupport(Object party) {
        try {
            Object value = party.getClass().getMethod("support").invoke(party);
            return value instanceof Number number ? number.doubleValue() : 0.0D;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return 0.0D; }
    }

    private static String invokeString(Object target, String method) {
        try {
            Object value = target.getClass().getMethod(method).invoke(target);
            return value == null ? "" : String.valueOf(value);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return ""; }
    }

    private static int invokeInt(Object target, String method, int fallback) {
        try {
            Object value = target.getClass().getMethod(method).invoke(target);
            return value instanceof Number number ? number.intValue() : fallback;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return fallback; }
    }

    private static boolean isElectionScreen(Screen screen) {
        return screen != null && screen.getClass().getName().equals(ELECTION_SCREEN);
    }

    private static void drawSpecialMapButton(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        SpecialButtonRect rect = specialButtonRect(screen);
        boolean hovered = inside(event.getMouseX(), event.getMouseY(), rect.x(), rect.y(), rect.width(), rect.height());
        String label = isAutonomyScreen(screen) ? "Карта автономии →" : "Карта референдума →";
        GuiGraphics g = event.getGuiGraphics();
        g.fill(rect.x(), rect.y(), rect.x() + rect.width(), rect.y() + rect.height(), hovered ? 0xFF2E5666 : 0xFF233E4B);
        g.fill(rect.x(), rect.y() + rect.height() - 2, rect.x() + rect.width(), rect.y() + rect.height(), 0xFF67C6D9);
        g.drawCenteredString(Minecraft.getInstance().font,
                Minecraft.getInstance().font.plainSubstrByWidth(label, rect.width() - 8),
                rect.x() + rect.width() / 2, rect.y() + 5, 0xFFF1F5F7);
    }

    private static SpecialButtonRect specialButtonRect(Screen screen) {
        int exitY = screen.height - 29;
        try {
            java.lang.reflect.Method topMethod = screen.getClass().getDeclaredMethod("panelTop");
            java.lang.reflect.Method heightMethod = screen.getClass().getDeclaredMethod("panelHeight");
            topMethod.setAccessible(true);
            heightMethod.setAccessible(true);
            int top = ((Number) topMethod.invoke(screen)).intValue();
            int panelHeight = ((Number) heightMethod.invoke(screen)).intValue();
            exitY = top + panelHeight - 21;
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        int width = Math.min(150, Math.max(112, screen.width / 3));
        int x = screen.width / 2 + 68; // right beside the main mod's 120px Exit button
        if (x + width > screen.width - 8) x = screen.width / 2 - 60 - 8 - width;
        x = Math.max(4, Math.min(x, screen.width - width - 4));
        return new SpecialButtonRect(x, exitY, width, 18);
    }

    private static boolean specialButtonClicked(Screen screen, double mouseX, double mouseY) {
        SpecialButtonRect rect = specialButtonRect(screen);
        return inside(mouseX, mouseY, rect.x(), rect.y(), rect.width(), rect.height());
    }

    private record SpecialButtonRect(int x, int y, int width, int height) {}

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

    private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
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
            int panelHeight = Math.min(292, Math.max(220, screen.height - 12));
            double progress = Math.min(1.0D, age / 14.0D);
            return screen.height - (int) (panelHeight * progress);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return screen.height - Math.min(292, Math.max(220, screen.height - 12));
        }
    }
}
