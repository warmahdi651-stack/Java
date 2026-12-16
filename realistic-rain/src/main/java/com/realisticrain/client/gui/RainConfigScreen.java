package com.realisticrain.client.gui;

import com.realisticrain.client.render.WetnessRenderer;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Clean two-tab in-game settings screen accessible from Forge's Mods -> Config button.
 * Uses generous 184px columns so both English and Persian labels fit comfortably without clipping.
 */
public class RainConfigScreen extends Screen {
    private static final float[] VOLUME_STEPS = {0.0F, 0.25F, 0.5F, 0.75F, 1.0F, 1.25F, 1.5F, 2.0F};

    private final Screen parent;
    private int activeTab = 0; // 0 = Graphics & Sky, 1 = Effects, Audio & World

    public RainConfigScreen(Screen parent) {
        super(Component.translatable("realisticrain.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int colW = 184;
        int gap = 10;
        int leftX = this.width / 2 - colW - gap / 2;
        int rightX = this.width / 2 + gap / 2;

        // Tab switcher buttons
        int tabY = 30;
        Button tabGraphics = Button.builder(Component.translatable("realisticrain.config.tab_graphics"), b -> {
            if (this.activeTab != 0) {
                this.activeTab = 0;
                this.rebuildWidgets();
            }
        }).bounds(leftX, tabY, colW, 20).build();
        tabGraphics.active = this.activeTab != 0;
        this.addRenderableWidget(tabGraphics);

        Button tabWorld = Button.builder(Component.translatable("realisticrain.config.tab_world"), b -> {
            if (this.activeTab != 1) {
                this.activeTab = 1;
                this.rebuildWidgets();
            }
        }).bounds(rightX, tabY, colW, 20).build();
        tabWorld.active = this.activeTab != 1;
        this.addRenderableWidget(tabWorld);

        int y = 60;
        int row = 24;

        if (this.activeTab == 0) {
            // Quality Preset cycle
            this.addRenderableWidget(Button.builder(qualityLabel(), b -> {
                RainClientConfig.QualityPreset[] vals = RainClientConfig.QualityPreset.values();
                int next = (RainClientConfig.QUALITY_PRESET.get().ordinal() + 1) % vals.length;
                RainClientConfig.QUALITY_PRESET.set(vals[next]);
                WetnessRenderer.clearCache();
                b.setMessage(qualityLabel());
            }).bounds(leftX, y, colW, 20).build());

            addToggle(rightX, y, colW, "realisticrain.config.replace_rain", RainClientConfig.REPLACE_VANILLA_RAIN);
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.storm_clouds", RainClientConfig.ENABLE_STORM_CLOUDS);
            addToggle(rightX, y, colW, "realisticrain.config.wetness_sheen", RainClientConfig.ENABLE_WETNESS_SHEEN);
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.rain_fog", RainClientConfig.ENABLE_RAIN_FOG);
            addToggle(rightX, y, colW, "realisticrain.config.rainbow", RainClientConfig.ENABLE_RAINBOW);
            y += row;

            // Combined Lightning & Sheet Flash toggle for simplicity
            this.addRenderableWidget(Button.builder(lightningLabel(), b -> {
                boolean next = !RainClientConfig.ENABLE_LIGHTNING_FLASH.get();
                RainClientConfig.ENABLE_LIGHTNING_FLASH.set(next);
                RainClientConfig.ENABLE_SHEET_LIGHTNING.set(next);
                b.setMessage(lightningLabel());
            }).bounds(leftX, y, colW, 20).build());

            addToggle(rightX, y, colW, "realisticrain.config.screen_droplets", RainClientConfig.ENABLE_SCREEN_DROPLETS);
        } else {
            addToggle(leftX, y, colW, "realisticrain.config.particles", RainClientConfig.ENABLE_CUSTOM_PARTICLES);
            addToggle(rightX, y, colW, "realisticrain.config.eave_streams", RainClientConfig.ENABLE_EAVE_STREAMS);
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.wind_leaves", RainClientConfig.ENABLE_WIND_LEAVES);
            addToggle(rightX, y, colW, "realisticrain.config.hail", RainClientConfig.ENABLE_HAIL);
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.fireflies", RainClientConfig.ENABLE_FIREFLIES);
            addToggle(rightX, y, colW, "realisticrain.config.custom_audio", RainClientConfig.ENABLE_CUSTOM_AUDIO);
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.roof_audio", RainClientConfig.ENABLE_ROOF_AUDIO);
            this.addRenderableWidget(Button.builder(volumeLabel(), b -> {
                float cur = RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue();
                int idx = 0;
                for (int i = 0; i < VOLUME_STEPS.length; i++) {
                    if (cur >= VOLUME_STEPS[i] - 0.05F) idx = i;
                }
                float next = VOLUME_STEPS[(idx + 1) % VOLUME_STEPS.length];
                RainClientConfig.AUDIO_VOLUME_MULTIPLIER.set((double) next);
                b.setMessage(volumeLabel());
            }).bounds(rightX, y, colW, 20).build());
            y += row;

            addToggle(leftX, y, colW, "realisticrain.config.puddles", RainCommonConfig.ENABLE_PUDDLES);
            addToggle(rightX, y, colW, "realisticrain.config.wind_push", RainCommonConfig.ENABLE_WIND_PUSH);
        }

        // Done & Save button
        int doneY = Math.min(this.height - 28, Math.max(y + 34, 188));
        this.addRenderableWidget(Button.builder(Component.translatable("realisticrain.config.done"), b -> {
            RainClientConfig.SPEC.save();
            RainCommonConfig.SPEC.save();
            this.onClose();
        }).bounds(this.width / 2 - 100, doneY, 200, 20).build());
    }

    private void addToggle(int x, int y, int w, String key, ForgeConfigSpec.BooleanValue opt) {
        this.addRenderableWidget(Button.builder(boolLabel(key, opt.get()), b -> {
            boolean next = !opt.get();
            opt.set(next);
            b.setMessage(boolLabel(key, next));
        }).bounds(x, y, w, 20).build());
    }

    private static Component boolLabel(String key, boolean value) {
        return Component.translatable(key,
            Component.translatable(value ? "realisticrain.config.on" : "realisticrain.config.off"));
    }

    private static Component qualityLabel() {
        return Component.translatable("realisticrain.config.quality", RainClientConfig.QUALITY_PRESET.get().name());
    }

    private static Component lightningLabel() {
        boolean on = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() || RainClientConfig.ENABLE_SHEET_LIGHTNING.get();
        return boolLabel("realisticrain.config.lightning_flash", on);
    }

    private static Component volumeLabel() {
        int pct = Math.round(RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue() * 100.0F);
        return Component.translatable("realisticrain.config.volume", pct);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        gg.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
