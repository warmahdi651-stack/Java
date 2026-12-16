package com.realisticwind.client.gui;

import com.realisticwind.config.WindClientConfig;
import com.realisticwind.config.WindCommonConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Responsive two-tab in-game settings screen accessible from Forge's Mods -> Config button.
 * Adapts smoothly to both desktop monitors and compact/high-GUI-scale screens.
 */
public class WindConfigScreen extends Screen {
    private static final float[] VOLUME_STEPS = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F, 1.25F, 1.5F, 2.0F};

    private final Screen parent;
    private int activeTab = 0;

    public WindConfigScreen(Screen parent) {
        super(Component.translatable("realisticwind.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int gap = 8;
        int colW = Math.max(128, Math.min(184, (this.width - gap - 16) / 2));
        int leftX = this.width / 2 - colW - gap / 2;
        int rightX = this.width / 2 + gap / 2;
        boolean compact = this.height < 240;
        boolean canEditWorld = this.minecraft == null || this.minecraft.level == null || this.minecraft.isLocalServer();

        int tabY = compact ? 28 : 34;
        Button t0 = Button.builder(Component.translatable("realisticwind.config.tab_visuals"), b -> {
            if (this.activeTab != 0) {
                this.activeTab = 0;
                this.rebuildWidgets();
            }
        }).bounds(leftX, tabY, colW, 20).build();
        t0.active = this.activeTab != 0;
        this.addRenderableWidget(t0);

        Button t1 = Button.builder(Component.translatable("realisticwind.config.tab_audio_world"), b -> {
            if (this.activeTab != 1) {
                this.activeTab = 1;
                this.rebuildWidgets();
            }
        }).bounds(rightX, tabY, colW, 20).build();
        t1.active = this.activeTab != 1;
        this.addRenderableWidget(t1);

        int y = tabY + (compact ? 25 : 28);
        int row = compact ? 22 : 24;

        if (this.activeTab == 0) {
            addToggle(leftX, y, colW, "realisticwind.config.streaks", WindClientConfig.ENABLE_WIND_STREAKS, true);
            addToggle(rightX, y, colW, "realisticwind.config.particles", WindClientConfig.ENABLE_PARTICLES, true);
            y += row;

            addToggle(leftX, y, colW, "realisticwind.config.sand_blizzard", WindClientConfig.ENABLE_SAND_AND_BLIZZARD, true);
            addToggle(rightX, y, colW, "realisticwind.config.vignette", WindClientConfig.ENABLE_VIGNETTE, true);
            y += row;

            addToggle(leftX, y, colW, "realisticwind.config.camera_sway", WindClientConfig.ENABLE_CAMERA_SWAY, true);
            addToggle(rightX, y, colW, "realisticwind.config.campfire_smoke", WindClientConfig.ENABLE_CAMPFIRE_SMOKE, true);
            y += row;

            addToggle(this.width / 2 - colW / 2, y, colW, "realisticwind.config.hud", WindClientConfig.ENABLE_HUD, true);
        } else {
            addToggle(leftX, y, colW, "realisticwind.config.audio", WindClientConfig.ENABLE_AUDIO, true);
            this.addRenderableWidget(Button.builder(volumeLabel(), b -> {
                float cur = WindClientConfig.AUDIO_VOLUME.get().floatValue();
                int idx = 0;
                for (int i = 0; i < VOLUME_STEPS.length; i++) {
                    if (cur >= VOLUME_STEPS[i] - 0.05F) idx = i;
                }
                float next = VOLUME_STEPS[(idx + 1) % VOLUME_STEPS.length];
                WindClientConfig.AUDIO_VOLUME.set((double) next);
                b.setMessage(volumeLabel());
            }).bounds(rightX, y, colW, 20).build());
            y += row;

            addToggle(leftX, y, colW, "realisticwind.config.whistle", WindClientConfig.ENABLE_DOOR_WHISTLE, true);
            addToggle(rightX, y, colW, "realisticwind.config.creaks", WindClientConfig.ENABLE_WOOD_CREAKS, true);
            y += row;

            addToggle(leftX, y, colW, "realisticwind.config.physics_items", WindCommonConfig.BLOW_DROPPED_ITEMS, canEditWorld);
            addToggle(rightX, y, colW, "realisticwind.config.physics_entities", WindCommonConfig.PUSH_ENTITIES, canEditWorld);
            y += row;

            addToggle(leftX, y, colW, "realisticwind.config.physics_vehicles", WindCommonConfig.AFFECT_BOATS_AND_ELYTRA, canEditWorld);
            addToggle(rightX, y, colW, "realisticwind.config.physics_arrows", WindCommonConfig.ARROW_CROSSWIND, canEditWorld);
        }

        int doneW = Math.min(200, this.width - 24);
        int doneY = Math.min(this.height - 25, Math.max(y + (compact ? 25 : 28), 182));
        this.addRenderableWidget(Button.builder(Component.translatable("realisticwind.config.done"), b -> {
            WindClientConfig.SPEC.save();
            if (canEditWorld) {
                WindCommonConfig.SPEC.save();
            }
            this.onClose();
        }).bounds(this.width / 2 - doneW / 2, doneY, doneW, 20).build());
    }

    private void addToggle(int x, int y, int w, String key, ForgeConfigSpec.BooleanValue opt, boolean enabled) {
        Button btn = Button.builder(boolLabel(key, opt.get()), b -> {
            boolean next = !opt.get();
            opt.set(next);
            b.setMessage(boolLabel(key, next));
        }).bounds(x, y, w, 20).build();
        btn.active = enabled;
        this.addRenderableWidget(btn);
    }

    private static Component boolLabel(String key, boolean val) {
        return Component.translatable(key,
            Component.translatable(val ? "realisticwind.config.on" : "realisticwind.config.off"));
    }

    private static Component volumeLabel() {
        int pct = Math.round(WindClientConfig.AUDIO_VOLUME.get().floatValue() * 100.0F);
        return Component.translatable("realisticwind.config.volume", pct);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        gg.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);
        gg.drawCenteredString(this.font, Component.translatable("realisticwind.config.author"), this.width / 2, 19, 0x9AD1F5);
        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
