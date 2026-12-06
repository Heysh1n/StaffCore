package com.hs1n.staffcore.gui;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class StaffGuiMenu extends ChestMenu {
    public static final int ROWS = 6;
    public static final int SIZE = ROWS * 9;

    public record GuiClick(ServerPlayer viewer, int slot, int button, boolean shiftClick) {
    }

    private final SimpleContainer backing;
    private final Map<Integer, Consumer<GuiClick>> handlers = new HashMap<>();
    private Runnable tickUpdater;
    private int tickCounter;

    public StaffGuiMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(SIZE));
    }

    private StaffGuiMenu(int containerId, Inventory playerInventory, SimpleContainer backing) {
        super(MenuType.GENERIC_9x6, containerId, playerInventory, backing, ROWS);
        this.backing = backing;
    }

    public void setButton(int slot, ItemStack icon, Consumer<GuiClick> onClick) {
        if (slot < 0 || slot >= SIZE) {
            return;
        }
        backing.setItem(slot, icon == null ? ItemStack.EMPTY : icon);
        if (onClick != null) {
            handlers.put(slot, onClick);
        } else {
            handlers.remove(slot);
        }
    }

    public void setDisplay(int slot, ItemStack icon) {
        setButton(slot, icon, null);
    }

    /**
     * Safely replaces the visual item in {@code slot} only if {@code viewer} still has
     * this exact menu open (used for async {@code SkinResolver} skull texture updates).
     */
    public void updateSlotItemIfOpen(ServerPlayer viewer, int slot, ItemStack icon) {
        if (viewer == null || viewer.containerMenu != this || slot < 0 || slot >= SIZE) {
            return;
        }
        backing.setItem(slot, icon == null ? ItemStack.EMPTY : icon);
        this.broadcastChanges();
    }

    public void clearAllSlots() {
        handlers.clear();
        for (int s = 0; s < SIZE; s++) {
            backing.setItem(s, ItemStack.EMPTY);
        }
    }

    public void setTickUpdater(Runnable tickUpdater) {
        this.tickUpdater = tickUpdater;
    }

    public void handleSlotClick(ServerPlayer viewer, int slot, int button, boolean shiftClick) {
        if (slot < 0 || slot >= SIZE) {
            return;
        }
        Consumer<GuiClick> handler = handlers.get(slot);
        if (handler != null) {
            handler.accept(new GuiClick(viewer, slot, button, shiftClick));
        }
    }

    public void onServerTick() {
        if (tickUpdater == null) {
            return;
        }
        tickCounter++;
        if (tickCounter >= 5) {
            tickCounter = 0;
            tickUpdater.run();
            this.broadcastChanges();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return false;
    }

    public static void tickOpenMenus(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof StaffGuiMenu menu) {
                menu.onServerTick();
            }
        }
    }
}
