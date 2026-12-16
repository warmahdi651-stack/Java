package com.realisticrain.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.RealisticRainMod;
import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.weather.PuddleManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Shaderless glossy wet-surface renderer:
 * - Samples a seamless 8x8-block world-tiled organic mask (wet_surface_mask.png) so damp patches look natural with zero grid seams.
 * - Uses VoxelShape.max(Y) so dirt paths (15/16), mud (14/16), and bottom slabs (0.5) all receive flush sheen.
 * - Matches exact RainPuddleBlock bounds & connections for level 1-4 puddles.
 * - Uses MOTION_BLOCKING exposure so glass roofs properly stay dry underneath.
 * - Uses getRawWetness() so wet ground stays glossy across dry biome borders.
 * - Adds view-dependent Fresnel sky sheen, warm flickering torch/lantern glints, and lightning mirror flashes.
 */
public final class WetnessRenderer {
    private static final ResourceLocation WET_MASK = RealisticRainMod.id("textures/environment/wet_surface_mask.png");

    private static final int MAX_R = 24;
    private static final int MAX_D = MAX_R * 2 + 1;
    private static final int MAX_CELLS = MAX_D * MAX_D;

    private static int cachedCenterX = Integer.MIN_VALUE;
    private static int cachedCenterZ = Integer.MIN_VALUE;
    private static int cachedRadius = 0;
    private static long lastRefreshTick = -999L;

