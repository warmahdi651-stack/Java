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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Dramatic shaderless storm-sky dome rendered in AFTER_SKY:
 * - Two parallax-scrolling billowing cloud canopies (storm_clouds.png) that drift smoothly with live wind.
 * - Dynamic day / golden-hour / night lighting (warm bronze-violet underbelly at sunrise/sunset, brooding slate during day, navy-charcoal at night).
 * - Directional intra-cloud sheet lightning & ground-strike flashes lighting up the cloud deck toward the bolt.
 * - Distant translucent wind-tilted horizon rain shafts (rain_shaft.png) sweeping slowly across the skyline.
 */
public final class StormSkyRenderer {
    private static final ResourceLocation TEX_CLOUDS = RealisticRainMod.id("textures/environment/storm_clouds.png");
    private static final ResourceLocation TEX_SHAFT = RealisticRainMod.id("textures/environment/rain_shaft.png");

    private static final int RINGS = 6;
    private static final int SECTORS = 32;
    private static final int SHAFT_COUNT = 14;

    private static double lastTime = -1.0;
    private static float scrollU = 0.0F;
    private static float scrollV = 0.0F;

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        if (!RainClientConfig.ENABLE_STORM_CLOUDS.get() || !RainClientConfig.QUALITY_PRESET.get().renderStormClouds) {
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float surface = ShelterAnalyzer.getSurfaceProximity();
        if (surface <= 0.06F) {
            return;
        }

        float pt = event.getPartialTick();
        float biomePrecip = ClientWeatherState.getBiomePrecipFactor();
        float cover = ClientWeatherState.getCloudCover(pt) * (0.28F + 0.72F * biomePrecip);
        float intensity = ClientWeatherState.getIntensity(pt) * biomePrecip;
        if (cover <= 0.02F && intensity <= 0.02F) {
            return;
        }

        // Smooth integrated cloud drift so wind shifts never make the sky jump
        double now = level.getGameTime() + pt;
        if (lastTime < 0.0 || now < lastTime || now - lastTime > 20.0) {
            lastTime = now;
        } else if (!mc.isPaused()) {
            float dt = (float) (now - lastTime);
            lastTime = now;
            float wx = ClientWeatherState.getWindX(pt);
            float wz = ClientWeatherState.getWindZ(pt);
            scrollU = (scrollU + (wx * 0.0014F + 0.00025F) * dt) % 16.0F;
            scrollV = (scrollV + (wz * 0.0014F + 0.00018F) * dt) % 16.0F;
        }

        float sunY = Mth.cos(level.getSunAngle(pt));
        float day = Mth.clamp((sunY + 0.12F) / 0.48F, 0.0F, 1.0F);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY - 0.04F) / 0.30F, 0.0F, 1.0F);
        float sunX = -Mth.sin(level.getSunAngle(pt));
        boolean sunshower = ClientWeatherState.getStage().isSunshower();
        float storminess = sunshower ? 0.0F : Mth.clamp((intensity - 0.45F) / 0.55F, 0.0F, 1.0F);

        // Base cloud tint
        float baseR = Mth.lerp(day, 0.07F, Mth.lerp(storminess, sunshower ? 0.72F : 0.46F, 0.24F));
        float baseG = Mth.lerp(day, 0.09F, Mth.lerp(storminess, sunshower ? 0.74F : 0.51F, 0.28F));
        float baseB = Mth.lerp(day, 0.14F, Mth.lerp(storminess, sunshower ? 0.80F : 0.59F, 0.36F));

        float boltFlash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(pt) : 0.0F;
        float boltDX = ClientWeatherState.getLightningDirX();
        float boltDZ = ClientWeatherState.getLightningDirZ();
        float sheetFlash = RainClientConfig.ENABLE_SHEET_LIGHTNING.get() ? ClientWeatherState.getSheetFlash(pt) : 0.0F;
        float sheetDX = ClientWeatherState.getSheetDirX();
        float sheetDZ = ClientWeatherState.getSheetDirZ();

        Matrix4f mat = event.getPoseStack().last().pose();
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

        try {
            if (cover > 0.02F) {
                RenderSystem.setShaderTexture(0, TEX_CLOUDS);
                // Upper slower parallax layer (radius 94 avoids clipping even at 2-chunk tiny render distance)
                float upperAlpha = Mth.clamp(cover * (sunshower ? 0.42F : 0.62F) * surface, 0.0F, 0.72F);
                drawCloudDome(mat, 38.0F, 94.0F, 2.2F, scrollU * 0.55F + 0.37F, scrollV * 0.55F - 0.19F,
                    baseR * 1.12F, baseG * 1.12F, baseB * 1.15F, upperAlpha,
                    twilight, sunX, boltFlash, boltDX, boltDZ, sheetFlash, sheetDX, sheetDZ);

                // Lower darker faster billowing storm belly
                float lowerAlpha = Mth.clamp((cover - 0.12F) / 0.88F * (sunshower ? 0.26F : 0.74F) * surface, 0.0F, 0.80F);
                if (lowerAlpha > 0.015F) {
                    drawCloudDome(mat, 28.0F, 88.0F, 3.1F, scrollU, scrollV,
                        baseR * 0.86F, baseG * 0.88F, baseB * 0.94F, lowerAlpha,
                        twilight * 0.85F, sunX, boltFlash * 1.15F, boltDX, boltDZ, sheetFlash * 1.25F, sheetDX, sheetDZ);
                }
            }

            // Distant horizon rain shafts drifting slowly around the skyline
            if (intensity > 0.16F) {
                float shaftMaster = Mth.clamp((intensity - 0.16F) / 0.65F, 0.0F, 1.0F)
                    * (sunshower ? 0.30F : 0.46F) * surface;
                drawRainShafts(mat, (float) now, sunX, twilight, day, storminess,
                    boltFlash, boltDX, boltDZ, ClientWeatherState.getWindX(pt), ClientWeatherState.getWindZ(pt), shaftMaster);
            }
        } finally {
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void drawCloudDome(Matrix4f mat, float centerY, float maxRadius, float uvScale,
                                      float uOff, float vOff, float baseR, float baseG, float baseB,
                                      float peakAlpha, float twilight, float sunX,
                                      float boltFlash, float boltDX, float boltDZ,
                                      float sheetFlash, float sheetDX, float sheetDZ) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (int r = 0; r < RINGS; r++) {
            float t0 = (float) r / RINGS;
            float t1 = (float) (r + 1) / RINGS;
            // Gentle curved dome dropping softly toward the horizon
            float rad0 = t0 * t0 * maxRadius;
            float rad1 = t1 * t1 * maxRadius;
            float y0 = centerY - t0 * t0 * (centerY * 0.86F);
            float y1 = centerY - t1 * t1 * (centerY * 0.86F);
            // Smooth horizon fade-out so clouds never show a clipped edge
            float a0 = peakAlpha * Mth.clamp(1.0F - (float) Math.pow(t0, 2.8), 0.0F, 1.0F);
            float a1 = peakAlpha * Mth.clamp(1.0F - (float) Math.pow(t1, 2.8), 0.0F, 1.0F);

            for (int s = 0; s < SECTORS; s++) {
                float ang0 = (s / (float) SECTORS) * Mth.TWO_PI;
                float ang1 = ((s + 1) / (float) SECTORS) * Mth.TWO_PI;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);

                emitCloudVert(buf, mat, c0 * rad0, y0, s0 * rad0, c0 * t0 * uvScale + uOff, s0 * t0 * uvScale + vOff,
                    c0, s0, t0, baseR, baseG, baseB, a0, twilight, sunX, boltFlash, boltDX, boltDZ, sheetFlash, sheetDX, sheetDZ);
                emitCloudVert(buf, mat, c1 * rad0, y0, s1 * rad0, c1 * t0 * uvScale + uOff, s1 * t0 * uvScale + vOff,
                    c1, s1, t0, baseR, baseG, baseB, a0, twilight, sunX, boltFlash, boltDX, boltDZ, sheetFlash, sheetDX, sheetDZ);
                emitCloudVert(buf, mat, c1 * rad1, y1, s1 * rad1, c1 * t1 * uvScale + uOff, s1 * t1 * uvScale + vOff,
                    c1, s1, t1, baseR, baseG, baseB, a1, twilight, sunX, boltFlash, boltDX, boltDZ, sheetFlash, sheetDX, sheetDZ);
                emitCloudVert(buf, mat, c0 * rad1, y1, s0 * rad1, c0 * t1 * uvScale + uOff, s0 * t1 * uvScale + vOff,
                    c0, s0, t1, baseR, baseG, baseB, a1, twilight, sunX, boltFlash, boltDX, boltDZ, sheetFlash, sheetDX, sheetDZ);
            }
        }
        BufferUploader.drawWithShader(buf.end());
    }

    private static void emitCloudVert(BufferBuilder buf, Matrix4f mat, float x, float y, float z,
                                      float u, float v, float dirX, float dirZ, float ringT,
                                      float r, float g, float b, float a, float twilight, float sunX,
                                      float boltFlash, float boltDX, float boltDZ,
                                      float sheetFlash, float sheetDX, float sheetDZ) {
        // Slightly darker overhead storm core, slightly brighter near horizon
        float coreShade = Mth.lerp(ringT, 0.80F, 1.08F);
        r *= coreShade;
        g *= coreShade;
        b *= coreShade;

        // Warm golden-rose glow on the sun-facing cloud underside during sunrise/sunset
        if (twilight > 0.02F) {
            float sunAlign = Mth.clamp(dirX * sunX * 0.5F + 0.5F, 0.0F, 1.0F);
            float warm = twilight * (0.35F + 0.65F * sunAlign * sunAlign) * (0.35F + 0.65F * ringT);
            r += warm * 0.34F;
            g += warm * 0.16F;
            b += warm * 0.10F;
        }

        // Directional ground-lightning illumination
        if (boltFlash > 0.01F) {
            float align = Mth.clamp(dirX * boltDX + dirZ * boltDZ, 0.0F, 1.0F);
            float boost = boltFlash * (0.28F + 0.72F * align * align * align);
            r = Mth.lerp(Mth.clamp(boost * 0.85F, 0.0F, 0.88F), r, 0.88F);
            g = Mth.lerp(Mth.clamp(boost * 0.85F, 0.0F, 0.88F), g, 0.93F);
            b = Mth.lerp(Mth.clamp(boost * 0.85F, 0.0F, 0.88F), b, 1.00F);
        }

        // Localized glowing intra-cloud sheet lightning
        if (sheetFlash > 0.01F) {
            float align = Mth.clamp(dirX * sheetDX + dirZ * sheetDZ, 0.0F, 1.0F);
            float patch = align * align * align * align * (0.25F + 0.75F * ringT);
            float boost = Mth.clamp(sheetFlash * patch * 0.90F, 0.0F, 0.82F);
            r = Mth.lerp(boost, r, 0.84F);
            g = Mth.lerp(boost, g, 0.89F);
            b = Mth.lerp(boost, b, 1.00F);
        }

        buf.vertex(mat, x, y, z).uv(u, v)
            .color(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(b, 0.0F, 1.0F), a)
            .endVertex();
    }

    private static void drawRainShafts(Matrix4f mat, float time, float sunX, float twilight,
                                       float day, float storminess, float boltFlash, float boltDX, float boltDZ,
                                       float windX, float windZ, float masterAlpha) {
        RenderSystem.setShaderTexture(0, TEX_SHAFT);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        boolean any = false;

        float dist = 80.0F;
        float topY = 26.0F;
        float botY = -6.0F;
        float baseR = Mth.lerp(day, 0.09F, Mth.lerp(storminess, 0.56F, 0.36F));
        float baseG = Mth.lerp(day, 0.12F, Mth.lerp(storminess, 0.62F, 0.42F));
        float baseB = Mth.lerp(day, 0.18F, Mth.lerp(storminess, 0.70F, 0.50F));

        for (int i = 0; i < SHAFT_COUNT; i++) {
            float phase = i * 2.137F;
            float wave = 0.5F + 0.5F * Mth.sin(time * 0.0045F + phase);
            float a = masterAlpha * Mth.clamp((wave - 0.18F) / 0.82F, 0.0F, 1.0F);
            if (a < 0.015F) continue;

            float ang = (i / (float) SHAFT_COUNT) * Mth.TWO_PI + Mth.sin(time * 0.0012F + phase) * 0.18F;
            float dx = Mth.cos(ang);
            float dz = Mth.sin(ang);
            float tx = -dz;
            float tz = dx;
            float halfW = 14.0F + (i % 3) * 6.5F;

            // Tilt curtain smoothly with wind direction
            float shiftX = windX * 8.0F;
            float shiftZ = windZ * 8.0F;
            float cx = dx * dist;
            float cz = dz * dist;

            float r = baseR, g = baseG, b = baseB;
            if (twilight > 0.02F) {
                float sunAlign = Mth.clamp(dx * sunX * 0.5F + 0.5F, 0.0F, 1.0F);
                r += twilight * sunAlign * 0.22F;
                g += twilight * sunAlign * 0.11F;
            }
            if (boltFlash > 0.01F) {
                float align = Mth.clamp(dx * boltDX + dz * boltDZ, 0.0F, 1.0F);
                float fm = Mth.clamp(boltFlash * (0.25F + 0.75F * align * align) * 0.80F, 0.0F, 0.85F);
                r = Mth.lerp(fm, r, 0.88F);
                g = Mth.lerp(fm, g, 0.93F);
                b = Mth.lerp(fm, b, 1.00F);
            }
            r = Mth.clamp(r, 0.0F, 1.0F);
            g = Mth.clamp(g, 0.0F, 1.0F);
            b = Mth.clamp(b, 0.0F, 1.0F);

            buf.vertex(mat, cx - tx * halfW + shiftX, botY, cz - tz * halfW + shiftZ).uv(0.0F, 1.0F).color(r, g, b, a * 0.25F).endVertex();
            buf.vertex(mat, cx + tx * halfW + shiftX, botY, cz + tz * halfW + shiftZ).uv(1.0F, 1.0F).color(r, g, b, a * 0.25F).endVertex();
            buf.vertex(mat, cx + tx * halfW * 1.15F, topY, cz + tz * halfW * 1.15F).uv(1.0F, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx - tx * halfW * 1.15F, topY, cz - tz * halfW * 1.15F).uv(0.0F, 0.0F).color(r, g, b, a).endVertex();
            any = true;
        }

        if (any) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }
    }

    private StormSkyRenderer() {}
}
