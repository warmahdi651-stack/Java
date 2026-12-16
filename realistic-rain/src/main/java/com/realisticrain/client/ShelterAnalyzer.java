package com.realisticrain.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.Tags;

/**
 * Lightweight cached sky-exposure & overhead roof-material scanner for realistic
 * indoor/outdoor acoustics, camera droplets, and shelter-aware fog.
 */
public final class ShelterAnalyzer {
    public enum RoofMaterial {
        NONE,
        WOOD,
        METAL,
        GLASS,
        LEAVES,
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
    private static float targetRoofStrength = 0.0F;
    private static float roofStrength = 0.0F;
    private static RoofMaterial roofMaterial = RoofMaterial.NONE;
    private static boolean directlyUnderSky = true;
    private static boolean nearHeat = false;
    private static int tickCounter = 0;

    public static void tick(ClientLevel level, Player player) {
        exposure = Mth.lerp(0.08F, exposure, targetExposure);
        roofStrength = Mth.lerp(0.08F, roofStrength, targetRoofStrength);

        if (++tickCounter % 5 != 0) {
            return;
        }

        BlockPos eyePos = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        directlyUnderSky = level.canSeeSky(eyePos);

        // 1. Sample sky visibility in a small radial pattern around player (doors/windows softly bleed rain in!)
        float openSum = 0.0F;
        float weightSum = 0.0F;
        for (int i = 0; i < SAMPLE_OFFSETS.length; i++) {
            int dx = SAMPLE_OFFSETS[i][0];
            int dz = SAMPLE_OFFSETS[i][1];
            float weight = (i == 0) ? 2.5F : (Math.abs(dx) + Math.abs(dz) <= 2 ? 1.4F : 0.85F);
            BlockPos sp = eyePos.offset(dx, 1, dz);
            if (level.canSeeSky(sp)) {
                // Verify player isn't blocked by a thick wall right between eyePos and sp
                BlockPos mid = eyePos.offset(dx / 2, 0, dz / 2);
                if (!level.getBlockState(mid).isSolidRender(level, mid)) {
                    openSum += weight;
                } else {
                    openSum += weight * 0.20F;
                }
            }
            weightSum += weight;
        }
        targetExposure = Mth.clamp(openSum / weightSum, 0.0F, 1.0F);

        // 2. Scan upward directly above (and 1 block around) for the roof block hit by rain
        if (directlyUnderSky) {
            roofMaterial = RoofMaterial.NONE;
            targetRoofStrength = 0.0F;
        } else {
            RoofMaterial found = RoofMaterial.NONE;
            int foundDist = 20;
            for (int dy = 1; dy <= 16; dy++) {
                BlockPos up = eyePos.above(dy);
                BlockState s = level.getBlockState(up);
                if (!s.isAir() && s.getFluidState().isEmpty()
                    && (s.isFaceSturdy(level, up, net.minecraft.core.Direction.DOWN)
                        || s.is(BlockTags.LEAVES) || s.is(Tags.Blocks.GLASS)
                        || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.SLABS) || s.is(BlockTags.STAIRS))) {
                    found = classifyRoof(s);
                    foundDist = dy;
                    break;
                }
            }
            // Only amplify roof patter when the roof itself is reasonably near the open sky (not 40 blocks deep in a cave!)
            if (found != RoofMaterial.NONE) {
                BlockPos roofPos = eyePos.above(foundDist);
                boolean roofNearSky = false;
                for (int check = 1; check <= 5; check++) {
                    if (level.canSeeSky(roofPos.above(check))) {
                        roofNearSky = true;
                        break;
                    }
                }
                if (roofNearSky) {
                    roofMaterial = found;
                    targetRoofStrength = Mth.clamp(1.12F - (foundDist / 16.0F) * 0.85F, 0.15F, 1.0F);
                } else {
                    // Deep underground: quiet muffled stone only, attenuated strongly
                    roofMaterial = RoofMaterial.STONE;
                    targetRoofStrength = 0.0F;
                    targetExposure *= 0.25F;
                }
            } else {
                roofMaterial = RoofMaterial.NONE;
                targetRoofStrength = 0.0F;
            }
        }

        // 3. Check nearby warmth for faster drying when indoors by a fire/furnace
        boolean warm = false;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3 && !warm; dx++) {
            for (int dy = -1; dy <= 2 && !warm; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    m.set(eyePos.getX() + dx, eyePos.getY() + dy, eyePos.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    if (s.is(Blocks.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.MAGMA_BLOCK)
                        || (s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT))) {
                        warm = true;
                        break;
                    }
                }
            }
        }
        nearHeat = warm;
    }

    private static RoofMaterial classifyRoof(BlockState state) {
        if (state.is(BlockTags.LEAVES) || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.HAY_BLOCK)) {
            return RoofMaterial.LEAVES;
        }
        if (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES) || state.is(BlockTags.IMPERMEABLE)) {
            return RoofMaterial.GLASS;
        }
        SoundType st = state.getSoundType();
        if (st == SoundType.METAL || st == SoundType.COPPER || st == SoundType.ANVIL
            || st == SoundType.NETHERITE_BLOCK || st == SoundType.CHAIN
            || state.getBlock().getDescriptionId().contains("copper")
            || state.getBlock().getDescriptionId().contains("iron")) {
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
        targetRoofStrength = roofStrength = 0.0F;
        roofMaterial = RoofMaterial.NONE;
        directlyUnderSky = true;
        nearHeat = false;
        tickCounter = 0;
    }

    public static float getExposure() { return exposure; }
    public static float getRoofStrength() { return roofStrength; }
    public static RoofMaterial getRoofMaterial() { return roofMaterial; }
    public static boolean isDirectlyUnderSky() { return directlyUnderSky; }
    public static boolean isNearHeat() { return nearHeat; }

    private ShelterAnalyzer() {}
}
