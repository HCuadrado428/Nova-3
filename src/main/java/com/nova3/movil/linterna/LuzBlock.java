package com.nova3.movil.linterna;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * La luz de la linterna del móvil: un bloque invisible que solo da luz. Es del mod (y no {@code minecraft:light}) por
 * dos motivos: así cualquier luz de estas que aparezca en un chunk sin dueño es, seguro, un resto de un cierre brusco
 * y se puede quitar; y así estorba lo mínimo: no se puede tocar, se puede poner cualquier cosa en su sitio, el agua
 * y la lava pasan y se la llevan, y un pistón la atraviesa.
 */
public class LuzBlock extends Block {

    /** Cuánta luz da (1 a 15). */
    public static final IntegerProperty FUERZA = IntegerProperty.create("fuerza", 1, 15);

    public LuzBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FUERZA, 15));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FUERZA);
    }

    @Override
    public RenderShape getRenderShape(BlockState s) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return Shapes.empty();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos p) {
        return true;
    }

    @Override
    public float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) {
        return 1.0F;
    }
}
