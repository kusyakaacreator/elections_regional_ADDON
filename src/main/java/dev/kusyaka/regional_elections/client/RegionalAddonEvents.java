package dev.kusyaka.regional_elections.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;

@Mod.EventBusSubscriber(modid = "regional_elections", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RegionalAddonEvents {
    private static final String ELECTION_MENU = "dev.kusyaka.elections_mod.client.ElectionsMenuScreen";
    private static final Component BUTTON_TEXT = Component.literal("Карта выборов  →");
    private static final String DENIAL_LINE_1 = "Вы не можете посмотреть карту,";
    private static final String DENIAL_LINE_2 = "пока не проведёте выборы.";
    private static long denialMessageUntil;

    private RegionalAddonEvents() {}

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!isElectionMenu(screen)) return;

        int buttonWidth = Math.max(80, Math.min(250, screen.width - 24));
        int x = (screen.width - buttonWidth) / 2;
        int y = panelTop(screen) + 225;
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        boolean hovered = mouseX >= x && mouseX <= x + buttonWidth && mouseY >= y && mouseY <= y + 20;

        GuiGraphics g = event.getGuiGraphics();
        g.fill(x, y, x + buttonWidth, y + 20, hovered ? 0xFF2E5666 : 0xFF233E4B);
        g.fill(x, y + 18, x + buttonWidth, y + 20, 0xFF67C6D9);
        g.drawCenteredString(Minecraft.getInstance().font, BUTTON_TEXT, screen.width / 2, y + 6, 0xFFF1F5F7);

        if (Util.getMillis() < denialMessageUntil) {
            int warningY = y + 25;
            g.fill(x, warningY, x + buttonWidth, warningY + 30, 0xEE5A2B2B);
            g.drawCenteredString(Minecraft.getInstance().font, DENIAL_LINE_1,
                    screen.width / 2, warningY + 4, 0xFFFFE7D6);
            g.drawCenteredString(Minecraft.getInstance().font, DENIAL_LINE_2,
                    screen.width / 2, warningY + 16, 0xFFFFE7D6);
        }
    }

    @SubscribeEvent
    public static void onMouseButtonPressed(ScreenEvent.MouseButtonPressed.Pre event) {
        Screen screen = event.getScreen();
        if (!isElectionMenu(screen) || event.getButton() != 0) return;

        int buttonWidth = Math.max(80, Math.min(250, screen.width - 24));
        int x = (screen.width - buttonWidth) / 2;
        int y = panelTop(screen) + 225;
        double mouseX = event.getMouseX();
        double mouseY = event.getMouseY();
        if (mouseX < x || mouseX > x + buttonWidth || mouseY < y || mouseY > y + 20) return;

        event.setCanceled(true);
        if (!hasElectionAccess(screen)) {
            denialMessageUntil = Util.getMillis() + 4_000L;
            return;
        }
        denialMessageUntil = 0L;
        Minecraft.getInstance().setScreen(new RegionalMapScreen(screen));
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
            if (readStaticBoolean(events, "electionActive")
                    || readStaticBoolean(events, "parliamentaryElectionActive")
                    || readStaticBoolean(events, "spectatingElection")) {
                return true;
            }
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
