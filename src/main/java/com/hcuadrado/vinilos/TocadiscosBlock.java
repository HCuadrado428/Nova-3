package com.hcuadrado.vinilos;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.HorizontalFacingBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemScatterer;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.function.Consumer;

public class TocadiscosBlock extends BlockWithEntity {
    public static final DirectionProperty FACING = HorizontalFacingBlock.FACING;
    /** Lo rellena el cliente: pone en marcha el sonido según el estado del bloque. */
    public static Consumer<TocadiscosBlockEntity> tickCliente = t -> {};

    public TocadiscosBlock(Settings ajustes) {
        super(ajustes);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext c) {
        return getDefaultState().with(FACING, c.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState s, BlockRotation r) {
        return s.with(FACING, r.rotate(s.get(FACING)));
    }

    @Override
    public BlockState mirror(BlockState s, BlockMirror m) {
        return s.rotate(m.getRotation(s.get(FACING)));
    }

    @Override
    public BlockRenderType getRenderType(BlockState s) {
        return BlockRenderType.MODEL;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState s) {
        return new TocadiscosBlockEntity(pos, s);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World mundo, BlockState s, BlockEntityType<T> tipo) {
        return checkType(tipo, Vinilos.TOCADISCOS_BE, mundo.isClient
                ? (w, p, e, t) -> tickCliente.accept(t)
                : (w, p, e, t) -> t.tickServidor());
    }

    @Override
    public ActionResult onUse(BlockState s, World mundo, BlockPos pos, PlayerEntity jugador, Hand mano, BlockHitResult golpe) {
        if (!(mundo.getBlockEntity(pos) instanceof TocadiscosBlockEntity t)) return ActionResult.PASS;
        if (mundo.isClient) return ActionResult.SUCCESS;
        if (t.disco().isEmpty()) {
            ItemStack enMano = jugador.getStackInHand(mano);
            if (ViniloItem.idAlbum(enMano) == null || !enMano.isOf(Vinilos.VINILO)) {
                jugador.sendMessage(Text.translatable("vinilos.pon_un_vinilo"), true);
                return ActionResult.CONSUME;
            }
            t.poner(enMano.copyWithCount(1));
            if (!jugador.getAbilities().creativeMode) enMano.decrement(1);
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        ServerPlayNetworking.send((ServerPlayerEntity) jugador, Vinilos.PAQUETE_ABRIR, buf);
        return ActionResult.CONSUME;
    }

    @Override
    public void onStateReplaced(BlockState s, World mundo, BlockPos pos, BlockState nuevo, boolean movido) {
        if (!s.isOf(nuevo.getBlock()) && mundo.getBlockEntity(pos) instanceof TocadiscosBlockEntity t) {
            ItemScatterer.spawn(mundo, pos.getX(), pos.getY(), pos.getZ(), t.disco());
        }
        super.onStateReplaced(s, mundo, pos, nuevo, movido);
    }
}
