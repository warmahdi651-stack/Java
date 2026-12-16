package com.realisticrain.client;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.weather.PuddleManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.Tags;

/**
 * Lightweight cached sky-exposure, underground depth, foliage density, and overhead
 * roof-material scanner. Uses MOTION_BLOCKING heightmap so glass roofs, slabs,
 * stairs, and trapdoors properly register as shelter and trigger roof acoustics.
 */
public final class ShelterAnalyzer {
    public enum RoofMaterial {
        NONE,
        WOOD,
        METAL,
        GLASS,
        LEAVES,
        WOOL,
        STONE
    }

    private static final int[][] SAMPLE_OFFSETS = {
        {0, 0},
        {2, 0}, {-2, 0}, {0, 2}, {0, -2},
        {3, 3}, {-3, 3}, {3, -3}, {-3, -3},
        {5, 0}, {-5, 0}, {0, 5}, {0, -5},
        {1, 1}, {-1, -1}
    };

    private static float targetExposure = 1.0F;
    private static float exposure = 1.0F;
    private static float targetSurfaceProximity = 1.0F;
    private static float surfaceProximity = 1.0F;
    private static float targetRoofStrength = 0.0F;
    private static float roofStrength = 0.0F;
    private static float targetFoliageDensity = 0.0F;
    private static float foliageDensity = 0.0F;
    private static float targetFloodProximity = 0.0F;
    private static float floodProximity = 0.0F;
    private static RoofMaterial roofMaterial = RoofMaterial.NONE;
    private static boolean directlyUnderSky = true;
    private static boolean nearHeat = false;
    private static int tickCounter = 0;

    public static void tick(ClientLevel level, Player player) {
        exposure = Mth.lerp(0.08F, exposure, targetExposure);
        surfaceProximity = Mth.lerp(0.06F, surfaceProximity, targetSurfaceProximity);
        roofStrength = Mth.lerp(0.08F, roofStrength, targetRoofStrength);
        foliageDensity = Mth.lerp(0.05F, foliageDensity, targetFoliageDensity);
        floodProximity = Mth.lerp(0.06F, floodProximity, targetFloodProximity);

        if (++tickCounter % 5 != 0) {
            return;
        }

        BlockPos eyePos = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        if (!level.hasChunkAt(eyePos)) {
            return;
        }

        // Heightmap-based check catches glass roofs, slabs, stairs, trapdoors, and leaves!
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, eyePos.getX(), eyePos.getZ());
        directlyUnderSky = eyePos.getY() >= surfaceY;
        int depthBelowSurface = Math.max(0, surfaceY - eyePos.getY());

        // 1. Sample sky visibility radially around player (doors/windows softly bleed rain acoustics in)
        float openSum = 0.0F;
        float weightSum = 0.0F;
        int leafHits = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        for (int i = 0; i < SAMPLE_OFFSETS.length; i++) {
            int dx = SAMPLE_OFFSETS[i][0];
            int dz = SAMPLE_OFFSETS[i][1];
            float weight = (i == 0) ? 2.6F : (Math.abs(dx) + Math.abs(dz) <= 2 ? 1.4F : 0.85F);
            int sx = eyePos.getX() + dx;
            int sz = eyePos.getZ() + dz;
            int sy = eyePos.getY() + 1;
            if (level.hasChunkAt(m.set(sx, sy, sz))) {
                int colTop = level.getHeight(Heightmap.Types.MOTION_BLOCKING, sx, sz);
                if (sy >= colTop) {
                    m.set(eyePos.getX() + dx / 2, eyePos.getY(), eyePos.getZ() + dz / 2);
                    if (!level.getBlockState(m).isSolidRender(level, m)) {
                        openSum += weight;
                    } else {
                        openSum += weight * 0.16F;
                    }
                } else {
                    // Check if the overhead cover at this sample is tree leaves (for forest wind rustle!)
                    if (colTop - sy <= 14 && level.getBlockState(m.set(sx, colTop - 1, sz)).is(BlockTags.LEAVES)) {
                        leafHits++;
                    }
                }
            }
            weightSum += weight;
        }
        targetExposure = Mth.clamp(openSum / weightSum, 0.0F, 1.0F);
        targetFoliageDensity = Mth.clamp(leafHits / 6.0F, 0.0F, 1.0F);

