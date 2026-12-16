package com.realisticwind.block;

import com.realisticwind.client.ClientWindState;
import com.realisticwind.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Decorative hanging wind chime that softly rings pentatonic notes whenever breezes blow past it.
 * Right-click gently rings the chime and cycles its orientation.
 */
public class WindChimeBlock extends Block {
    public static final IntegerProperty INTENSITY = IntegerProperty.create("intensity", 0, 3);
    private static final VoxelShape SHAPE = Block.box(4.5, 1.0, 4.5, 11.5, 16.0, 11.5);

    public WindChimeBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(INTENSITY, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(INTENSITY);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        return aboveState.isFaceSturdy(level, above, Direction.DOWN, SupportType.CENTER)
            || Block.canSupportCenter(level, above, Direction.DOWN);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.UP && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide) {
            int next = (state.getValue(INTENSITY) + 1) % 4;
            level.setBlock(pos, state.setValue(INTENSITY, next), Block.UPDATE_ALL);
            level.playSound(null, pos, ModSounds.WIND_CHIME.get(), SoundSource.BLOCKS,
                0.72F, 0.94F + level.random.nextFloat() * 0.14F);
        } else {
            level.addParticle(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 0.55, pos.getZ() + 0.5,
                level.random.nextDouble(), 0.0, 0.0);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        float speed = ClientWindState.getEffectiveSpeed(1.0F);
        if (speed < 0.18F) {
            return;
        }
        // Check rough outdoor airiness (can see sky within 3 blocks horizontally — ideal for porches/eaves!)
        boolean airy = level.canSeeSky(pos);
        if (!airy) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos np = pos.relative(d, 2);
                if (level.isLoaded(np) && level.canSeeSky(np) && level.getBlockState(pos.relative(d)).isAir()) {
                    airy = true;
                    break;
                }
            }
        }
        if (!airy) {
            return;
        }

        float chance = Mth.clamp((speed - 0.14F) * 0.28F, 0.02F, 0.55F);
        if (random.nextFloat() < chance) {
            float vol = Mth.clamp(0.18F + speed * 0.36F, 0.18F, 0.78F);
            float pitch = 0.96F + random.nextFloat() * 0.10F + Mth.clamp((speed - 0.8F) * 0.08F, 0.0F, 0.10F);
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                ModSounds.WIND_CHIME.get(), SoundSource.BLOCKS, vol, pitch, false);
            if (random.nextFloat() < 0.45F) {
                level.addParticle(ParticleTypes.NOTE,
                    pos.getX() + 0.35 + random.nextDouble() * 0.30,
                    pos.getY() + 0.45,
                    pos.getZ() + 0.35 + random.nextDouble() * 0.30,
                    random.nextDouble(), 0.0, 0.0);
            }
        }
    }
}
