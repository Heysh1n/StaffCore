package com.hs1n.staffcore.compat;

import dev.architectury.event.events.common.BlockEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.Level;

import java.util.Optional;

public final class StaffCompat {
    private StaffCompat() {
    }

    public static boolean hasOpLevel(CommandSourceStack source, int opLevel) {
        if (source == null) {
            return false;
        }
        if (opLevel <= 0) {
            return true;
        }
        return source.hasPermission(opLevel);
    }

    public static ServerLevel getServerLevel(ServerPlayer player) {
        return player.serverLevel();
    }

    public static MinecraftServer getServer(ServerPlayer player) {
        return player.serverLevel().getServer();
    }

    public static String getPlayerName(ServerPlayer player) {
        return player.getScoreboardName();
    }

    public static void teleportPlayer(ServerPlayer player, ServerLevel level, double x, double y, double z, float yRot, float xRot) {
        player.teleportTo(level, x, y, z, yRot, xRot);
    }

    public static void teleportToRespawnOrWorldSpawn(ServerPlayer player) {
        MinecraftServer server = getServer(player);
        BlockPos respawnPos = player.getRespawnPosition();
        if (respawnPos != null) {
            ResourceKey<Level> respawnDim = player.getRespawnDimension();
            ServerLevel targetLevel = server.getLevel(respawnDim);
            if (targetLevel != null) {
                teleportPlayer(player, targetLevel, respawnPos.getX() + 0.5, respawnPos.getY() + 0.5, respawnPos.getZ() + 0.5, player.getRespawnAngle(), 0.0f);
                return;
            }
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        teleportPlayer(player, overworld, spawn.getX() + 0.5, spawn.getY() + 0.5, spawn.getZ() + 0.5, overworld.getSharedSpawnAngle(), 0.0f);
    }

    public static ResourceKey<Level> dimensionKey(String namespace, String path) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    public static String dimensionToString(ResourceKey<Level> dimension) {
        return dimension.location().toString();
    }

    public static ResourceKey<Level> parseDimension(String raw) {
        if (raw == null || raw.isBlank()) {
            return Level.OVERWORLD;
        }
        ResourceLocation id = ResourceLocation.tryParse(raw);
        return id == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, id);
    }

    public static int getSelectedSlot(Inventory inventory) {
        return inventory.selected;
    }

    public static void setSelectedSlot(Inventory inventory, int slot) {
        inventory.selected = Math.max(0, Math.min(8, slot));
    }

    public static ClientboundPlayerInfoUpdatePacket.Entry copyEntryWithDisplayName(
            ClientboundPlayerInfoUpdatePacket.Entry orig,
            Component displayName
    ) {
        return new ClientboundPlayerInfoUpdatePacket.Entry(
                orig.profileId(),
                orig.profile(),
                orig.listed(),
                orig.latency(),
                orig.gameMode(),
                displayName,
                orig.chatSession()
        );
    }

    public static EntityType<Display.TextDisplay> textDisplayType() {
        return EntityType.TEXT_DISPLAY;
    }

    public static EntityType<ItemEntity> itemEntityType() {
        return EntityType.ITEM;
    }

    public static ClientboundTeleportEntityPacket createTeleportPacket(Entity entity) {
        return new ClientboundTeleportEntityPacket(entity);
    }

    public static <T extends ParticleOptions> void sendParticlesToPlayer(
            ServerLevel level,
            ServerPlayer player,
            T particle,
            double x,
            double y,
            double z,
            int count,
            double dx,
            double dy,
            double dz,
            double speed
    ) {
        level.sendParticles(player, particle, true, x, y, z, count, dx, dy, dz, speed);
    }

    public static int getContainerClickSlot(ServerboundContainerClickPacket packet) {
        return packet.getSlotNum();
    }

    public static int getContainerClickButton(ServerboundContainerClickPacket packet) {
        return packet.getButtonNum();
    }

    public static int getContainerClickId(ServerboundContainerClickPacket packet) {
        return packet.getContainerId();
    }

    public static boolean isContainerThrowClick(ServerboundContainerClickPacket packet) {
        return packet.getClickType() == ClickType.THROW || packet.getSlotNum() == -999;
    }

    public static boolean isContainerQuickMoveClick(ServerboundContainerClickPacket packet) {
        return packet.getClickType() == ClickType.QUICK_MOVE;
    }

    public static void setWorldTime(ServerLevel level, long dayTime) {
        if (level != null) {
            level.setDayTime(dayTime);
        }
    }

    public static void setWeather(ServerLevel level, boolean rain, boolean thunder, int durationTicks) {
        if (level != null) {
            level.setWeatherParameters(rain ? 0 : durationTicks, rain ? durationTicks : 0, rain, thunder);
        }
    }

    public static Optional<ResolvedIdentity> findOfflinePlayer(MinecraftServer server, String name) {
        if (server == null || name == null || name.isBlank()) {
            return Optional.empty();
        }
        var cache = server.getProfileCache();
        if (cache == null) {
            return Optional.empty();
        }
        return cache.get(name).map(profile -> new ResolvedIdentity(profile.getId(), profile.getName()));
    }

    public static String getString(CompoundTag tag, String key, String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? tag.getString(key) : fallback;
    }

    public static int getInt(CompoundTag tag, String key, int fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getInt(key) : fallback;
    }

    public static double getDouble(CompoundTag tag, String key, double fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(key) : fallback;
    }

    public static float getFloat(CompoundTag tag, String key, float fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getFloat(key) : fallback;
    }

    public static boolean getBoolean(CompoundTag tag, String key, boolean fallback) {
        return tag.contains(key) ? tag.getBoolean(key) : fallback;
    }

    public static ListTag getCompoundList(CompoundTag tag, String key) {
        return tag.getList(key, Tag.TAG_COMPOUND);
    }

    public static CompoundTag getCompoundAt(ListTag list, int index) {
        return list.getCompound(index);
    }

    public static void registerBlockBreak(BlockBreakCallback callback) {
        BlockEvent.BREAK.register((level, pos, state, player, xp) -> callback.onBlockBreak(level, pos, state, player));
    }

    public static Holder<MobEffect> slownessEffect() {
        return MobEffects.MOVEMENT_SLOWDOWN;
    }

    public static void clearNeutralAnger(Mob mob, ServerPlayer target) {
        if (mob instanceof NeutralMob neutral && neutral.isAngryAt(target)) {
            neutral.stopBeingAngry();
        }
    }
}
