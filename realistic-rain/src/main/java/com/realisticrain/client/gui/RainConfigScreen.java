package com.realisticrain.client.gui;

import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Clean built-in configuration screen opened via Forge's Mods -> Realistic Rain -> Config button.
 * Saves directly to Forge's client & common config specs so changes apply live in-game.
 */
public class RainConfigScreen extends Screen {
    private final Screen parent;

    public RainConfigScreen(Screen parent) {
        super(Component.translatable("realisticrain.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int colW = 152;
        int gap = 8;
        int leftX = this.width / 2 - colW - gap / 2;
        int rightX = this.width / 2 + gap / 2;
        int y = 38;
        int step = 24;

        // Quality preset cycle button (full width)
        this.addRenderableWidget(Button.builder(qualityLabel(), btn -> {
            RainClientConfig.QualityPreset[] all = RainClientConfig.QualityPreset.values();
            RainClientConfig.QualityPreset next = all[(RainClientConfig.QUALITY_PRESET.get().ordinal() + 1) % all.length];
            RainClientConfig.QUALITY_PRESET.set(next);
            btn.setMessage(qualityLabel());
        }).bounds(leftX, y, colW * 2 + gap, 20).build());
        y += step + 2;

        // Two-column toggles
        addToggle(leftX, y, colW, "realisticrain.config.replace_rain", RainClientConfig.REPLACE_VANILLA_RAIN);
        addToggle(rightX, y, colW, "realisticrain.config.wetness_sheen", RainClientConfig.ENABLE_WETNESS_SHEEN);
        y += step;

        addToggle(leftX, y, colW, "realisticrain.config.rain_fog", RainClientConfig.ENABLE_RAIN_FOG);
        addToggle(rightX, y, colW, "realisticrain.config.screen_droplets", RainClientConfig.ENABLE_SCREEN_DROPLETS);
        y += step;

        addToggle(leftX, y, colW, "realisticrain.config.rainbow", RainClientConfig.ENABLE_RAINBOW);
        addToggle(rightX, y, colW, "realisticrain.config.lightning_flash", RainClientConfig.ENABLE_LIGHTNING_FLASH);
        y += step;

        addToggle(leftX, y, colW, "realisticrain.config.particles", RainClientConfig.ENABLE_CUSTOM_PARTICLES);
        addToggle(rightX, y, colW, "realisticrain.config.custom_audio", RainClientConfig.ENABLE_CUSTOM_AUDIO);
        y += step;

        addToggle(leftX, y, colW, "realisticrain.config.puddles", RainCommonConfig.ENABLE_PUDDLES);
        // Volume step button (0% -> 25% -> 50% -> 75% -> 100% -> 125% -> 150%)
        this.addRenderableWidget(Button.builder(volumeLabel(), btn -> {
            double cur = RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get();
            double next = cur >= 1.48 ? 0.0 : Math.round((cur + 0.25) * 4.0) / 4.0;
            RainClientConfig.AUDIO_VOLUME_MULTIPLIER.set(next);
            btn.setMessage(volumeLabel());
        }).bounds(rightX, y, colW, 20).build());
        y += step + 10;

        // Save & close button
        this.addRenderableWidget(Button.builder(
            Component.translatable("realisticrain.config.done"),
            btn -> onClose()
        ).bounds(this.width / 2 - 100, Math.min(this.height - 30, y), 200, 20).build());
    }

    private void addToggle(int x, int y, int w, String key, ForgeConfigSpec.BooleanValue value) {
        this.addRenderableWidget(Button.builder(toggleLabel(key, value.get()), btn -> {
            boolean next = !value.get();
            value.set(next);
            btn.setMessage(toggleLabel(key, next));
        }).bounds(x, y, w, 20).build());
    }

    private static Component toggleLabel(String key, boolean enabled) {
        Component state = Component.translatable(enabled ? "realisticrain.config.on" : "realisticrain.config.off");
        return Component.translatable(key, state);
    }

    private static Component qualityLabel() {
        return Component.translatable("realisticrain.config.quality", RainClientConfig.QUALITY_PRESET.get().name());
    }

    private static Component volumeLabel() {
        int pct = (int) Math.round(RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get() * 100.0);
        return Component.translatable("realisticrain.config.volume", pct);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(gg);
        gg.drawCenteredString(this.font, this.title, this.width / 2, 16, 0xE6F2FF);
        super.render(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        RainClientConfig.SPEC.save();
        RainCommonConfig.SPEC.save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
