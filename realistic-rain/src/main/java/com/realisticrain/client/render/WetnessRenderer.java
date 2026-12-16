package com.realisticrain.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Shaderless glossy wet-surface renderer:
 * Draws a subtle darkened damp glaze on exposed sky-lit block tops plus a
 * view-dependent Fresnel sky/cloud reflection sheen, warm flickering torch/lantern
 * specular highlights, and dramatic lightning glints across wet stone, roads, and puddles.
 */
public final class WetnessRenderer {
    private static final int MAX_R = 24;
    private static final int MAX_D = MAX_R * 2 + 1;
    private static final int MAX_CELLS = MAX_D * MAX_D;

    // Cached exposed surface cells (refreshed gradually every few ticks to stay nearly zero-cost)
    private static int cachedCenterX = Integer.MIN_VALUE;
    private static int cachedCenterZ = Integer.MIN_VALUE;
    private static int cachedRadius = 0;
    private static long lastRefreshTick = -999L;

    private static final short[] CELL_Y = new short[MAX_CELLS];
    private static final float[] CELL_Y_OFF = new float[MAX_CELLS];
    private static final byte[] CELL_GLOSS = new byte[MAX_CELLS]; // 0 = skip, 1..100 = reflectivity
    private static final byte[] CELL_WARM = new byte[MAX_CELLS];  // 0..100 = warm block-light glint

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (!RainClientConfig.ENABLE_WETNESS_SHEEN.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float pt = event.getPartialTick();
        float wetness = ClientWeatherState.getWetness(pt);
        float strength = RainClientConfig.WETNESS_SHEEN_STRENGTH.get().floatValue();
        if (wetness <= 0.03F || strength <= 0.02F) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        if (mc.player != null && mc.player.isUnderWater()) {
            return;
        }

        int radius = Math.min(MAX_R, RainClientConfig.QUALITY_PRESET.get().wetnessRadius);
        int cx = Mth.floor(camPos.x);
        int cz = Mth.floor(camPos.z);
        long now = level.getGameTime();
        if (Math.abs(cx - cachedCenterX) >= 2 || Math.abs(cz - cachedCenterZ) >= 2
            || radius != cachedRadius || now - lastRefreshTick >= 10L) {
            refreshCache(level, cx, cz, radius);
            cachedCenterX = cx;
            cachedCenterZ = cz;
            cachedRadius = radius;
            lastRefreshTick = now;
        }

        float flash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(pt) : 0.0F;
        float sunY = Mth.cos(level.getSunAngle(pt));
        float dayFactor = Mth.clamp((sunY + 0.18F) / 0.55F, 0.18F, 1.0F);
        float skyR = Mth.lerp(dayFactor, 0.26F, 0.72F) + flash * 0.28F;
        float skyG = Mth.lerp(dayFactor, 0.34F, 0.80F) + flash * 0.20F;
        float skyB = Mth.lerp(dayFactor, 0.48F, 0.92F) + flash * 0.08F;

        float rainAnim = (now + pt) * 0.18F;
        float rainActive = ClientWeatherState.getEffectiveRainIntensity(pt);
        Matrix4f mat = event.getPoseStack().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.2F, -2.5F);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        int r = cachedRadius;
        int rSq = r * r;
        Tesselator tess = Tesselator.getInstance();

