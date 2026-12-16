package com.realisticrain.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.RealisticRainMod;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Subtle, cinematic first-person camera-lens raindrop overlay:
 * - Droplets catch sparsely while exposed to rain (more heavily when looking upward!).
 * - Large droplets slide downward with slight stick-slip and lateral wind drift.
 * - Crosshair center stays gently clear so combat/building readability is never hurt.
 * - Includes a faint misty edge vignette during intense heavy rain & storms.
 */
public final class ScreenDropletsRenderer {
    private static final ResourceLocation[] DROP_TEX = {
        RealisticRainMod.id("textures/gui/lens_drop_0.png"),
        RealisticRainMod.id("textures/gui/lens_drop_1.png"),
        RealisticRainMod.id("textures/gui/lens_drop_2.png")
    };
    private static final ResourceLocation VIGNETTE_TEX = RealisticRainMod.id("textures/gui/rain_vignette.png");

    private static final class Droplet {
        float x;       // normalized 0..1
        float y;       // normalized 0..1
        float vx;
        float vy;
        float size;    // pixels at 1x GUI scale
        float alpha;
        float maxLife;
        float age;
        int variant;
        float stickPhase;
    }

    private static final List<Droplet> DROPLETS = new ArrayList<>(48);
    private static float vignetteAlpha = 0.0F;
    private static float lastYaw = 0.0F;