        // 2. Scan upward for the nearest roof block overhead & detect deep underground caves
        if (directlyUnderSky) {
            roofMaterial = RoofMaterial.NONE;
            targetRoofStrength = 0.0F;
            targetSurfaceProximity = 1.0F;
        } else {
            RoofMaterial found = RoofMaterial.NONE;
            int foundDist = 20;
            for (int dy = 1; dy <= 16; dy++) {
                m.set(eyePos.getX(), eyePos.getY() + dy, eyePos.getZ());
                BlockState s = level.getBlockState(m);
                if (!s.isAir() && s.getFluidState().isEmpty()
                    && (s.isFaceSturdy(level, m, Direction.DOWN)
                        || s.is(BlockTags.LEAVES) || s.is(Tags.Blocks.GLASS) || s.is(BlockTags.IMPERMEABLE)
                        || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.SLABS) || s.is(BlockTags.STAIRS)
                        || s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS))) {
                    found = classifyRoof(s);
                    foundDist = dy;
                    break;
                }
            }

            if (found != RoofMaterial.NONE) {
                // Distance from this roof up to open sky (thin roof = 1-4 blocks; mountain/cave = 15+ blocks)
                int coverThickness = Math.max(0, surfaceY - (eyePos.getY() + foundDist));
                if (coverThickness <= 5) {
                    roofMaterial = found;
                    targetRoofStrength = Mth.clamp(1.12F - (foundDist / 16.0F) * 0.85F, 0.16F, 1.0F);
                    targetSurfaceProximity = 1.0F;
                } else {
                    roofMaterial = RoofMaterial.STONE;
                    targetRoofStrength = Mth.clamp(1.0F - (coverThickness - 5) / 10.0F, 0.0F, 0.35F);
                    float depthFade = Mth.clamp(1.0F - (coverThickness - 5) / 14.0F, 0.0F, 1.0F);
                    targetSurfaceProximity = Math.max(targetExposure * 1.4F, depthFade);
                }
            } else {
                roofMaterial = RoofMaterial.NONE;
                targetRoofStrength = 0.0F;
                float depthFade = Mth.clamp(1.0F - (depthBelowSurface - 10) / 16.0F, 0.0F, 1.0F);
                targetSurfaceProximity = Math.max(targetExposure * 1.5F, depthFade);
            }
        }
        targetSurfaceProximity = Mth.clamp(targetSurfaceProximity, 0.0F, 1.0F);

        // 3. Check nearby warmth & floodwater proximity
        boolean warm = false;
        int floodHits = 0;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                m.set(eyePos.getX() + dx, eyePos.getY(), eyePos.getZ() + dz);
                if (!level.hasChunkAt(m)) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    m.setY(eyePos.getY() + dy);
                    BlockState s = level.getBlockState(m);
                    if (s.is(ModBlocks.FLOOD_WATER.get())) {
                        floodHits++;
                    }
                    if (!warm && dy >= -1 && (s.is(Blocks.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.MAGMA_BLOCK)
                        || (s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)
                            && !s.is(Blocks.REDSTONE_ORE) && !s.is(Blocks.DEEPSLATE_REDSTONE_ORE)
                            && !s.is(Blocks.REDSTONE_TORCH) && !s.is(Blocks.REDSTONE_WALL_TORCH)
                            && !s.is(Blocks.REDSTONE_LAMP)))) {
                        warm = true;
                    }
                }
            }
        }
        nearHeat = warm;
        targetFloodProximity = Mth.clamp(floodHits / 10.0F, 0.0F, 1.0F);
    }

    private static RoofMaterial classifyRoof(BlockState state) {
        if (state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS)) {
            return RoofMaterial.WOOL;
        }
        if (state.is(BlockTags.LEAVES) || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.HAY_BLOCK)) {
            return RoofMaterial.LEAVES;
        }
        if (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES) || state.is(BlockTags.IMPERMEABLE)) {
            return RoofMaterial.GLASS;
        }
        SoundType st = state.getSoundType();
        String id = state.getBlock().getDescriptionId();
        if (st == SoundType.METAL || st == SoundType.COPPER || st == SoundType.ANVIL
            || st == SoundType.NETHERITE_BLOCK || st == SoundType.CHAIN
            || id.contains("copper") || id.contains("iron")) {
            return RoofMaterial.METAL;
        }
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS) || state.is(BlockTags.WOODEN_SLABS)
            || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_TRAPDOORS)
            || state.is(BlockTags.BAMBOO_BLOCKS) || st == SoundType.WOOD || st == SoundType.BAMBOO_WOOD
            || st == SoundType.CHERRY_WOOD || st == SoundType.NETHER_WOOD) {
            return RoofMaterial.WOOD;
        }
        return RoofMaterial.STONE;
    }

    public static void reset() {
        targetExposure = exposure = 1.0F;
        targetSurfaceProximity = surfaceProximity = 1.0F;
        targetRoofStrength = roofStrength = 0.0F;
        targetFoliageDensity = foliageDensity = 0.0F;
        targetFloodProximity = floodProximity = 0.0F;
        roofMaterial = RoofMaterial.NONE;
        directlyUnderSky = true;
        nearHeat = false;
        tickCounter = 0;
    }

    public static float getExposure() { return exposure; }
    public static float getSurfaceProximity() { return surfaceProximity; }
    public static float getRoofStrength() { return roofStrength; }
    public static float getFoliageDensity() { return foliageDensity; }
    public static float getFloodProximity() { return floodProximity; }
    public static RoofMaterial getRoofMaterial() { return roofMaterial; }
    public static boolean isDirectlyUnderSky() { return directlyUnderSky; }
    public static boolean isNearHeat() { return nearHeat; }

    private ShelterAnalyzer() {}
}
