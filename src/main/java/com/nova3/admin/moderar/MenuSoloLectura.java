package com.nova3.admin.moderar;

import com.nova3.admin.Panel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.nova3.movil.chats.Agenda;

import java.util.UUID;

/**
 * El inventario (o el cofre de ender) de otro jugador, para mirarlo: un cofre del juego (de 5 filas para el inventario,
 * de 3 para el cofre de ender) en el que no se puede sacar ni meter nada. Lo que se ve está al día (se lee el
 * inventario de verdad en cada tic), pero lo que se enseña son copias.
 *
 * <p>Que no se pueda tocar lo decide el servidor, no la pantalla: cualquier clic que llegue en este menú se ignora
 * ({@link #clicked}), mover con mayúsculas no hace nada ({@link #quickMoveStack}) y el contenedor no deja cambiar nada
 * ({@link Vista}). Si el cliente lo había movido en su pantalla, el juego le vuelve a mandar cómo está de verdad. Se
 * cierra solo cuando el otro sale del servidor o quien mira deja de poder usar la sección Moderar.
 *
 * <p>Al otro se le busca por su id cada vez ({@link #de()}): si muere y reaparece, el juego le da otro objeto de
 * jugador, y lo que se enseña es el inventario del nuevo, no el del viejo.
 *
 * <p>Orden del inventario: tres filas de la mochila, la barra rápida y, en la última fila, casco, peto, grebas, botas y
 * la mano secundaria.
 */
public class MenuSoloLectura extends ChestMenu {

    /** Qué hueco del inventario del jugador se enseña en cada casilla del cofre de 5 filas (-1: ninguno). */
    static final int[] HUECOS_INVENTARIO = new int[45];

    static {
        for (int i = 0; i < 27; i++) HUECOS_INVENTARIO[i] = 9 + i;
        for (int i = 0; i < 9; i++) HUECOS_INVENTARIO[27 + i] = i;
        int[] ultima = {39, 38, 37, 36, 40, -1, -1, -1, -1};
        System.arraycopy(ultima, 0, HUECOS_INVENTARIO, 36, 9);
    }

    private final UUID de;

    public MenuSoloLectura(int id, Inventory delQueMira, ServerPlayer de, boolean ender) {
        super(ender ? MenuType.GENERIC_9x3 : MenuType.GENERIC_9x5, id, delQueMira, new Vista(de.getUUID(), ender), ender ? 3 : 5);
        this.de = de.getUUID();
    }

    /** El jugador que se está mirando, tal como está ahora (el de después de reaparecer), o null si ya no está. */
    static ServerPlayer de(UUID id) {
        ServerPlayer j = Agenda.conectado(id);
        // recién reaparecido, la agenda aún tiene al viejo (se pone al día cada segundo): la lista del servidor ya no
        if (j != null && j.isRemoved()) j = j.server.getPlayerList().getPlayer(id);
        return j == null || j.isRemoved() ? null : j;
    }

    /** Lo que se abre para {@code admin}: el inventario o el cofre de ender de {@code de}. */
    static SimpleMenuProvider para(ServerPlayer de, boolean ender) {
        Component titulo = Component.translatable(ender ? "moderar.nova3.ender_de" : "moderar.nova3.inventario_de", de.getGameProfile().getName());
        return new SimpleMenuProvider((id, inventario, quien) -> new MenuSoloLectura(id, inventario, de, ender), titulo);
    }

    @Override
    public void clicked(int casilla, int boton, ClickType tipo, Player quien) {
        // nada: ni sacar, ni meter, ni tirar, ni cambiar con los números
    }

    @Override
    public ItemStack quickMoveStack(Player quien, int casilla) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack pila, Slot casilla) {
        return false;
    }

    @Override
    public boolean canDragTo(Slot casilla) {
        return false;
    }

    @Override
    public boolean stillValid(Player quien) {
        return de(de) != null && quien instanceof ServerPlayer j && Panel.puede(j, Moderacion.MODERAR)
                && Moderacion.puedeTocar(j, de);
    }

    /** El inventario de un jugador visto a través de un cristal: se lee, pero no se puede cambiar. */
    static final class Vista implements Container {

        private final UUID de;
        private final boolean ender;

        Vista(UUID de, boolean ender) {
            this.de = de;
            this.ender = ender;
        }

        @Override
        public int getContainerSize() {
            return ender ? 27 : 45;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < getContainerSize(); i++)
                if (!getItem(i).isEmpty()) return false;
            return true;
        }

        @Override
        public ItemStack getItem(int casilla) {
            ServerPlayer j = de(de);
            if (j == null || casilla < 0 || casilla >= getContainerSize()) return ItemStack.EMPTY;
            if (ender) return j.getEnderChestInventory().getItem(casilla).copy();
            int hueco = HUECOS_INVENTARIO[casilla];
            return hueco < 0 ? ItemStack.EMPTY : j.getInventory().getItem(hueco).copy();
        }

        @Override
        public ItemStack removeItem(int casilla, int cuantos) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItemNoUpdate(int casilla) {
            return ItemStack.EMPTY;
        }

        @Override
        public void setItem(int casilla, ItemStack pila) {
            // de solo lectura
        }

        @Override
        public boolean canPlaceItem(int casilla, ItemStack pila) {
            return false;
        }

        @Override
        public void setChanged() {}

        @Override
        public boolean stillValid(Player quien) {
            return de(de) != null;
        }

        @Override
        public void clearContent() {}
    }
}