    public static void tick(Minecraft mc, Player player) {
        if (mc.isPaused() || player.isUnderWater() || player.isSpectator()) {
            if (player.isUnderWater()) {
                DROPLETS.clear();
            }
            vignetteAlpha = Mth.lerp(0.08F, vignetteAlpha, 0.0F);
            return;
        }

        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        boolean exposed = ShelterAnalyzer.isDirectlyUnderSky() || ShelterAnalyzer.getExposure() > 0.72F;

        // Smooth subtle storm vignette
        float targetVig = (RainClientConfig.ENABLE_STORM_VIGNETTE.get() && firstPerson && rain > 0.45F)
            ? Mth.clamp((rain - 0.45F) / 0.55F, 0.0F, 1.0F) * (0.25F + 0.75F * ShelterAnalyzer.getExposure()) * 0.42F
            : 0.0F;
        vignetteAlpha = Mth.lerp(0.05F, vignetteAlpha, targetVig);

        if (!RainClientConfig.ENABLE_SCREEN_DROPLETS.get() || !firstPerson) {
            DROPLETS.clear();
            return;
        }

        // Turning head gently pushes existing droplets laterally
        float yaw = player.getYRot();
        float dYaw = Mth.wrapDegrees(yaw - lastYaw);
        lastYaw = yaw;

        // Spawn rate rises steeply when looking up into the falling rain
        if (rain > 0.10F && exposed) {
            int maxDrops = RainClientConfig.QUALITY_PRESET.get().maxLensDroplets;
            if (DROPLETS.size() < maxDrops) {
                float pitch = player.getXRot(); // -90 straight up, +90 straight down
                float lookUpBoost = Mth.clamp((15.0F - pitch) / 75.0F, 0.12F, 1.45F);
                float spawnProb = rain * lookUpBoost * 0.62F;
                RandomSource rand = player.getRandom();
                int attempts = pitch < -35.0F ? 2 : 1;
                for (int i = 0; i < attempts && DROPLETS.size() < maxDrops; i++) {
                    if (rand.nextFloat() < spawnProb) {
                        Droplet d = new Droplet();
                        // Gently bias slightly away from exact crosshair center
                        float sx = rand.nextFloat();
                        float sy = rand.nextFloat() * 0.92F;
                        float cx = sx - 0.5F;
                        float cy = sy - 0.5F;
                        if (cx * cx + cy * cy < 0.018F && rand.nextFloat() < 0.78F) {
                            sx = sx < 0.5F ? rand.nextFloat() * 0.34F : 0.66F + rand.nextFloat() * 0.34F;
                        }
                        d.x = sx;
                        d.y = sy;
                        d.size = 7.0F + rand.nextFloat() * (9.0F + rain * 7.0F);
                        d.alpha = 0.38F + rand.nextFloat() * 0.38F;
                        d.maxLife = 45.0F + rand.nextFloat() * 65.0F;
                        d.age = 0.0F;
                        d.variant = d.size > 16.0F ? 1 : 0;
                        d.stickPhase = rand.nextFloat() * Mth.TWO_PI;
                        d.vy = d.size > 14.0F ? (0.0022F + rand.nextFloat() * 0.0030F) : (0.0004F + rand.nextFloat() * 0.0010F);
                        d.vx = 0.0F;
                        DROPLETS.add(d);
                    }
                }
            }
        }

        // Update droplets (slide, stretch, evaporate faster indoors)
        float ageStep = exposed && rain > 0.08F ? 1.0F : 2.4F;
        Iterator<Droplet> it = DROPLETS.iterator();
        while (it.hasNext()) {
            Droplet d = it.next();
            d.age += ageStep;
            if (d.age >= d.maxLife || d.y > 1.08F) {
                it.remove();
                continue;
            }
            // Organic stick-slip gravity sliding for larger droplets
            float slip = 0.55F + 0.45F * Mth.sin(d.age * 0.24F + d.stickPhase);
            d.y += d.vy * (d.size > 13.5F ? slip * 1.45F : 0.75F);
            d.x += Mth.clamp(-dYaw * 0.00055F, -0.006F, 0.006F) + d.vx;
            if (d.size > 16.5F && d.age > 16.0F && slip > 0.75F) {
                d.variant = 2; // elongated running streak
            }
        }
    }

    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.VIGNETTE.id())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        int sw = event.getWindow().getGuiScaledWidth();
        int sh = event.getWindow().getGuiScaledHeight();
        GuiGraphics gg = event.getGuiGraphics();
        Matrix4f mat = gg.pose().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

        if (vignetteAlpha > 0.01F) {
            RenderSystem.setShaderTexture(0, VIGNETTE_TEX);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, vignetteAlpha);
            gg.blit(VIGNETTE_TEX, 0, 0, 0, 0, sw, sh, sw, sh);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        if (!DROPLETS.isEmpty() && RainClientConfig.ENABLE_SCREEN_DROPLETS.get()) {
            // Re-bind POSITION_TEX_COLOR because GuiGraphics.blit above switches to POSITION_TEX
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            float opacityMul = RainClientConfig.SCREEN_DROPLET_OPACITY.get().floatValue();
            Tesselator tess = Tesselator.getInstance();
            for (int v = 0; v < DROP_TEX.length; v++) {
                boolean any = false;
                RenderSystem.setShaderTexture(0, DROP_TEX[v]);
                BufferBuilder buf = tess.getBuilder();
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (Droplet d : DROPLETS) {
                    if (d.variant != v) continue;
                    float t = d.age / d.maxLife;
                    float fadeIn = Mth.clamp(d.age / 4.0F, 0.0F, 1.0F);
                    float fadeOut = Mth.clamp((1.0F - t) / 0.35F, 0.0F, 1.0F);
                    float a = Mth.clamp(d.alpha * fadeIn * fadeOut * opacityMul, 0.0F, 0.85F);
                    if (a < 0.02F) continue;

                    float half = d.size * 0.5F;
                    float halfH = v == 2 ? half * 1.38F : (v == 1 ? half * 1.15F : half);
                    float px = d.x * sw;
                    float py = d.y * sh;

                    buf.vertex(mat, px - half, py + halfH, 0.0F).uv(0.0F, 1.0F).color(1.0F, 1.0F, 1.0F, a).endVertex();
                    buf.vertex(mat, px + half, py + halfH, 0.0F).uv(1.0F, 1.0F).color(1.0F, 1.0F, 1.0F, a).endVertex();
                    buf.vertex(mat, px + half, py - halfH, 0.0F).uv(1.0F, 0.0F).color(1.0F, 1.0F, 1.0F, a).endVertex();
                    buf.vertex(mat, px - half, py - halfH, 0.0F).uv(0.0F, 0.0F).color(1.0F, 1.0F, 1.0F, a).endVertex();
                    any = true;
                }
                if (any) {
                    BufferUploader.drawWithShader(buf.end());
                } else {
                    buf.end().release();
                }
            }
        }

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    public static void clear() {
        DROPLETS.clear();
        vignetteAlpha = 0.0F;
    }

    private ScreenDropletsRenderer() {}
}
