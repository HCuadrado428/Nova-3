package com.nova3.admin.eventos.carrera;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * El cofre del tesoro de la búsqueda. Está hecho para que no se pueda conseguir ni duplicar:
 * <ul>
 *   <li><b>no tiene objeto</b>: no se fabrica, no está en ninguna pestaña del creativo, el clic central no da nada y no
 *       se puede dar con {@code /give}. Solo lo coloca el servidor al empezar una búsqueda, donde un admin lo apuntó
 *       desde el panel, y lo quita al acabar;</li>
 *   <li>no suelta nada al romperlo (no tiene tabla de botín), en supervivencia no se puede romper, aguanta las
 *       explosiones, el wither y el dragón no lo rompen y los pistones no lo mueven;</li>
 *   <li>no guarda nada dentro: abrirlo es solo avisar al evento ({@link Busqueda#abrir}), que es quien decide.</li>
 * </ul>
 * Solo lo puede romper en creativo quien tiene la sección Eventos ({@link #puedeRomper}); si se rompe (así, o con un
 * comando), deja de contar ({@link Busqueda#quitado}).
 */
public class CofreTesoro extends HorizontalDirectionalBlock {

    private static final VoxelShape FORMA = Block.box(1, 0, 1, 15, 14, 15);

    public CofreTesoro(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    /** Si ese jugador puede romper un cofre del tesoro: en creativo y con la sección Eventos del panel. */
    public static boolean puedeRomper(Player j) {
        return j instanceof ServerPlayer sj && sj.isCreative() && com.nova3.admin.Panel.puede(sj, com.nova3.admin.Panel.EVENTOS);
    }

    @Override
    public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return FORMA;
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter l, BlockPos p, BlockState s) {
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResult use(BlockState s, Level l, BlockPos p, Player j, InteractionHand m, BlockHitResult h) {
        if (j instanceof ServerPlayer sj && m == InteractionHand.MAIN_HAND) {
            String clave = Busqueda.EVENTO.abrir(sj, p);
            if (!clave.equals(Busqueda.ENCONTRADO)) sj.displayClientMessage(Component.translatable(clave), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState s, Level l, BlockPos p, BlockState nuevo, boolean movido) {
        if (!nuevo.is(this) && l instanceof ServerLevel sl) Busqueda.EVENTO.quitado(sl, p);
        super.onRemove(s, l, p, nuevo, movido);
    }
}
