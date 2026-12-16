package com.realisticrain.mixin;

import com.realisticrain.client.render.RealisticRainRenderer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private int ticks;

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void realisticrain$renderSnowAndRain(LightTexture lightTexture, float partialTick,
                                                 double camX, double camY, double camZ, CallbackInfo ci) {
        if (!RainClientConfig.REPLACE_VANILLA_RAIN.get()) {
            return;
        }
        if (this.minecraft.level == null) {
            return;
        }
        if (RealisticRainRenderer.render(this.minecraft.level, this.ticks, lightTexture, partialTick, camX, camY, camZ)) {
            ci.cancel();
        }
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void realisticrain$tickRain(Camera camera, CallbackInfo ci) {
        // Cancel vanilla's flat static rain audio loop when our acoustic audio engine is active
        if (RainClientConfig.ENABLE_CUSTOM_AUDIO.get()) {
            ci.cancel();
        }
    }
}
