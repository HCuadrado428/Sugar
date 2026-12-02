package com.sugar.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Rebotador de piedra de la arena de la Bestia. Cuando la Bestia rodando choca contra él, sale
 * despedida más rápido; el rebotador se ilumina un instante, suena y suelta polvo de piedra.
 */
public class StoneBumperBlock extends Block {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");

    public StoneBumperBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    /** Golpe de la Bestia: enciende toda la columna (bloques del rebotador a 2 de distancia) y suena. combo sube el tono. */
    public static void bump(ServerLevel level, BlockPos hit, int combo) {
        for (BlockPos p : BlockPos.betweenClosed(hit.offset(-2, -3, -2), hit.offset(2, 3, 2))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof StoneBumperBlock) {
                level.setBlock(p, s.setValue(LIT, true), 3);
                level.scheduleTick(p.immutable(), s.getBlock(), 8);
            }
        }
        float pitch = Math.min(2.0F, 0.9F + combo * 0.15F);
        level.playSound(null, hit, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 3.0F, pitch);
        level.playSound(null, hit, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.HOSTILE, 2.0F, pitch);
        level.playSound(null, hit, SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.5F, 0.6F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                hit.getX() + 0.5, hit.getY() + 1.0, hit.getZ() + 0.5, 40, 1.0, 1.0, 1.0, 0.2);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) level.setBlock(pos, state.setValue(LIT, false), 3);
    }
}
