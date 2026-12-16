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
 * - Pass 0 (Near): sharp glistening tapered rain needles (0..6 blocks)
 * - Pass 1 (Mid): denser soft diagonal rain streaks (6..13 blocks)
 * - Pass 2 (Far): sweeping misty storm rain curtains (heavy rain & storms)
 * - Pass 3 (Snow): gently swirling wind-drifting snowflakes in freezing biomes
 *
 * All columns are cached into flat arrays once per frame so heightmap & biome
 * lookups only execute once and each layer submits in a single batched draw call.
 * Bottom vertices anchor on the heightmap so slanted rain stops cleanly at roofs.
 */
public final class RealisticRainRenderer {
    private static final ResourceLocation TEX_NEAR = RealisticRainMod.id("textures/environment/rain_near.png");
    private static final ResourceLocation TEX_MID = RealisticRainMod.id("textures/environment/rain_mid.png");
    private static final ResourceLocation TEX_CURTAIN = RealisticRainMod.id("textures/environment/rain_curtain.png");
    private static final ResourceLocation TEX_SNOW = RealisticRainMod.id("textures/environment/snow_soft.png");

    private static final int MAX_DIAMETER = 47;
    private static final int MAX_COLS = MAX_DIAMETER * MAX_DIAMETER;

    // 0 = skip, 1 = near rain, 2 = mid rain, 3 = far curtain, 4 = snow
    private static final byte[] COL_KIND = new byte[MAX_COLS];
    private static final int[] COL_Y_MIN = new int[MAX_COLS];
    private static final int[] COL_Y_MAX = new int[MAX_COLS];
    private static final float[] COL_ALPHA = new float[MAX_COLS];
    private static final int[] COL_LIGHT = new int[MAX_COLS];
    private static final float[] COL_WARMTH = new float[MAX_COLS];

