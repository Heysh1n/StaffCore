package com.hs1n.staffcore.duty;

import com.hs1n.heynightlib.util.PathSecurity;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.compat.StaffCompat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

public final class ProfileSnapshot {
    private static final String KEY_DIMENSION = "Dimension";
    private static final String KEY_X = "X";
    private static final String KEY_Y = "Y";
    private static final String KEY_Z = "Z";
    private static final String KEY_Y_ROT = "YRot";
    private static final String KEY_X_ROT = "XRot";
    private static final String KEY_GAME_TYPE = "GameType";
    private static final String KEY_EXP_LEVEL = "ExpLevel";
    private static final String KEY_EXP_PROGRESS = "ExpProgress";
    private static final String KEY_TOTAL_EXP = "TotalExp";
    private static final String KEY_HEALTH = "Health";
    private static final String KEY_FOOD_LEVEL = "FoodLevel";
    private static final String KEY_SATURATION = "Saturation";
    private static final String KEY_SELECTED_SLOT = "SelectedSlot";
    private static final String KEY_INVENTORY = "Inventory";
    private static final String KEY_ENDER_CHEST = "EnderChest";
    private static final String KEY_SLOT = "Slot";
    private static final String KEY_STACK = "Stack";

    private static final long MAX_SNAPSHOT_NBT_BYTES = 16L * 1024L * 1024L;

    private ProfileSnapshot() {
    }

