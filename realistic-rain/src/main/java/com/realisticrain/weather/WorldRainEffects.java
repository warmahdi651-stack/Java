package com.realisticrain.weather;

import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.util.List;

public final class WorldRainEffects {
    private static final int RADIUS = 28;

    public static void tickForPlayer(ServerLevel level, ServerPlayer player, WeatherSavedData data) {
        float intensity = data.getIntensity();
        if (intensity < 0.25F || !level.getLevelData().isRaining()) {
            return;
        }
        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        int samples = intensity >= 0.8F ? 4 : 2;
        BlockPos.MutableBlockPos loadCheck = new BlockPos.MutableBlockPos();

        for (int i = 0; i < samples; i++) {
            int x = origin.getX() + rand.nextInt(RADIUS * 2 + 1) - RADIUS;
            int z = origin.getZ() + rand.nextInt(RADIUS * 2 + 1) - RADIUS;
            if (!level.isLoaded(loadCheck.set(x, origin.getY(), z))) {
                continue;
            }
            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos pos = new BlockPos(x, topY - 1, z);
            BlockPos abovePos = pos.above();
            if (!PuddleManager.isExposedToRain(level, abovePos)) {
                continue;
            }
            Biome biome = level.getBiome(abovePos).value();
            if (biome.getPrecipitationAt(abovePos) != Biome.Precipitation.RAIN) {
                continue;
            }

            BlockState state = level.getBlockState(pos);
            BlockState above = level.getBlockState(abovePos);

            // 1. Faster sky-exposed cauldron filling during heavy rain/storms
            if (RainCommonConfig.FASTER_CAULDRON_FILL.get() && intensity >= 0.55F && rand.nextFloat() < 0.085F * intensity) {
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
                    above.randomTick(level, abovePos, rand);
                }
            }

            // 3. Gently accelerate oxidation on exposed unwaxed copper blocks in heavy rain/storms
            if (RainCommonConfig.ACCELERATE_COPPER_OXIDATION.get() && intensity >= 0.72F
                && state.getBlock() instanceof WeatheringCopper && state.isRandomlyTicking()
                && rand.nextFloat() < 0.045F * intensity) {
                state.randomTick(level, pos, rand);
            }

            // 4. Dry sponges left uncovered in heavy rain/storms slowly soak into wet sponges
            if (RainCommonConfig.SOAK_EXPOSED_SPONGES.get() && intensity >= 0.78F
                && state.is(Blocks.SPONGE) && rand.nextFloat() < 0.025F * intensity) {
                level.setBlock(pos, Blocks.WET_SPONGE.defaultBlockState(), Block.UPDATE_ALL);
                level.playSound(null, pos, ModSounds.PUDDLE_STEP.get(), SoundSource.BLOCKS, 0.45F, 0.82F);
            }

            // 5. Exposed lit campfires hiss and may extinguish in severe downpour/hail storms
            if (state.is(Blocks.CAMPFIRE) && state.getValue(CampfireBlock.LIT)) {
                if (intensity >= 0.65F && rand.nextFloat() < 0.35F) {
                    level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.55, pos.getZ() + 0.5,
                        2, 0.18, 0.08, 0.18, 0.02);
                }
                if (RainCommonConfig.EXTINGUISH_CAMPFIRES_IN_STORM.get()
                    && data.getStage().isStormy() && rand.nextFloat() < 0.04F) {
                    CampfireBlock.dowse(null, level, pos, state);
                    level.setBlock(pos, state.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
                    level.playSound(null, pos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.7F, 0.95F);
                }
            }

            // 6. Optional hardcore: extinguish exposed standing torches in storms
            if (RainCommonConfig.EXTINGUISH_TORCHES_IN_STORM.get()
                && data.getStage().isStormy()
                && above.is(Blocks.TORCH) && rand.nextFloat() < 0.03F) {
                level.destroyBlock(abovePos, true);
                level.playSound(null, abovePos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.5F, 1.25F);
            }

            // 7. Extinguish exposed vanilla fire rapidly during heavy rain
            if (above.is(Blocks.FIRE) && intensity >= 0.55F && rand.nextFloat() < 0.25F * intensity) {
                level.removeBlock(abovePos, false);
                level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.15, pos.getZ() + 0.5,
                    4, 0.2, 0.1, 0.2, 0.02);
                level.playSound(null, abovePos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.45F, 1.15F);
            }
        }
    }

    /**
     * Subtle physical gust push on exposed dropped items (and a very gentle breeze tug on airborne/walking players)
     * during intense STORM/HAIL gusts. Never nudges players who are sneaking, flying, riding, or indoors.
     */
    public static void applyStormWindPush(ServerLevel level, ServerPlayer player, WeatherSavedData data) {
        if (!RainCommonConfig.ENABLE_WIND_PUSH.get() || !data.getStage().isStormy()) {
            return;
        }
        if (RainCommonConfig.COORDINATE_WITH_REALISTIC_WIND.get() && ModList.get().isLoaded("realisticwind")) {
            return; // Let Realistic Wind handle coordinated physical gusts without double-pushing
        }
        float baseWind = data.getWindBaseSpeed();
        if (baseWind < 0.75F) {
            return;
        }
        // Only during peak organic gust pulses so it feels like real sudden gusts, not constant conveyor push
        double t = level.getGameTime() * 0.032;
        float gust = (float) (0.52 * Math.sin(t) + 0.30 * Math.sin(t * 2.17 + 1.3) + 0.18 * Math.sin(t * 4.03 + 2.7));
        if (gust < 0.35F) {
            return;
        }
        float pushMag = Mth.clamp((gust - 0.35F) * baseWind, 0.0F, 1.0F);
        double wx = Mth.cos(data.getWindAngle());
        double wz = Mth.sin(data.getWindAngle());

        // Gently push exposed dropped items nearby
        AABB box = player.getBoundingBox().inflate(12.0);
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, box,
            e -> !e.isInWater() && PuddleManager.isExposedToRain(level, e.blockPosition()));
        for (ItemEntity item : items) {
            Vec3 v = item.getDeltaMovement();
            item.setDeltaMovement(v.x + wx * pushMag * 0.014, v.y, v.z + wz * pushMag * 0.014);
        }

        // Very subtle breeze tug on exposed players (disabled when sneaking, flying, swimming, creative, or under cover)
        if (!player.isShiftKeyDown() && !player.getAbilities().flying && !player.isInWater()
            && !player.isPassenger() && !player.isFallFlying()
            && PuddleManager.isExposedToRain(level, player.blockPosition().above())) {
            Vec3 v = player.getDeltaMovement();
            double strength = player.onGround() ? 0.0085 : 0.0055;
            player.setDeltaMovement(v.x + wx * pushMag * strength, v.y, v.z + wz * pushMag * strength);
            player.hurtMarked = true;
        }
    }

    private WorldRainEffects() {}
}
