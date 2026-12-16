package com.realisticrain.weather;

import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

public final class WorldRainEffects {
    private static final int RADIUS = 28;

    public static void tickForPlayer(ServerLevel level, ServerPlayer player, WeatherSavedData data) {
        float intensity = data.getIntensity();
        if (intensity < 0.25F || !level.isRaining()) {
            return;
        }
        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        int samples = intensity >= 0.8F ? 4 : 2;

        for (int i = 0; i < samples; i++) {
            int x = origin.getX() + rand.nextInt(RADIUS * 2 + 1) - RADIUS;
            int z = origin.getZ() + rand.nextInt(RADIUS * 2 + 1) - RADIUS;
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos pos = new BlockPos(x, topY - 1, z);
            if (!level.isLoaded(pos) || !level.canSeeSky(pos.above())) {
                continue;
            }
            Biome biome = level.getBiome(pos.above()).value();
            if (biome.getPrecipitationAt(pos.above()) != Biome.Precipitation.RAIN) {
                continue;
            }

            BlockState state = level.getBlockState(pos);
            BlockState above = level.getBlockState(pos.above());

            // 1. Faster sky-exposed cauldron filling during heavy rain/storms
            if (RainCommonConfig.FASTER_CAULDRON_FILL.get() && intensity >= 0.55F && rand.nextFloat() < 0.08F * intensity) {
                if (state.is(Blocks.CAULDRON)) {
                    level.setBlock(pos, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1), Block.UPDATE_ALL);
                    level.playSound(null, pos, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON, SoundSource.BLOCKS, 0.45F, 1.1F);
                } else if (state.is(Blocks.WATER_CAULDRON)) {
                    int lvl = state.getValue(LayeredCauldronBlock.LEVEL);
                    if (lvl < 3) {
                        level.setBlock(pos, state.setValue(LayeredCauldronBlock.LEVEL, lvl + 1), Block.UPDATE_ALL);
                        level.playSound(null, pos, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON, SoundSource.BLOCKS, 0.45F, 1.15F);
                    }
                }
            }

            // 2. Rapid farmland hydration & gentle crop growth boost
            if (RainCommonConfig.BOOST_CROP_GROWTH.get() && state.is(Blocks.FARMLAND)) {
                int moisture = state.getValue(FarmBlock.MOISTURE);
                if (moisture < 7) {
                    level.setBlock(pos, state.setValue(FarmBlock.MOISTURE, 7), Block.UPDATE_CLIENTS);
                }
                if (above.getBlock() instanceof CropBlock crop && !crop.isMaxAge(above)
                    && intensity >= 0.45F && rand.nextFloat() < 0.055F * intensity) {
                    above.randomTick(level, pos.above(), rand);
                }
            }

            // 3. Exposed lit campfires hiss and may extinguish in severe downpour storms
            if (state.is(Blocks.CAMPFIRE) && state.getValue(CampfireBlock.LIT)) {
                if (intensity >= 0.65F && rand.nextFloat() < 0.35F) {
                    level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.55, pos.getZ() + 0.5,
                        2, 0.18, 0.08, 0.18, 0.02);
                }
                if (RainCommonConfig.EXTINGUISH_CAMPFIRES_IN_STORM.get()
                    && data.getStage() == RainStage.STORM && rand.nextFloat() < 0.045F) {
                    CampfireBlock.dowse(null, level, pos, state);
                    level.setBlock(pos, state.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
                    level.playSound(null, pos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.7F, 0.95F);
                }
            }

            // 4. Optional hardcore: extinguish exposed standing torches in storms
            if (RainCommonConfig.EXTINGUISH_TORCHES_IN_STORM.get()
                && data.getStage() == RainStage.STORM
                && above.is(Blocks.TORCH) && rand.nextFloat() < 0.03F) {
                level.destroyBlock(pos.above(), true);
                level.playSound(null, pos.above(), ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.5F, 1.25F);
            }

            // 5. Extinguish exposed vanilla fire rapidly during heavy rain
            if (above.is(Blocks.FIRE) && intensity >= 0.55F && rand.nextFloat() < 0.25F * intensity) {
                level.removeBlock(pos.above(), false);
                level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5,
                    4, 0.2, 0.1, 0.2, 0.02);
                level.playSound(null, pos.above(), ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.45F, 1.15F);
            }
        }
    }

    private WorldRainEffects() {}
}