    private static final int[] CELL_Y = new int[MAX_CELLS];
    private static final float[] CELL_Y_OFF = new float[MAX_CELLS];
    private static final float[] CELL_MIN_X = new float[MAX_CELLS];
    private static final float[] CELL_MAX_X = new float[MAX_CELLS];
    private static final float[] CELL_MIN_Z = new float[MAX_CELLS];
    private static final float[] CELL_MAX_Z = new float[MAX_CELLS];
    private static final byte[] CELL_GLOSS = new byte[MAX_CELLS]; // 0 = skip, 1..100 = reflectivity
    private static final byte[] CELL_WARM = new byte[MAX_CELLS];  // 0..100 = warm block-light glint
    private static final boolean[] CELL_PUDDLE = new boolean[MAX_CELLS];

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (!RainClientConfig.ENABLE_WETNESS_SHEEN.get()) {
            return;
        }
        Camera camera = event.getCamera();
        if (camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float pt = event.getPartialTick();
        // Use raw wetness so wet plains remain glossy even when viewed from across a desert border
        float wetness = ClientWeatherState.getRawWetness(pt);
        float strength = RainClientConfig.WETNESS_SHEEN_STRENGTH.get().floatValue();
        if (wetness <= 0.03F || strength <= 0.02F) {
            return;
        }

        Vec3 camPos = camera.getPosition();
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

        float sunY = Mth.cos(level.getSunAngle(pt));
        float day = Mth.clamp((sunY + 0.14F) / 0.48F, 0.0F, 1.0F);
        float boltFlash = RainClientConfig.ENABLE_LIGHTNING_FLASH.get() ? ClientWeatherState.getLightningFlash(pt) : 0.0F;
        float sheetFlash = RainClientConfig.ENABLE_SHEET_LIGHTNING.get() ? ClientWeatherState.getSheetFlash(pt) * 0.35F : 0.0F;
        float flash = Math.min(1.0F, boltFlash + sheetFlash);
        float time = now + pt;
        float rain = ClientWeatherState.getIntensity(pt);
        float shimmerSpeed = 0.08F + rain * 0.14F;

        float skyR = Mth.lerp(day, 0.16F, 0.68F);
        float skyG = Mth.lerp(day, 0.22F, 0.76F);
        float skyB = Mth.lerp(day, 0.34F, 0.88F);
        if (flash > 0.01F) {
            skyR = Mth.lerp(flash * 0.78F, skyR, 0.96F);
            skyG = Mth.lerp(flash * 0.78F, skyG, 0.98F);
            skyB = Mth.lerp(flash * 0.78F, skyB, 1.00F);
        }

        Matrix4f mat = event.getPoseStack().last().pose();
        int diameter = cachedRadius * 2 + 1;
        float maxDist = cachedRadius;
        float camX = (float) camPos.x;
        float camY = (float) camPos.y;
        float camZ = (float) camPos.z;

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1.0F, -3.0F);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, WET_MASK);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        Tesselator tess = Tesselator.getInstance();

        // Pass 1: Subtle organic damp darkening glaze on solid wet surfaces
        RenderSystem.defaultBlendFunc();
        BufferBuilder darkBuf = tess.getBuilder();
        darkBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        boolean anyDark = false;

        int idx = 0;
        for (int dz = -cachedRadius; dz <= cachedRadius; dz++) {
            int gz = cachedCenterZ + dz;
            for (int dx = -cachedRadius; dx <= cachedRadius; dx++, idx++) {
                int gloss = CELL_GLOSS[idx];
                if (gloss <= 0 || CELL_PUDDLE[idx]) continue;
                int gx = cachedCenterX + dx;

                float rx = (gx + 0.5F) - camX;
                float ry = (CELL_Y[idx] + CELL_Y_OFF[idx]) - camY;
                float rz = (gz + 0.5F) - camZ;
                if (ry > 0.05F) continue; // Only visible from above

                float horiz = Mth.sqrt(rx * rx + rz * rz);
                float distFade = Mth.clamp(1.0F - (horiz - maxDist * 0.55F) / (maxDist * 0.45F), 0.0F, 1.0F);
                if (distFade <= 0.01F) continue;

                float darkA = Mth.clamp(wetness * strength * (gloss / 100.0F) * 0.24F * distFade * (0.55F + 0.45F * day), 0.0F, 0.30F);
                if (darkA < 0.012F) continue;

                float x0 = gx + CELL_MIN_X[idx] - camX;
                float x1 = gx + CELL_MAX_X[idx] - camX;
                float z0 = gz + CELL_MIN_Z[idx] - camZ;
                float z1 = gz + CELL_MAX_Z[idx] - camZ;
                float y = ry + 0.003F;
                float u0 = ((gx & 7) + CELL_MIN_X[idx]) * 0.125F;
                float u1 = ((gx & 7) + CELL_MAX_X[idx]) * 0.125F;
                float v0 = ((gz & 7) + CELL_MIN_Z[idx]) * 0.125F;
                float v1 = ((gz & 7) + CELL_MAX_Z[idx]) * 0.125F;

                darkBuf.vertex(mat, x0, y, z0).uv(u0, v0).color(0.04F, 0.06F, 0.10F, darkA).endVertex();
                darkBuf.vertex(mat, x0, y, z1).uv(u0, v1).color(0.04F, 0.06F, 0.10F, darkA).endVertex();
                darkBuf.vertex(mat, x1, y, z1).uv(u1, v1).color(0.04F, 0.06F, 0.10F, darkA).endVertex();
                darkBuf.vertex(mat, x1, y, z0).uv(u1, v0).color(0.04F, 0.06F, 0.10F, darkA).endVertex();
                anyDark = true;
            }
        }
        if (anyDark) {
            BufferUploader.drawWithShader(darkBuf.end());
        } else {
            darkBuf.end().release();
        }

        // Pass 2: Additive Fresnel sky reflection, warm flickering torch glints & lightning mirror flash
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        BufferBuilder specBuf = tess.getBuilder();
        specBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        boolean anySpec = false;

        idx = 0;
        for (int dz = -cachedRadius; dz <= cachedRadius; dz++) {
            int gz = cachedCenterZ + dz;
            for (int dx = -cachedRadius; dx <= cachedRadius; dx++, idx++) {
                int gloss = CELL_GLOSS[idx];
                if (gloss <= 0) continue;
                int gx = cachedCenterX + dx;

                float rx = (gx + 0.5F) - camX;
                float ry = (CELL_Y[idx] + CELL_Y_OFF[idx]) - camY;
                float rz = (gz + 0.5F) - camZ;
                if (ry > 0.05F) continue;

                float distSq = rx * rx + ry * ry + rz * rz;
                if (distSq < 0.25F) continue;
                float dist = Mth.sqrt(distSq);
                float horiz = Mth.sqrt(rx * rx + rz * rz);
                float distFade = Mth.clamp(1.0F - (horiz - maxDist * 0.50F) / (maxDist * 0.50F), 0.0F, 1.0F);
                if (distFade <= 0.01F) continue;

                // Schlick Fresnel grazing-angle boost
                float ndotv = Mth.clamp(-ry / dist, 0.0F, 1.0F);
                float oneMinus = 1.0F - ndotv;
                float fresnel = 0.06F + 0.94F * (oneMinus * oneMinus * oneMinus);

                boolean isPuddle = CELL_PUDDLE[idx];
                float baseRefl = (gloss / 100.0F) * (isPuddle ? 1.0F : wetness) * strength * distFade;
                float specA = fresnel * baseRefl * (isPuddle ? 0.34F : 0.20F) * (1.0F + flash * 1.45F);

                float warm = (CELL_WARM[idx] / 100.0F) * baseRefl;
                float flicker = 0.88F + 0.12F * Mth.sin(time * shimmerSpeed + (gx * 0.7F + gz * 1.1F));
                float warmA = warm * (0.28F + 0.72F * fresnel) * (isPuddle ? 0.42F : 0.24F) * flicker;

                float totalA = Mth.clamp(specA + warmA, 0.0F, isPuddle ? 0.58F : 0.38F);
                if (totalA < 0.014F) continue;

                float wRatio = warmA / Math.max(0.001F, specA + warmA);
                float r = Mth.lerp(wRatio, skyR, 1.00F);
                float g = Mth.lerp(wRatio, skyG, 0.78F);
                float b = Mth.lerp(wRatio, skyB, 0.44F);

                float x0 = gx + CELL_MIN_X[idx] - camX;
                float x1 = gx + CELL_MAX_X[idx] - camX;
                float z0 = gz + CELL_MIN_Z[idx] - camZ;
                float z1 = gz + CELL_MAX_Z[idx] - camZ;
                float y = ry + (isPuddle ? 0.002F : 0.005F);
                float u0 = ((gx & 7) + CELL_MIN_X[idx]) * 0.125F;
                float u1 = ((gx & 7) + CELL_MAX_X[idx]) * 0.125F;
                float v0 = ((gz & 7) + CELL_MIN_Z[idx]) * 0.125F;
                float v1 = ((gz & 7) + CELL_MAX_Z[idx]) * 0.125F;

                specBuf.vertex(mat, x0, y, z0).uv(u0, v0).color(r, g, b, totalA).endVertex();
                specBuf.vertex(mat, x0, y, z1).uv(u0, v1).color(r, g, b, totalA).endVertex();
                specBuf.vertex(mat, x1, y, z1).uv(u1, v1).color(r, g, b, totalA).endVertex();
                specBuf.vertex(mat, x1, y, z0).uv(u1, v0).color(r, g, b, totalA).endVertex();
                anySpec = true;
            }
        }
        if (anySpec) {
            BufferUploader.drawWithShader(specBuf.end());
        } else {
            specBuf.end().release();
        }

        RenderSystem.polygonOffset(0.0F, 0.0F);
        RenderSystem.disablePolygonOffset();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void refreshCache(ClientLevel level, int cx, int cz, int radius) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        int idx = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            int gz = cz + dz;
            for (int dx = -radius; dx <= radius; dx++, idx++) {
                CELL_GLOSS[idx] = 0;
                CELL_WARM[idx] = 0;
                CELL_PUDDLE[idx] = false;
                if (dx * dx + dz * dz > radius * radius + 2) continue;

                int gx = cx + dx;
                if (!level.hasChunkAt(m.set(gx, 64, gz))) continue;

                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                if (topY <= level.getMinBuildHeight() + 1 || topY >= level.getMaxBuildHeight() - 1) continue;

                above.set(gx, topY, gz);
                Biome biome = level.getBiome(above).value();
                if (biome.getPrecipitationAt(above) != Biome.Precipitation.RAIN) continue;

                BlockState aboveState = level.getBlockState(above);
                if (aboveState.is(ModBlocks.RAIN_PUDDLE.get())) {
                    int lvl = aboveState.getValue(RainPuddleBlock.LEVEL);
                    float inset = RainPuddleBlock.insetFraction(lvl);
                    CELL_Y[idx] = topY;
                    CELL_Y_OFF[idx] = (float) RainPuddleBlock.surfaceHeight(aboveState);
                    CELL_MIN_X[idx] = aboveState.getValue(RainPuddleBlock.WEST) ? 0.0F : inset;
                    CELL_MAX_X[idx] = aboveState.getValue(RainPuddleBlock.EAST) ? 1.0F : (1.0F - inset);
                    CELL_MIN_Z[idx] = aboveState.getValue(RainPuddleBlock.NORTH) ? 0.0F : inset;
                    CELL_MAX_Z[idx] = aboveState.getValue(RainPuddleBlock.SOUTH) ? 1.0F : (1.0F - inset);
                    CELL_GLOSS[idx] = (byte) (78 + lvl * 5);
                    CELL_PUDDLE[idx] = true;
                    int bl = level.getBrightness(LightLayer.BLOCK, above);
                    CELL_WARM[idx] = (byte) (bl >= 3 ? Mth.clamp((bl - 2) * 100 / 12, 0, 100) : 0);
                    continue;
                }

                // Skip blocks obscured by fluids or solid cover
                if (!aboveState.isAir() && !aboveState.getFluidState().isEmpty()) continue;

                m.set(gx, topY - 1, gz);
                if (!PuddleManager.isExposedToRain(level, above)) continue;
                BlockState s = level.getBlockState(m);
                if (!s.getFluidState().isEmpty()) continue;

                int gloss = classifyGloss(s);
                if (gloss <= 0) continue;

                // Support non-full flat tops like dirt paths (15/16), mud (14/16), and bottom slabs (0.5)
                VoxelShape shape = s.getShape(level, m);
                if (shape.isEmpty()) continue;
                double maxY = shape.max(Direction.Axis.Y);
                if (maxY < 0.45 || maxY > 1.0) continue;
                boolean flatEnough = s.isFaceSturdy(level, m, Direction.UP)
                    || s.is(Blocks.DIRT_PATH) || s.is(Blocks.MUD) || s.is(BlockTags.SLABS);
                if (!flatEnough) continue;

                CELL_Y[idx] = topY - 1;
                CELL_Y_OFF[idx] = (float) maxY;
                CELL_MIN_X[idx] = 0.0F;
                CELL_MAX_X[idx] = 1.0F;
                CELL_MIN_Z[idx] = 0.0F;
                CELL_MAX_Z[idx] = 1.0F;
                CELL_GLOSS[idx] = (byte) gloss;
                int bl = level.getBrightness(LightLayer.BLOCK, above);
                CELL_WARM[idx] = (byte) (bl >= 4 ? Mth.clamp((bl - 3) * 100 / 11, 0, 100) : 0);
            }
        }
    }

    private static int classifyGloss(BlockState s) {
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS)
            || s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)
            || s.is(Blocks.SPONGE) || s.is(Blocks.WET_SPONGE) || s.is(Blocks.MAGMA_BLOCK)
            || s.is(Blocks.HAY_BLOCK) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.FARMLAND)
            || s.is(BlockTags.SAND)) {
            return 0;
        }
        String id = s.getBlock().getDescriptionId();
        if (id.contains("polished") || id.contains("smooth") || id.contains("glazed")
            || id.contains("concrete") || id.contains("quartz") || id.contains("copper")
            || s.is(BlockTags.IMPERMEABLE) || s.is(Blocks.IRON_BLOCK) || s.is(Blocks.OBSIDIAN)) {
            return 84;
        }
        if (s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.STONE)
            || s.is(Blocks.DEEPSLATE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.ANDESITE)
            || s.is(Blocks.GRANITE) || s.is(Blocks.DIORITE) || s.is(Blocks.BRICKS)
            || s.is(Blocks.MUD_BRICKS) || s.is(Blocks.BLACKSTONE) || s.is(BlockTags.STONE_BRICKS)
            || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.MUD) || s.is(Blocks.DIRT_PATH)) {
            return 68;
        }
        if (s.is(BlockTags.PLANKS) || s.is(BlockTags.LOGS) || s.is(BlockTags.WOODEN_SLABS)
            || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)) {
            return 52;
        }
        if (s.is(Blocks.GRASS_BLOCK) || s.is(BlockTags.DIRT)) {
            return 28;
        }
        return 38;
    }

    public static void clearCache() {
        cachedCenterX = Integer.MIN_VALUE;
        cachedCenterZ = Integer.MIN_VALUE;
        lastRefreshTick = -999L;
    }

    private WetnessRenderer() {}
}