    public static boolean render(ClientLevel level, int ticks, LightTexture lightTexture,
                                 float partialTick, double camX, double camY, double camZ) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return false;
        }
        float rainIntensity = Math.max(ClientWeatherState.getIntensity(partialTick), level.getRainLevel(partialTick) * 0.25F);
        if (rainIntensity <= 0.008F) {
            return false;
        }

        RainClientConfig.QualityPreset preset = RainClientConfig.QUALITY_PRESET.get();
        int radius = Minecraft.useFancyGraphics() ? preset.rainRadius : Math.max(8, preset.rainRadius - 4);
        int diameter = radius * 2 + 1;
        if (diameter > MAX_DIAMETER) {
            radius = (MAX_DIAMETER - 1) / 2;
            diameter = MAX_DIAMETER;
        }

        int camBX = Mth.floor(camX);
        int camBY = Mth.floor(camY);
        int camBZ = Mth.floor(camZ);
        int worldMinY = level.getMinBuildHeight();
        int worldMaxY = level.getMaxBuildHeight();

        float windX = ClientWeatherState.getWindX(partialTick);
        float windZ = ClientWeatherState.getWindZ(partialTick);
        float flash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(partialTick) : 0.0F;
        boolean renderCurtains = preset.renderStormCurtains && rainIntensity > 0.36F;
        float curtainStrength = Mth.clamp((rainIntensity - 0.36F) / 0.52F, 0.0F, 1.0F);

        int nearSq = 40;
        int midSq = Math.max(nearSq + 25, (int) (radius * 0.68F * radius * 0.68F));
        int maxSq = radius * radius + 2;

        boolean hasNear = false, hasMid = false, hasCurtain = false, hasSnow = false;
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

        int idx = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            int gz = camBZ + dz;
            for (int dx = -radius; dx <= radius; dx++, idx++) {
                COL_KIND[idx] = 0;
                int distSq = dx * dx + dz * dz;
                if (distSq > maxSq) {
                    continue;
                }
                int gx = camBX + dx;

                // Keep drizzle airy by thinning out columns deterministically when intensity is low
                int hash = columnHash(gx, gz);
                boolean isFarZone = distSq > midSq;
                if (isFarZone) {
                    if (!renderCurtains || ((gx ^ gz) & 1) != 0) {
                        continue;
                    }
                } else if (rainIntensity < 0.72F && distSq > 4) {
                    float keepProb = 0.28F + (rainIntensity / 0.72F) * 0.72F;
                    if (((hash & 255) / 255.0F) > keepProb) {
                        continue;
                    }
                }

                int heightY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                int yMin = Math.max(Math.max(camBY - 11, heightY), worldMinY);
                int yMax = Math.min(camBY + 14, worldMaxY);
                if (yMin >= yMax) {
                    continue;
                }

                int sampleY = Math.max(heightY, camBY);
                mpos.set(gx, sampleY, gz);
                Biome biome = level.getBiome(mpos).value();
                Biome.Precipitation precip = biome.getPrecipitationAt(mpos);
                if (precip == Biome.Precipitation.NONE) {
                    continue;
                }

                float dist = Mth.sqrt(distSq);
                float nearFade = dist < 1.35F ? Mth.clamp((dist - 0.35F) / 1.0F, 0.0F, 1.0F) : 1.0F;
                float farFade = Mth.clamp(1.0F - (dist / (radius + 1.0F)), 0.0F, 1.0F);
                farFade = farFade * farFade * (1.8F - 0.8F * farFade);

                int light = LevelRenderer.getLightColor(level, mpos);
                if (flash > 0.02F) {
                    int blockL = LightTexture.block(light);
                    int skyL = Math.max(LightTexture.sky(light), (int) (15.0F * flash));
                    light = LightTexture.pack(blockL, skyL);
                }
                int blockBright = level.getBrightness(LightLayer.BLOCK, mpos);
                float warmth = blockBright >= 4 ? Mth.clamp((blockBright - 3) / 11.0F, 0.0F, 1.0F) : 0.0F;

                COL_Y_MIN[idx] = yMin;
                COL_Y_MAX[idx] = yMax;
                COL_LIGHT[idx] = light;
                COL_WARMTH[idx] = warmth;

                if (precip == Biome.Precipitation.SNOW) {
                    if (isFarZone) continue;
                    COL_KIND[idx] = 4;
                    COL_ALPHA[idx] = nearFade * farFade * Mth.clamp(rainIntensity * 1.15F, 0.25F, 0.92F);
                    hasSnow = true;
                } else if (distSq <= nearSq) {
                    COL_KIND[idx] = 1;
                    float alpha = (0.34F + 0.44F * rainIntensity) * nearFade * (0.75F + 0.25F * farFade);
                    COL_ALPHA[idx] = Mth.clamp(alpha, 0.0F, 0.88F);
                    hasNear = true;
                } else if (!isFarZone) {
                    COL_KIND[idx] = 2;
                    float alpha = (0.28F + 0.40F * rainIntensity) * farFade;
                    COL_ALPHA[idx] = Mth.clamp(alpha, 0.0F, 0.78F);
                    hasMid = true;
                } else {
                    COL_KIND[idx] = 3;
                    float alpha = (0.12F + 0.22F * curtainStrength) * farFade * 1.25F;
                    COL_ALPHA[idx] = Mth.clamp(alpha, 0.0F, 0.36F);
                    hasCurtain = true;
                }
            }
        }

        if (!hasNear && !hasMid && !hasCurtain && !hasSnow) {
            return true;
        }

        // Compute atmospheric tint (cool silver-slate overcast, warm amber touch at dusk/dawn, crisp white during lightning)
        float sunAngle = level.getSunAngle(partialTick);
        float sunY = Mth.cos(sunAngle);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY) / 0.32F, 0.0F, 1.0F);
        float night = Mth.clamp((-sunY - 0.10F) / 0.35F, 0.0F, 1.0F);
        float baseR = Mth.lerp(night, 0.76F, 0.56F) + twilight * 0.10F;
        float baseG = Mth.lerp(night, 0.84F, 0.66F) + twilight * 0.03F;
        float baseB = Mth.lerp(night, 0.93F, 0.82F) - twilight * 0.04F;

        lightTexture.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        float time = ticks + partialTick;
        // Slant per vertical block (capped at realistic driving-storm angle)
        float rainSlantX = Mth.clamp(windX * 0.27F, -0.52F, 0.52F);
        float rainSlantZ = Mth.clamp(windZ * 0.27F, -0.52F, 0.52F);
        float snowSlantX = Mth.clamp(windX * 0.42F, -0.68F, 0.68F);
        float snowSlantZ = Mth.clamp(windZ * 0.42F, -0.68F, 0.68F);

        float fallSpeedNear = 0.22F + rainIntensity * 0.20F;
        float fallSpeedMid = 0.18F + rainIntensity * 0.16F;
        float fallSpeedCurtain = 0.09F + rainIntensity * 0.10F;
        float fallSpeedSnow = 0.024F + rainIntensity * 0.018F;

        Tesselator tesselator = Tesselator.getInstance();
        if (hasNear) {
            emitLayer(tesselator, TEX_NEAR, (byte) 1, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX, rainSlantZ, time, fallSpeedNear, 0.56F, 0.30F, baseR, baseG, baseB, flash, false);
        }
        if (hasMid) {
            emitLayer(tesselator, TEX_MID, (byte) 2, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX, rainSlantZ, time, fallSpeedMid, 0.72F, 0.26F, baseR * 0.96F, baseG * 0.97F, baseB, flash, false);
        }
        if (hasCurtain) {
            emitLayer(tesselator, TEX_CURTAIN, (byte) 3, radius, camBX, camBZ, camX, camY, camZ,
                rainSlantX * 1.15F, rainSlantZ * 1.15F, time, fallSpeedCurtain, 1.45F, 0.16F,
                baseR * 0.90F, baseG * 0.93F, baseB * 0.98F, flash, false);
        }
        if (hasSnow) {
            emitLayer(tesselator, TEX_SNOW, (byte) 4, radius, camBX, camBZ, camX, camY, camZ,
                snowSlantX, snowSlantZ, time, fallSpeedSnow, 0.65F, 0.24F,
                0.96F, 0.98F, 1.0F, flash * 0.4F, true);
        }

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        lightTexture.turnOffLightLayer();
        return true;
    }

    private static void emitLayer(Tesselator tesselator, ResourceLocation tex, byte kind, int radius,
                                  int camBX, int camBZ, double camX, double camY, double camZ,
                                  float slantX, float slantZ, float time, float fallSpeed,
                                  float halfWidth, float vTilePerBlock,
                                  float baseR, float baseG, float baseB, float flash, boolean isSnow) {
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder buf = tesselator.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        boolean any = false;

        int idx = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            int gz = camBZ + dz;
            for (int dx = -radius; dx <= radius; dx++, idx++) {
                if (COL_KIND[idx] != kind) {
                    continue;
                }
                int gx = camBX + dx;
                int hash = columnHash(gx, gz);

                // Organic sub-block jitter breaks up Minecraft's rigid grid look completely
                float jx = (((hash & 63) / 63.0F) - 0.5F) * 0.62F;
                float jz = ((((hash >> 6) & 63) / 63.0F) - 0.5F) * 0.62F;
                double cx = gx + 0.5 + jx - camX;
                double cz = gz + 0.5 + jz - camZ;

                double len = Math.hypot(cx, cz);
                if (len < 0.08) {
                    continue;
                }
                // Perpendicular billboard vector facing the camera horizontally
                double px = (-cz / len) * halfWidth;
                double pz = (cx / len) * halfWidth;

                int yMin = COL_Y_MIN[idx];
                int yMax = COL_Y_MAX[idx];
                float colH = yMax - yMin;

                // Anchor bottom at yMin so rain stops cleanly on roofs; top trails upwind
                double bx = cx;
                double bz = cz;
                double tx = cx - slantX * colH;
                double tz = cz - slantZ * colH;
                double by = yMin - camY;
                double ty = yMax - camY;

                float phaseV = ((hash >> 12) & 255) / 255.0F;
                float phaseU = ((hash >> 20) & 255) / 255.0F;
                float uScroll = isSnow ? Mth.sin(time * 0.055F + phaseU * Mth.TWO_PI) * 0.28F + time * 0.004F : 0.0F;
                float u0 = phaseU + uScroll;
                float u1 = u0 + (kind == 3 ? 0.65F : 0.45F);

                // v=0 is the top of the PNG (tail), v=1 is the bottom (bright head).
                // Negating y and subtracting wrapped time scrolls drops smoothly downward without UV drift.
                float vOffset = -((time * fallSpeed) % 16.0F) + phaseV * 4.0F;
                float vTop = -yMax * vTilePerBlock + vOffset;
                float vBot = -yMin * vTilePerBlock + vOffset;

                float warmth = COL_WARMTH[idx];
                float r = Mth.clamp(baseR + warmth * 0.28F + flash * 0.35F, 0.0F, 1.0F);
                float g = Mth.clamp(baseG + warmth * 0.16F + flash * 0.32F, 0.0F, 1.0F);
                float b = Mth.clamp(baseB - warmth * 0.08F + flash * 0.25F, 0.0F, 1.0F);
                float a = Mth.clamp(COL_ALPHA[idx] * (1.0F + flash * 0.45F + warmth * 0.20F), 0.0F, 0.96F);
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
