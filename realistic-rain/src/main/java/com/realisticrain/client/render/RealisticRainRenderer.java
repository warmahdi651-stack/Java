package com.realisticrain.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.RealisticRainMod;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Multi-layer, wind-slanted volumetric precipitation renderer:
 * - Smooth integrated wrapped phase accumulator (no UV jump/reversal when intensity changes at large tick counts).
 * - Smooth column fade-in (no density pop-in), smooth near/mid crossfade (no radial seam), and exact sub-block distance fade.
 * - Rolling wind-driven squall density waves across the landscape during heavy rain and storms.
 * - Upwind rain-shadow clipping so slanted rain won't visually slice beneath wide roof eaves and porch doorways.
 * - Warm torch/lantern halo scattering, golden sunshower tint, and directional lightning flash illumination.
 */
public final class RealisticRainRenderer {
    private static final ResourceLocation TEX_NEAR = RealisticRainMod.id("textures/environment/rain_near.png");
    private static final ResourceLocation TEX_MID = RealisticRainMod.id("textures/environment/rain_mid.png");
    private static final ResourceLocation TEX_CURTAIN = RealisticRainMod.id("textures/environment/rain_curtain.png");
    private static final ResourceLocation TEX_SNOW = RealisticRainMod.id("textures/environment/snow_soft.png");

    private static final int MAX_DIAMETER = 47;
    private static final int MAX_COLS = MAX_DIAMETER * MAX_DIAMETER;

    // Bitmask: 1 = near rain, 2 = mid rain, 4 = far curtain, 8 = snow
    private static final byte[] COL_MASK = new byte[MAX_COLS];
    private static final int[] COL_Y_MIN = new int[MAX_COLS];
    private static final int[] COL_Y_MAX = new int[MAX_COLS];
    private static final float[] COL_NEAR_A = new float[MAX_COLS];
    private static final float[] COL_MID_A = new float[MAX_COLS];
    private static final float[] COL_CURT_A = new float[MAX_COLS];
    private static final float[] COL_SNOW_A = new float[MAX_COLS];
    private static final int[] COL_LIGHT = new int[MAX_COLS];
    private static final float[] COL_WARMTH = new float[MAX_COLS];

    // Integrated UV scroll accumulators so intensity/speed ramps are always buttery smooth
    private static double lastAccumTime = -1.0;
    private static float phaseNear = 0.0F;
    private static float phaseMid = 0.0F;
    private static float phaseCurtain = 0.0F;
    private static float phaseSnow = 0.0F;