        // Pass 1: Subtle cool wet-darkening glaze (wet stone & wood absorb more light at steep angles)
        RenderSystem.defaultBlendFunc();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean anyDark = false;
        int idx = 0;
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++, idx++) {
                int glossByte = CELL_GLOSS[idx];
                if (glossByte <= 0 || dx * dx + dz * dz > rSq) continue;
                if (glossByte >= 92) continue; // Don't darken already-translucent puddles

                float wx = cachedCenterX + dx;
                float wz = cachedCenterZ + dz;
                float wy = CELL_Y[idx] + CELL_Y_OFF[idx];
                float vy = (float) (camPos.y - wy);
                if (vy < -0.1F) continue; // Only visible from above

                float rx = (float) (wx + 0.5 - camPos.x);
                float rz = (float) (wz + 0.5 - camPos.z);
                float dist = Mth.sqrt(rx * rx + rz * rz);
                float fade = Mth.clamp(1.0F - dist / (r + 0.5F), 0.0F, 1.0F);
                float gloss = glossByte / 100.0F;
                float darkA = Mth.clamp(wetness * strength * (0.08F + 0.12F * gloss) * fade * dayFactor, 0.0F, 0.24F);
                if (darkA < 0.01F) continue;

                emitTopQuad(buf, mat,
                    (float) (wx - camPos.x), (float) (wy - camPos.y), (float) (wz - camPos.z),
                    0.06F, 0.10F, 0.16F, darkA);
                anyDark = true;
            }
        }
        if (anyDark) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }

        // Pass 2: Additive Fresnel sky reflection + warm torchlight specular shimmer
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean anySheen = false;
        idx = 0;
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++, idx++) {
                int glossByte = CELL_GLOSS[idx];
                if (glossByte <= 0 || dx * dx + dz * dz > rSq) continue;

                float wx = cachedCenterX + dx;
                float wz = cachedCenterZ + dz;
                float wy = CELL_Y[idx] + CELL_Y_OFF[idx] + 0.002F;
                float vy = (float) (camPos.y - wy);
                if (vy < 0.05F) continue;

                float rx = (float) (wx + 0.5 - camPos.x);
                float rz = (float) (wz + 0.5 - camPos.z);
                float horizSq = rx * rx + rz * rz;
                float totalDist = Mth.sqrt(horizSq + vy * vy);
                float fade = Mth.clamp(1.0F - Mth.sqrt(horizSq) / (r + 0.5F), 0.0F, 1.0F);

                // Schlick-style Fresnel approximation: gazing along the wet ground gleams strongly!
                float ndotv = Mth.clamp(vy / Math.max(totalDist, 0.1F), 0.0F, 1.0F);
                float fresnel = (1.0F - ndotv);
                fresnel = fresnel * fresnel * fresnel;

                float gloss = glossByte / 100.0F;
                boolean isPuddle = glossByte >= 92;

                // Subtle organic wet micro-patchiness + sparkling ripple shimmer during rain
                int hash = (int) ((cachedCenterX + dx) * 73428767 ^ (cachedCenterZ + dz) * 912931);
                float patch = isPuddle ? 1.0F : (0.55F + 0.45F * ((hash & 63) / 63.0F));
                float shimmer = 1.0F + rainActive * 0.22F * Mth.sin(rainAnim + (hash & 31) * 0.7F);

                float skyAlpha = (isPuddle ? 0.10F + 0.34F * fresnel : 0.02F + 0.24F * fresnel)
                    * wetness * strength * gloss * patch * shimmer * fade;
                skyAlpha *= (1.0F + flash * 1.15F);

                float warm = CELL_WARM[idx] / 100.0F;
                float warmAlpha = warm * (0.08F + 0.24F * fresnel) * wetness * strength * gloss * fade * shimmer;

                float outA = Mth.clamp(skyAlpha + warmAlpha, 0.0F, isPuddle ? 0.46F : 0.34F);
                if (outA < 0.012F) continue;

                float warmMix = warmAlpha / Math.max(skyAlpha + warmAlpha, 0.001F);
                float cr = Mth.lerp(warmMix, skyR, 1.00F);
                float cg = Mth.lerp(warmMix, skyG, 0.78F);
                float cb = Mth.lerp(warmMix, skyB, 0.44F);

                emitTopQuad(buf, mat,
                    (float) (wx - camPos.x), (float) (wy - camPos.y), (float) (wz - camPos.z),
                    cr, cg, cb, outA);
                anySheen = true;
            }
        }
        if (anySheen) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }

        RenderSystem.disablePolygonOffset();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void emitTopQuad(BufferBuilder buf, Matrix4f mat, float x, float y, float z,
                                    float r, float g, float b, float a) {
        buf.vertex(mat, x, y, z).color(r, g, b, a).endVertex();
        buf.vertex(mat, x, y, z + 1.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x + 1.0F, y, z + 1.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, x + 1.0F, y, z).color(r, g, b, a).endVertex();
    }

    private static void refreshCache(ClientLevel level, int cx, int cz, int r) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int idx = 0;
        for (int dz = -r; dz <= r; dz++) {
            int gz = cz + dz;
            for (int dx = -r; dx <= r; dx++, idx++) {
                CELL_GLOSS[idx] = 0;
                int gx = cx + dx;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                if (topY <= level.getMinBuildHeight() + 1 || topY >= level.getMaxBuildHeight() - 1) {
                    continue;
                }
                m.set(gx, topY, gz);
                if (!level.canSeeSky(m)) {
                    continue;
                }
                Biome biome = level.getBiome(m).value();
                if (biome.getPrecipitationAt(m) != Biome.Precipitation.RAIN) {
                    continue;
                }

                BlockState atTop = level.getBlockState(m);
                BlockState below = level.getBlockState(m.setY(topY - 1));

                int gloss;
                float yOff;
                int blockY;
                if (atTop.is(ModBlocks.RAIN_PUDDLE.get())) {
                    gloss = 96;
                    blockY = topY;
                    yOff = (float) RainPuddleBlock.surfaceHeight(atTop) + 0.004F;
                } else if (below.is(ModBlocks.RAIN_PUDDLE.get())) {
                    gloss = 96;
                    blockY = topY - 1;
                    yOff = (float) RainPuddleBlock.surfaceHeight(below) + 0.004F;
                } else {
                    if (!atTop.isAir() || !below.getFluidState().isEmpty()) {
                        continue;
                    }
                    if (!below.isCollisionShapeFullBlock(level, m) || !below.isFaceSturdy(level, m, Direction.UP)) {
                        continue;
                    }
                    gloss = materialGloss(below);
                    if (gloss <= 0) continue;
                    blockY = topY;
                    yOff = 0.004F;
                }

                m.set(gx, blockY, gz);
                int bl = level.getBrightness(LightLayer.BLOCK, m);
                int warm = bl >= 5 ? (int) Mth.clamp(((bl - 4) / 10.0F) * 100.0F, 0.0F, 100.0F) : 0;

                CELL_Y[idx] = (short) blockY;
                CELL_Y_OFF[idx] = yOff;
                CELL_GLOSS[idx] = (byte) gloss;
                CELL_WARM[idx] = (byte) warm;
            }
        }
    }

    private static int materialGloss(BlockState state) {
        if (state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) || state.is(BlockTags.WOOL)
            || state.is(Blocks.HAY_BLOCK) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.GLOWSTONE)
            || state.is(Blocks.SPONGE) || state.is(Blocks.MOSS_BLOCK)) {
            return 0;
        }
        String id = state.getBlock().getDescriptionId();
        if (state.is(Blocks.COBBLESTONE) || state.is(Blocks.STONE) || state.is(Blocks.SMOOTH_STONE)
            || state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.COBBLED_DEEPSLATE)
            || state.is(Blocks.BRICKS) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.OBSIDIAN)
            || state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.IMPERMEABLE)
            || id.contains("polished") || id.contains("concrete") || id.contains("copper") || id.contains("iron")) {
            return 84;
        }
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || state.is(Blocks.MUD)
            || state.is(Blocks.PACKED_MUD) || state.is(Blocks.CLAY) || state.is(Blocks.DIRT_PATH)) {
            return 64;
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.DIRT) || state.is(Blocks.GRAVEL) || state.is(BlockTags.LEAVES)) {
            return 42;
        }
        if (state.is(BlockTags.SAND)) {
            return 28;
        }
        return 52;
    }

    public static void clearCache() {
        cachedCenterX = Integer.MIN_VALUE;
        cachedCenterZ = Integer.MIN_VALUE;
    }

    private WetnessRenderer() {}
}
