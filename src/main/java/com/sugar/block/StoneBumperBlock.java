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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Rebotador de piedra de la arena de la Bestia: una columna redonda de 3x3x3 hecha de piezas con forma
 * (PART 0-8 en planta, fila a fila; LEVEL 0-2 en altura), no de bloques enteros. Cuando la Bestia rodando choca contra él, sale
 * despedida más rápido; el rebotador se ilumina un instante, suena y suelta polvo de piedra.
 */
public class StoneBumperBlock extends Block {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 8);
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 2);
    private static final VoxelShape[] SHAPES = new VoxelShape[9];

    static {
        // Círculo de 23 px de radio centrado en la columna (48 px), en filas de 4 px, recortado a cada pieza
        for (int part = 0; part < 9; part++) {
            int px = part % 3, pz = part / 3;
            VoxelShape shape = Shapes.empty();
            for (int z0 = 0; z0 < 48; z0 += 4) {
                double zc = z0 + 2, w2 = 23 * 23 - (zc - 24) * (zc - 24);
                if (w2 <= 0) continue;
                double w = Math.sqrt(w2);
                double x0 = Math.max(24 - w, px * 16), x1 = Math.min(24 + w, px * 16 + 16);
                double a = Math.max(z0, pz * 16), b = Math.min(z0 + 4, pz * 16 + 16);
                if (x0 >= x1 || a >= b) continue;
                shape = Shapes.or(shape, Block.box(x0 - px * 16, 0, a - pz * 16, x1 - px * 16, 16, b - pz * 16));
            }
            SHAPES[part] = shape.optimize();
        }
    }

    public StoneBumperBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(PART, 4).setValue(LEVEL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, PART, LEVEL);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES[state.getValue(PART)];
    }

    /** La pieza (dx, dy, dz) de una columna cuyo centro de la base es (0, 0, 0); dx y dz de -1 a 1, dy de 0 a 2. */
    public BlockState piece(int dx, int dy, int dz) {
        return defaultBlockState().setValue(PART, (dz + 1) * 3 + (dx + 1)).setValue(LEVEL, dy);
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
