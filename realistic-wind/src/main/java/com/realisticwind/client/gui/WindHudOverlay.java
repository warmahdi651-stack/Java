package com.realisticwind.client.gui;

import com.realisticwind.client.ClientWindState;
import com.realisticwind.config.WindClientConfig;
import com.realisticwind.weather.WindStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Optional minimal top-left wind indicator badge showing relative wind arrow, compass heading,
 * stage name, and speed in km/h (off by default; toggle in Config or via /windhud).
 */
public class WindHudOverlay {
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    @SubscribeEvent
    public void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
        if (!WindClientConfig.ENABLE_HUD.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || mc.options.renderDebug) return;
        if (!mc.level.dimensionType().hasSkyLight() || mc.level.dimensionType().hasCeiling()) return;

        float pt = event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        float angle = ClientWindState.getAngle(pt);
        int kmh = WindStage.toKmh(spd);
        String compass = WindStage.compassLabel(angle);

        // Compute relative arrow pointing in the direction the wind blows compared to player facing
        float windYawDeg = (float) Math.toDegrees(angle) - 90.0F;
        float relDeg = Mth.wrapDegrees(windYawDeg - mc.player.getViewYRot(pt));
        int arrowIdx = (Math.round(((relDeg % 360.0F) + 360.0F) / 45.0F)) & 7;
        String arrow = ARROWS[arrowIdx];

        Component stageText = Component.translatable(ClientWindState.getStage().translationKey());
        String line = arrow + " " + compass + "  " + kmh + " km/h";

        Font font = mc.font;
        int w1 = font.width(line);
        int w2 = font.width(stageText);
        int boxW = Math.max(w1, w2) + 12;
        int boxH = 24;
        int x = 6;
        int y = 6;

        GuiGraphics gg = event.getGuiGraphics();
        gg.fill(x, y, x + boxW, y + boxH, 0x88101C28);
        gg.renderOutline(x, y, boxW, boxH, 0xAA6CB4EE);
        gg.drawString(font, line, x + 6, y + 3, 0xFFE6F4FF, true);
        gg.drawString(font, stageText, x + 6, y + 13, 0xFFA3D2F5, false);
    }
}
