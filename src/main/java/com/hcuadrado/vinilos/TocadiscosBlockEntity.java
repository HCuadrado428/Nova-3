package com.hcuadrado.vinilos;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * El servidor decide qué suena y cuándo empezó; el cliente lo recibe y reproduce
 * el audio desde el punto que toque. Así sigue por donde iba al volver a entrar.
 */
public class TocadiscosBlockEntity extends BlockEntity {
    /** Margen entre canciones, para no cortar el final si el juego va justo. */
    private static final int MARGEN = 10;

    private ItemStack disco = ItemStack.EMPTY;
    private int cancion = -1; // -1: parado
    private boolean entero;
    private long inicio;

    /** Solo cliente: lo que está sonando en este bloque. */
    public Object sonido;

    public TocadiscosBlockEntity(BlockPos pos, BlockState s) {
        super(Vinilos.TOCADISCOS_BE, pos, s);
    }

    public ItemStack disco() {
        return disco;
    }

    public Album album() {
        return ViniloItem.album(disco);
    }

    public int cancion() {
        return cancion;
    }

    public boolean sonando() {
        return cancion >= 0;
    }

    public boolean entero() {
        return entero;
    }

    public long inicio() {
        return inicio;
    }

    public long transcurrido() {
        return world == null ? 0 : Math.max(0, world.getTime() - inicio);
    }

    public void poner(ItemStack s) {
        disco = s;
        cancion = -1;
        sincronizar();
    }

    public void tickServidor() {
        if (!sonando()) return;
        Album a = album();
        Cancion c = a == null ? null : a.cancion(cancion);
        if (c == null || !c.tieneAudio()) {
            parar();
        } else if (transcurrido() > c.ticks() + MARGEN) {
            int sig = entero ? a.siguienteConAudio(cancion + 1) : -1;
            if (sig < 0) parar();
            else empezar(sig);
        } else if (transcurrido() % 20 == 0 && world instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5,
                    0, world.random.nextInt(4) / 24.0, 0, 0, 1);
        }
    }

    public void accion(Accion accion, int n, PlayerEntity jugador) {
        Album a = album();
        switch (accion) {
            case SACAR -> {
                if (disco.isEmpty()) return;
                ItemStack s = disco;
                disco = ItemStack.EMPTY;
                parar();
                jugador.getInventory().offerOrDrop(s);
            }
            case PARAR -> parar();
            case DISCO_ENTERO -> {
                int i = a == null ? -1 : a.siguienteConAudio(0);
                if (i < 0) return;
                entero = true;
                empezar(i);
            }
            case CANCION -> {
                Cancion c = a == null ? null : a.cancion(n);
                if (c == null || !c.tieneAudio()) return;
                entero = false;
                empezar(n);
            }
            case SIGUIENTE -> {
                if (a == null || !sonando()) return;
                int i = a.siguienteConAudio(cancion + 1);
                if (i >= 0) empezar(i);
                else parar();
            }
            case ANTERIOR -> {
                if (a == null || !sonando()) return;
                // como en un reproductor normal: primero vuelve al principio de la canción
                int i = transcurrido() > 60 ? cancion : a.anteriorConAudio(cancion);
                empezar(i < 0 ? cancion : i);
            }
        }
    }

    private void empezar(int i) {
        cancion = i;
        inicio = world.getTime();
        sincronizar();
    }

    private void parar() {
        cancion = -1;
        sincronizar();
    }

    private void sincronizar() {
        markDirty();
        if (world != null && !world.isClient) world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
    }

    @Override
    protected void writeNbt(NbtCompound n) {
        super.writeNbt(n);
        n.put("Disco", disco.writeNbt(new NbtCompound()));
        n.putInt("Cancion", cancion);
        n.putBoolean("Entero", entero);
        n.putLong("Inicio", inicio);
    }

    @Override
    public void readNbt(NbtCompound n) {
        super.readNbt(n);
        disco = ItemStack.fromNbt(n.getCompound("Disco"));
        cancion = n.contains("Cancion") ? n.getInt("Cancion") : -1;
        entero = n.getBoolean("Entero");
        inicio = n.getLong("Inicio");
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        return createNbt();
    }
}
