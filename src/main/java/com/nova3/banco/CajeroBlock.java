package com.nova3.banco;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * El cajero automático: un bloque que mira hacia quien lo pone. Al usarlo, el servidor le abre al jugador la pantalla
 * del cajero; el bloque no guarda nada (el dinero está en el banco, no dentro de él), así que romperlo no pierde nada.
 */
public class CajeroBlock extends HorizontalDirectionalBlock {

    /** La forma para cada dirección: el cuerpo pegado atrás, y delante la repisa del teclado y la visera. */
    private static final VoxelShape[] FORMAS = new VoxelShape[4];

    static {
        for (Direction d : Direction.Plane.HORIZONTAL)
            FORMAS[d.get2DDataValue()] = Shapes.or(caja(d, 1, 0, 4, 15, 16, 16), caja(d, 2, 5, 1, 14, 6.5, 4), caja(d, 1, 13, 1, 15, 15, 4));
    }

    /** Una caja dada como en el modelo (mirando al norte), girada hacia {@code d}. */
    private static VoxelShape caja(Direction d, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (d) {
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    public CajeroBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return FORMAS[s.getValue(FACING).get2DDataValue()];
    }

    @Override
    public InteractionResult use(BlockState s, Level l, BlockPos p, Player j, InteractionHand m, BlockHitResult h) {
        if (!Cajero.activo()) return InteractionResult.PASS;
        if (j instanceof ServerPlayer sj) Cajero.abrir(sj, p);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