    public static boolean render(ClientLevel level, int ticks, LightTexture lightTexture,
                                 float partialTick, double camX, double camY, double camZ) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return false;
        }
        float vanillaRain = level.getRainLevel(partialTick);
        float rainIntensity = Math.max(ClientWeatherState.getIntensity(partialTick), vanillaRain * 0.20F);
        if (rainIntensity <= 0.008F) {
            // Suppress vanilla's flat rain sheet flicker while clearing
            return vanillaRain > 0.001F;
        }

        RainClientConfig.QualityPreset preset = RainClientConfig.QUALITY_PRESET.get();
        int radius = Minecraft.useFancyGraphics() ? preset.rainRadius : Math.max(8, preset.rainRadius - 4);
        int diameter = radius * 2 + 1;
        if (diameter > MAX_DIAMETER) {
            radius = (MAX_DIAMETER - 1) / 2;
        }

        int camBX = Mth.floor(camX);
        int camBY = Mth.floor(camY);
        int camBZ = Mth.floor(camZ);
        int worldMinY = level.getMinBuildHeight();
        int worldMaxY = level.getMaxBuildHeight();
        int bandMinY = Math.max(worldMinY, camBY - 16);
        int bandMaxY = Math.min(worldMaxY, camBY + 22);

        float windX = ClientWeatherState.getWindX(partialTick);
        float windZ = ClientWeatherState.getWindZ(partialTick);
        float windLen = Mth.sqrt(windX * windX + windZ * windZ);
        float windDirX = windLen > 0.01F ? windX / windLen : 1.0F;
        float windDirZ = windLen > 0.01F ? windZ / windLen : 0.0F;

        float rainSlantX = Mth.clamp(windX * 0.27F, -0.52F, 0.52F);
        float rainSlantZ = Mth.clamp(windZ * 0.27F, -0.52F, 0.52F);
        float snowSlantX = Mth.clamp(windX * 0.42F, -0.68F, 0.68F);
        float snowSlantZ = Mth.clamp(windZ * 0.42F, -0.68F, 0.68F);

        int shadowDX = Math.round(rainSlantX * 3.8F);
        int shadowDZ = Math.round(rainSlantZ * 3.8F);
        boolean checkRainShadow = (shadowDX != 0 || shadowDZ != 0);

        float boltFlash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(partialTick) : 0.0F;
        float sheetFlash = RainClientConfig.ENABLE_SHEET_LIGHTNING.get() ? ClientWeatherState.getSheetFlash(partialTick) * 0.30F : 0.0F;
        float flash = Math.min(1.0F, boltFlash + sheetFlash);

        boolean renderCurtains = preset.renderStormCurtains && rainIntensity > 0.34F;
        float curtainStrength = Mth.clamp((rainIntensity - 0.34F) / 0.52F, 0.0F, 1.0F);
        boolean sunshower = ClientWeatherState.getStage().isSunshower();
        float squallAmp = rainIntensity > 0.38F ? Mth.clamp((rainIntensity - 0.38F) / 0.62F, 0.0F, 1.0F) * 0.24F : 0.0F;

        double now = ticks + partialTick;
        float fallSpeedNear = 0.22F + rainIntensity * 0.22F;
        float fallSpeedMid = 0.18F + rainIntensity * 0.17F;
        float fallSpeedCurtain = 0.09F + rainIntensity * 0.11F;
        float fallSpeedSnow = 0.024F + rainIntensity * 0.020F;

        if (lastAccumTime < 0.0 || now < lastAccumTime || now - lastAccumTime > 20.0) {
            lastAccumTime = now;
        } else if (!Minecraft.getInstance().isPaused()) {
            float dt = (float) (now - lastAccumTime);
            lastAccumTime = now;
            phaseNear = (phaseNear + dt * fallSpeedNear) % 16.0F;
            phaseMid = (phaseMid + dt * fallSpeedMid) % 16.0F;
            phaseCurtain = (phaseCurtain + dt * fallSpeedCurtain) % 16.0F;
            phaseSnow = (phaseSnow + dt * fallSpeedSnow) % 16.0F;
        }

        float timeF = (float) (now % 100000.0);
        float maxR = radius;
        float midStart = 4.6F;
        float midEnd = 7.4F;
        float farStart = Math.max(midEnd + 3.0F, maxR * 0.64F);
        float keepProb = Mth.clamp(0.26F + (rainIntensity / 0.72F) * 0.74F, 0.26F, 1.0F);

        boolean hasNear = false, hasMid = false, hasCurtain = false, hasSnow = false;
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

        int idx = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            int gz = camBZ + dz;
            for (int dx = -radius; dx <= radius; dx++, idx++) {
                COL_MASK[idx] = 0;
                int distSq = dx * dx + dz * dz;
                if (distSq > radius * radius + 2) {
                    continue;
                }
                int gx = camBX + dx;
                if (!level.hasChunkAt(mpos.set(gx, camBY, gz))) {
                    continue;
                }

                int hash = columnHash(gx, gz);
                float jx = (((hash & 63) / 63.0F) - 0.5F) * 0.62F;
                float jz = ((((hash >> 6) & 63) / 63.0F) - 0.5F) * 0.62F;
                float dist = Mth.sqrt((float) ((gx + 0.5 + jx - camX) * (gx + 0.5 + jx - camX)
                    + (gz + 0.5 + jz - camZ) * (gz + 0.5 + jz - camZ)));
                if (dist < 0.22F || dist > maxR + 0.35F) {
                    continue;
                }

                boolean farOnly = dist > farStart + 2.5F;
                if (farOnly && (!renderCurtains || ((gx ^ gz) & 1) != 0)) {
                    continue;
                }

                // Smooth column fade-in (no abrupt pop-in as intensity rises!)
                float hVal = (hash & 255) / 255.0F;
                float presence = (dist <= 2.2F || rainIntensity >= 0.72F)
                    ? 1.0F
                    : Mth.clamp((keepProb - hVal) / 0.16F, 0.0F, 1.0F);
                if (presence <= 0.015F && !renderCurtains) {
                    continue;
                }

                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                if (topY >= bandMaxY) {
                    continue;
                }

                mpos.set(gx, Math.max(topY, camBY), gz);
                Biome biome = level.getBiome(mpos).value();
                Biome.Precipitation precip = biome.getPrecipitationAt(mpos);
                if (precip == Biome.Precipitation.NONE) {
                    continue;
                }

                boolean isSnow = (precip == Biome.Precipitation.SNOW);

                // Geometrically accurate upwind rain-shadow clipping so slanted rain stops cleanly behind wide roofs/walls
                int yMin = Math.max(topY, bandMinY);
                if (!isSnow && checkRainShadow && level.hasChunkAt(mpos.set(gx - shadowDX, camBY, gz - shadowDZ))) {
                    int upwindTop = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx - shadowDX, gz - shadowDZ);
                    if (upwindTop > topY + 2 && upwindTop <= topY + 20) {
                        int maxDropShadow = Math.max(2, (int) Math.ceil(Math.hypot(shadowDX, shadowDZ) * 1.65));
                        int shadowFloor = Math.min(upwindTop - 1, topY + maxDropShadow);
                        if (shadowFloor > yMin) {
                            yMin = shadowFloor;
                        }
                    }
                }
                int yMax = bandMaxY;
                if (yMax <= yMin) {
                    continue;
                }

                COL_Y_MIN[idx] = yMin;
                COL_Y_MAX[idx] = yMax;

                // Sample packed light & warm block-light halo
                int sampleY = Mth.clamp(camBY, yMin, yMax - 1);
                mpos.set(gx, sampleY, gz);
                int packed = LevelRenderer.getLightColor(level, mpos);
                int blockLight = level.getBrightness(LightLayer.BLOCK, mpos);
                COL_LIGHT[idx] = isSnow
                    ? LightTexture.pack(Math.min(15, (LightTexture.block(packed) * 3 + 15) / 4),
                        Math.min(15, (LightTexture.sky(packed) * 3 + 15) / 4))
                    : packed;
                COL_WARMTH[idx] = blockLight >= 4 ? Mth.clamp((blockLight - 3) / 11.0F, 0.0F, 1.0F) : 0.0F;

                // Soft camera-near fade and smooth outer-edge fade
                float camFade = Mth.clamp((dist - 0.35F) / 1.15F, 0.0F, 1.0F);
                float outerFade = Mth.clamp(1.0F - (dist - (maxR - 3.2F)) / 3.2F, 0.0F, 1.0F);
                float baseEnv = camFade * outerFade;

                if (isSnow) {
                    if (presence <= 0.015F) continue;
                    COL_MASK[idx] = 8;
                    COL_SNOW_A[idx] = Mth.clamp((0.36F + rainIntensity * 0.48F) * presence * baseEnv, 0.0F, 0.90F);
                    hasSnow = true;
                    continue;
                }

                // Rolling squall waves sweeping naturally downwind
                float squall = 1.0F;
                if (squallAmp > 0.01F) {
                    float proj = (gx * windDirX + gz * windDirZ) * 0.13F - timeF * 0.095F;
                    squall = 0.88F + squallAmp * Mth.sin(proj);
                }

                byte mask = 0;
                float intenA = Mth.clamp((0.26F + rainIntensity * 0.56F) * (sunshower ? 0.86F : 1.0F) * squall, 0.0F, 0.92F);

                if (presence > 0.015F && dist <= midEnd) {
                    float nearW = 1.0F - Mth.clamp((dist - midStart) / (midEnd - midStart), 0.0F, 1.0F);
                    float a = intenA * presence * baseEnv * nearW;
                    if (a > 0.015F) {
                        COL_NEAR_A[idx] = a;
                        mask |= 1;
                        hasNear = true;
                    }
                }
                if (presence > 0.015F && dist >= midStart && dist <= farStart + 2.5F) {
                    float inW = Mth.clamp((dist - midStart) / (midEnd - midStart), 0.0F, 1.0F);
                    float outW = 1.0F - Mth.clamp((dist - farStart) / 2.5F, 0.0F, 1.0F);
                    float a = intenA * 0.86F * presence * baseEnv * inW * outW;
                    if (a > 0.015F) {
                        COL_MID_A[idx] = a;
                        mask |= 2;
                        hasMid = true;
                    }
                }
                if (renderCurtains && ((gx ^ gz) & 1) == 0 && dist >= farStart - 1.5F) {
                    float inW = Mth.clamp((dist - (farStart - 1.5F)) / 3.2F, 0.0F, 1.0F);
                    float a = intenA * 0.50F * curtainStrength * baseEnv * inW;
                    if (a > 0.015F) {
                        COL_CURT_A[idx] = a;
                        mask |= 4;
                        hasCurtain = true;
                    }
                }
                COL_MASK[idx] = mask;
            }
        }

        if (!hasNear && !hasMid && !hasCurtain && !hasSnow) {
            return true;
        }

        float sunY = Mth.cos(level.getSunAngle(partialTick));
        float day = Mth.clamp((sunY + 0.14F) / 0.45F, 0.0F, 1.0F);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY - 0.04F) / 0.28F, 0.0F, 1.0F);
        float baseR = Mth.lerp(day, 0.64F, sunshower ? 0.98F : 0.84F) + twilight * 0.10F;
        float baseG = Mth.lerp(day, 0.72F, sunshower ? 0.94F : 0.90F) + twilight * 0.04F;
        float baseB = Mth.lerp(day, 0.88F, sunshower ? 0.86F : 0.98F);
        baseR = Mth.clamp(baseR, 0.0F, 1.0F);
        baseG = Mth.clamp(baseG, 0.0F, 1.0F);
        baseB = Mth.clamp(baseB, 0.0F, 1.0F);

        lightTexture.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        Tesselator tesselator = Tesselator.getInstance();
        if (hasNear) {
            emitLayer(tesselator, TEX_NEAR, (byte) 1, COL_NEAR_A, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX, rainSlantZ, timeF, phaseNear, 0.56F, 0.30F, baseR, baseG, baseB, flash, false);
        }
        if (hasMid) {
            emitLayer(tesselator, TEX_MID, (byte) 2, COL_MID_A, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX, rainSlantZ, timeF, phaseMid, 0.72F, 0.26F, baseR * 0.96F, baseG * 0.97F, baseB, flash, false);
        }
        if (hasCurtain) {
            emitLayer(tesselator, TEX_CURTAIN, (byte) 4, COL_CURT_A, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX * 1.15F, rainSlantZ * 1.15F, timeF, phaseCurtain, 1.48F, 0.16F,
                baseR * 0.90F, baseG * 0.93F, baseB * 0.98F, flash, false);
        }
        if (hasSnow) {
            emitLayer(tesselator, TEX_SNOW, (byte) 8, COL_SNOW_A, radius, camBX, camBZ, camX, camY, camZ,
                snowSlantX, snowSlantZ, timeF, phaseSnow, 0.65F, 0.24F,
                0.96F, 0.98F, 1.0F, flash * 0.4F, true);
        }

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        lightTexture.turnOffLightLayer();
        return true;
    }

    private static void emitLayer(Tesselator tesselator, ResourceLocation tex, byte bit, float[] alphas, int radius,
                                  int camBX, int camBZ, double camX, double camY, double camZ,
                                  float slantX, float slantZ, float time, float scrollPhase,
                                  float halfWidth, float vTilePerBlock,
                                  float baseR, float baseG, float baseB, float flash, boolean isSnow) {
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder buf = tesselator.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        boolean any = false;
        boolean isCurtain = (bit == 4);

        int idx = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            int gz = camBZ + dz;
            for (int dx = -radius; dx <= radius; dx++, idx++) {
                if ((COL_MASK[idx] & bit) == 0) {
                    continue;
                }
                int gx = camBX + dx;
                int hash = columnHash(gx, gz);

                float jx = (((hash & 63) / 63.0F) - 0.5F) * 0.62F;
                float jz = ((((hash >> 6) & 63) / 63.0F) - 0.5F) * 0.62F;
                double cx = gx + 0.5 + jx - camX;
                double cz = gz + 0.5 + jz - camZ;

                double len = Math.hypot(cx, cz);
                if (len < 0.08) {
                    continue;
                }
                double px = (-cz / len) * halfWidth;
                double pz = (cx / len) * halfWidth;

                int yMin = COL_Y_MIN[idx];
                int yMax = COL_Y_MAX[idx];
                float colH = yMax - yMin;

                double bx = cx;
                double bz = cz;
                double tx = cx - slantX * colH;
                double tz = cz - slantZ * colH;
                double by = yMin - camY;
                double ty = yMax - camY;

                float phaseV = ((hash >> 12) & 255) / 255.0F;
                float phaseU = ((hash >> 20) & 255) / 255.0F;
                float uScroll = isSnow ? Mth.sin(time * 0.055F + phaseU * Mth.TWO_PI) * 0.28F + (time * 0.004F) % 4.0F : 0.0F;
                float u0 = phaseU + uScroll;
                float u1 = u0 + (isCurtain ? 0.65F : 0.45F);

                // Negating y and subtracting wrapped integrated phase scrolls drops smoothly downward with zero jump/drift
                float vOffset = -scrollPhase + phaseV * 4.0F;
                float vTop = -yMax * vTilePerBlock + vOffset;
                float vBot = -yMin * vTilePerBlock + vOffset;

                float warmth = COL_WARMTH[idx];
                float r = Mth.clamp(baseR + warmth * 0.28F + flash * 0.35F, 0.0F, 1.0F);
                float g = Mth.clamp(baseG + warmth * 0.16F + flash * 0.32F, 0.0F, 1.0F);
                float b = Mth.clamp(baseB - warmth * 0.08F + flash * 0.25F, 0.0F, 1.0F);
                float a = Mth.clamp(alphas[idx] * (1.0F + flash * 0.45F + warmth * 0.20F), 0.0F, 0.96F);
                int light = COL_LIGHT[idx];

                buf.vertex(bx - px, by, bz - pz).uv(u0, vBot).color(r, g, b, a).uv2(light).endVertex();
                buf.vertex(bx + px, by, bz + pz).uv(u1, vBot).color(r, g, b, a).uv2(light).endVertex();
                buf.vertex(tx + px, ty, tz + pz).uv(u1, vTop).color(r, g, b, a).uv2(light).endVertex();
                buf.vertex(tx - px, ty, tz - pz).uv(u0, vTop).color(r, g, b, a).uv2(light).endVertex();
                any = true;
            }
        }
        if (any) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }
    }

    private static int columnHash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >> 13)) * 1274126177;
        return h ^ (h >> 16);
    }

    private RealisticRainRenderer() {}
}