    private static Path profilesDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("staffcore")
                .resolve("profiles")
                .toAbsolutePath()
                .normalize();
    }

    public static Path survivalFile(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            throw new IllegalArgumentException("Server and UUID must not be null");
        }
        return PathSecurity.resolveSafeChild(profilesDir(server), uuid + "_survival", ".dat");
    }

    public static Path adminFile(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            throw new IllegalArgumentException("Server and UUID must not be null");
        }
        return PathSecurity.resolveSafeChild(profilesDir(server), uuid + "_admin", ".dat");
    }

    public static boolean hasSurvivalSnapshot(MinecraftServer server, UUID uuid) {
        return server != null && uuid != null && Files.exists(survivalFile(server, uuid));
    }

    public static boolean saveSurvival(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        return writeSnapshot(player, survivalFile(server, player.getUUID()), true);
    }

    public static boolean saveAdmin(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        return writeSnapshot(player, adminFile(server, player.getUUID()), false);
    }

    public static void loadAdminOrEmpty(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        Inventory inv = player.getInventory();
        PlayerEnderChestContainer ec = player.getEnderChestInventory();

        inv.clearContent();
        ec.clearContent();
        player.experienceLevel = 0;
        player.experienceProgress = 0.0f;
        player.totalExperience = 0;

        Path file = adminFile(server, player.getUUID());
        if (Files.exists(file)) {
            try {
                Path safeFile = PathSecurity.assertWithinDirectory(profilesDir(server), file);
                CompoundTag root = NbtIo.readCompressed(safeFile, NbtAccounter.create(MAX_SNAPSHOT_NBT_BYTES));
                RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
                loadContainer(inv, StaffCompat.getCompoundList(root, KEY_INVENTORY), ops);
                loadContainer(ec, StaffCompat.getCompoundList(root, KEY_ENDER_CHEST), ops);
                StaffCompat.setSelectedSlot(inv, StaffCompat.getInt(root, KEY_SELECTED_SLOT, 0));
                player.experienceLevel = StaffCompat.getInt(root, KEY_EXP_LEVEL, 0);
                player.experienceProgress = StaffCompat.getFloat(root, KEY_EXP_PROGRESS, 0.0f);
                player.totalExperience = StaffCompat.getInt(root, KEY_TOTAL_EXP, 0);
            } catch (Exception e) {
                StaffCore.LOGGER.error("Failed to load isolated admin profile for {}", player.getUUID(), e);
            }
        }

        inv.setChanged();
        ec.setChanged();
        player.inventoryMenu.broadcastChanges();
        if (player.connection != null) {
            player.connection.send(new ClientboundSetExperiencePacket(
                    player.experienceProgress,
                    player.totalExperience,
                    player.experienceLevel
            ));
        }
    }

    public static boolean restoreSurvival(
            ServerPlayer player,
            boolean teleportToRespawn,
            boolean disconnecting
    ) {
        MinecraftServer server = StaffCompat.getServer(player);
        Path target = survivalFile(server, player.getUUID());
        if (!Files.exists(target)) {
            return false;
        }

        try {
            Path safeTarget = PathSecurity.assertWithinDirectory(profilesDir(server), target);
            CompoundTag root = NbtIo.readCompressed(safeTarget, NbtAccounter.create(MAX_SNAPSHOT_NBT_BYTES));
            RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);

            // 1. Restore main inventory, armor, offhand, and ender chest
            Inventory inv = player.getInventory();
            PlayerEnderChestContainer ec = player.getEnderChestInventory();
            inv.clearContent();
            ec.clearContent();
            loadContainer(inv, StaffCompat.getCompoundList(root, KEY_INVENTORY), ops);
            loadContainer(ec, StaffCompat.getCompoundList(root, KEY_ENDER_CHEST), ops);
            StaffCompat.setSelectedSlot(inv, StaffCompat.getInt(root, KEY_SELECTED_SLOT, 0));
            inv.setChanged();
            ec.setChanged();
            if (!disconnecting) {
                player.inventoryMenu.broadcastChanges();
            }

            // 2. Restore experience
            int expLevel = StaffCompat.getInt(root, KEY_EXP_LEVEL, 0);
            float expProgress = StaffCompat.getFloat(root, KEY_EXP_PROGRESS, 0.0f);
            int totalExp = StaffCompat.getInt(root, KEY_TOTAL_EXP, 0);
            player.experienceLevel = expLevel;
            player.experienceProgress = expProgress;
            player.totalExperience = totalExp;
            if (!disconnecting && player.connection != null) {
                player.connection.send(new ClientboundSetExperiencePacket(expProgress, totalExp, expLevel));
            }

            // 3. Restore vitals
            float savedHealth = StaffCompat.getFloat(root, KEY_HEALTH, player.getMaxHealth());
            player.setHealth(Math.max(1.0f, Math.min(player.getMaxHealth(), savedHealth)));
            player.getFoodData().setFoodLevel(StaffCompat.getInt(root, KEY_FOOD_LEVEL, 20));
            player.getFoodData().setSaturation(StaffCompat.getFloat(root, KEY_SATURATION, 5.0f));

            // 4. Restore GameType and abilities
            String gameTypeName = StaffCompat.getString(root, KEY_GAME_TYPE, GameType.SURVIVAL.getSerializedName());
            GameType savedGameType = GameType.byName(gameTypeName, GameType.SURVIVAL);
            if (!disconnecting) {
                player.setGameMode(savedGameType);
            } else {
                player.gameMode.changeGameModeForPlayer(savedGameType);
            }
            savedGameType.updatePlayerAbilities(player.getAbilities());
            if (!disconnecting) {
                player.onUpdateAbilities();
            }

            // 5. Restore position: respawn/world spawn (for ADMIN exiting duty) or saved coords (for MODER / recovery)
            if (teleportToRespawn) {
                try {
                    StaffCompat.teleportToRespawnOrWorldSpawn(player);
                    player.resetFallDistance();
                } catch (Exception tpEx) {
                    StaffCore.LOGGER.warn("Respawn teleport failed for {}, keeping current pos", player.getUUID(), tpEx);
                }
            } else {
                String dimStr = StaffCompat.getString(root, KEY_DIMENSION, "minecraft:overworld");
                ResourceKey<Level> targetDim = StaffCompat.parseDimension(dimStr);
                ServerLevel targetLevel = server.getLevel(targetDim);
                if (targetLevel == null) {
                    targetLevel = server.overworld();
                }
                double x = StaffCompat.getDouble(root, KEY_X, player.getX());
                double y = StaffCompat.getDouble(root, KEY_Y, player.getY());
                double z = StaffCompat.getDouble(root, KEY_Z, player.getZ());
                float yRot = StaffCompat.getFloat(root, KEY_Y_ROT, player.getYRot());
                float xRot = StaffCompat.getFloat(root, KEY_X_ROT, player.getXRot());

                ServerLevel currentLevel = StaffCompat.getServerLevel(player);
                if (disconnecting && currentLevel.dimension().equals(targetLevel.dimension())) {
                    player.setPos(x, y, z);
                    player.setYRot(yRot);
                    player.setXRot(xRot);
                    player.resetFallDistance();
                } else {
                    try {
                        StaffCompat.teleportPlayer(player, targetLevel, x, y, z, yRot, xRot);
                        player.resetFallDistance();
                    } catch (Exception tpEx) {
                        StaffCore.LOGGER.warn("Saved pos teleport failed for {}, setting direct pos", player.getUUID(), tpEx);
                        player.setPos(x, y, z);
                        player.setYRot(yRot);
                        player.setXRot(xRot);
                    }
                }
            }

            Files.deleteIfExists(safeTarget);
            return true;
        } catch (Exception e) {
            StaffCore.LOGGER.error("Failed to restore survival snapshot for {}", player.getUUID(), e);
            return false;
        }
    }

    private static boolean writeSnapshot(ServerPlayer player, Path target, boolean includeLocationAndVitals) {
        MinecraftServer server = StaffCompat.getServer(player);
        try {
            Path baseDir = profilesDir(server);
            Path safeTarget = PathSecurity.assertWithinDirectory(baseDir, target);
            Path parent = safeTarget.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            CompoundTag root = new CompoundTag();
            if (includeLocationAndVitals) {
                ServerLevel level = StaffCompat.getServerLevel(player);
                root.putString(KEY_DIMENSION, StaffCompat.dimensionToString(level.dimension()));
                root.putDouble(KEY_X, player.getX());
                root.putDouble(KEY_Y, player.getY());
                root.putDouble(KEY_Z, player.getZ());
                root.putFloat(KEY_Y_ROT, player.getYRot());
                root.putFloat(KEY_X_ROT, player.getXRot());
                root.putString(KEY_GAME_TYPE, player.gameMode.getGameModeForPlayer().getSerializedName());
                root.putFloat(KEY_HEALTH, player.getHealth());
                root.putInt(KEY_FOOD_LEVEL, player.getFoodData().getFoodLevel());
                root.putFloat(KEY_SATURATION, player.getFoodData().getSaturationLevel());
            }

            root.putInt(KEY_EXP_LEVEL, player.experienceLevel);
            root.putFloat(KEY_EXP_PROGRESS, player.experienceProgress);
            root.putInt(KEY_TOTAL_EXP, player.totalExperience);

            Inventory inv = player.getInventory();
            root.putInt(KEY_SELECTED_SLOT, StaffCompat.getSelectedSlot(inv));

            RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            root.put(KEY_INVENTORY, saveContainer(inv, ops));
            root.put(KEY_ENDER_CHEST, saveContainer(player.getEnderChestInventory(), ops));

            Path tmp = PathSecurity.resolveSafeSiblingTemp(baseDir, safeTarget);
            NbtIo.writeCompressed(root, tmp);
            try {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            StaffCore.LOGGER.error("Failed to save profile snapshot {} for {}", target, player.getUUID(), e);
            return false;
        }
    }

    private static ListTag saveContainer(Container container, RegistryOps<Tag> ops) {
        ListTag list = new ListTag();
        int size = container.getContainerSize();
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            int finalSlot = slot;
            ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(encoded -> {
                CompoundTag entry = new CompoundTag();
                entry.putInt(KEY_SLOT, finalSlot);
                entry.put(KEY_STACK, encoded);
                list.add(entry);
            });
        }
        return list;
    }

    private static void loadContainer(Container container, ListTag list, RegistryOps<Tag> ops) {
        int maxSlots = container.getContainerSize();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = StaffCompat.getCompoundAt(list, i);
            int slot = StaffCompat.getInt(entry, KEY_SLOT, -1);
            Tag stackTag = entry.get(KEY_STACK);
            if (slot < 0 || slot >= maxSlots || stackTag == null) {
                continue;
            }
            ItemStack stack = ItemStack.CODEC.parse(ops, stackTag).result().orElse(ItemStack.EMPTY);
            if (!stack.isEmpty()) {
                container.setItem(slot, stack);
            }
        }
    }
}
