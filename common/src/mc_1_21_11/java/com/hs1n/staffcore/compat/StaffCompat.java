package com.hs1n.staffcore.compat;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.InteractionEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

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
        PermissionLevel level = PermissionLevel.byId(Math.min(opLevel, PermissionLevel.OWNERS.id()));
        return source.permissions().hasPermission(new Permission.HasCommandLevel(level));
    }

    public static ServerLevel getServerLevel(ServerPlayer player) {
        return player.level();
    }

    public static MinecraftServer getServer(ServerPlayer player) {
        return player.level().getServer();
    }

    public static String getPlayerName(ServerPlayer player) {
        return player.getScoreboardName();
    }

    public static void teleportPlayer(ServerPlayer player, ServerLevel level, double x, double y, double z, float yRot, float xRot) {
        player.teleportTo(level, x, y, z, Set.of(), yRot, xRot, true);
    }

    public static void teleportToRespawnOrWorldSpawn(ServerPlayer player) {
        MinecraftServer server = getServer(player);
        ServerPlayer.RespawnConfig respawnConfig = player.getRespawnConfig();
        if (respawnConfig != null && respawnConfig.respawnData() != null) {
            LevelData.RespawnData data = respawnConfig.respawnData();
            ServerLevel targetLevel = server.getLevel(data.dimension());
            if (targetLevel != null) {
                BlockPos pos = data.pos();
                teleportPlayer(player, targetLevel, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, data.yaw(), data.pitch());
                return;
            }
        }
        ServerLevel overworld = server.overworld();
        LevelData.RespawnData spawn = overworld.getRespawnData();
        BlockPos pos = spawn.pos();
        teleportPlayer(player, overworld, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, spawn.yaw(), spawn.pitch());
    }

    public static ResourceKey<Level> dimensionKey(String namespace, String path) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(namespace, path));
    }

    public static String dimensionToString(ResourceKey<Level> dimension) {
        return dimension.identifier().toString();
    }

    public static ResourceKey<Level> parseDimension(String raw) {
        if (raw == null || raw.isBlank()) {
            return Level.OVERWORLD;
        }
        Identifier id = Identifier.tryParse(raw);
        return id == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, id);
    }

    public static int getSelectedSlot(Inventory inventory) {
        return inventory.getSelectedSlot();
    }

    public static void setSelectedSlot(Inventory inventory, int slot) {
        inventory.setSelectedSlot(Math.max(0, Math.min(8, slot)));
    }

    public static ClientboundPlayerInfoUpdatePacket.Entry copyEntryWithDisplayName(
            ClientboundPlayerInfoUpdatePacket.Entry orig,
            Component displayName
    ) {
        return copyEntryWithProfileAndDisplayName(orig, orig.profile(), displayName);
    }

    public static ClientboundPlayerInfoUpdatePacket.Entry copyEntryWithProfileAndDisplayName(
            ClientboundPlayerInfoUpdatePacket.Entry orig,
            GameProfile profile,
            Component displayName
    ) {
        return new ClientboundPlayerInfoUpdatePacket.Entry(
                orig.profileId(),
                profile != null ? profile : orig.profile(),
                orig.listed(),
                orig.latency(),
                orig.gameMode(),
                displayName,
                orig.showHat(),
                orig.listOrder(),
                orig.chatSession()
        );
    }

    public static GameProfile withTextureProperty(GameProfile orig, Property textures) {
        if (orig == null || textures == null) {
            return orig;
        }
        ImmutableMultimap.Builder<String, Property> builder = ImmutableMultimap.builder();
        PropertyMap existing = orig.properties();
        if (existing != null) {
            for (Map.Entry<String, Property> entry : existing.entries()) {
                if (!"textures".equals(entry.getKey())) {
                    builder.put(entry.getKey(), entry.getValue());
                }
            }
        }
        builder.put("textures", textures);
        return new GameProfile(orig.id(), orig.name(), new PropertyMap(builder.build()));
    }

    public static int getMaxBuildY(ServerLevel level) {
        return level == null ? 320 : level.getMaxY();
    }

    public static void registerDemorganMobSpawnGuard(Predicate<Level> isDemorganLevel) {
        if (isDemorganLevel == null) {
            return;
        }
        EntityEvent.LIVING_CHECK_SPAWN.register((entity, levelAccessor, x, y, z, reason, spawner) -> {
            if (levelAccessor instanceof Level lvl
                    && isDemorganLevel.test(lvl)
                    && reason != EntitySpawnReason.COMMAND) {
                return EventResult.interruptFalse();
            }
            return EventResult.pass();
        });
    }

    public static EntityType<?> mobEntityType(String mobKey) {
        if (mobKey == null || mobKey.isBlank()) {
            return null;
        }
        return switch (mobKey.trim().toLowerCase(Locale.ROOT)) {
            case "pig" -> EntityType.PIG;
            case "cow" -> EntityType.COW;
            case "sheep" -> EntityType.SHEEP;
            case "chicken" -> EntityType.CHICKEN;
            case "wolf" -> EntityType.WOLF;
            case "cat" -> EntityType.CAT;
            case "fox" -> EntityType.FOX;
            case "creeper" -> EntityType.CREEPER;
            case "zombie" -> EntityType.ZOMBIE;
            case "skeleton" -> EntityType.SKELETON;
            case "enderman" -> EntityType.ENDERMAN;
            case "allay" -> EntityType.ALLAY;
            case "axolotl" -> EntityType.AXOLOTL;
            default -> null;
        };
    }

    public static EntityType<Display.TextDisplay> textDisplayType() {
        return EntityType.TEXT_DISPLAY;
    }

    public static EntityType<ItemEntity> itemEntityType() {
        return EntityType.ITEM;
    }

    public static ClientboundTeleportEntityPacket createTeleportPacket(Entity entity) {
        return ClientboundTeleportEntityPacket.teleport(
                entity.getId(),
                PositionMoveRotation.of(entity),
                Set.of(),
                false
        );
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
        level.sendParticles(player, particle, true, false, x, y, z, count, dx, dy, dz, speed);
    }

    public static int getContainerClickSlot(ServerboundContainerClickPacket packet) {
        return packet.slotNum();
    }

    public static int getContainerClickButton(ServerboundContainerClickPacket packet) {
        return packet.buttonNum();
    }

    public static int getContainerClickId(ServerboundContainerClickPacket packet) {
        return packet.containerId();
    }

    public static boolean isContainerThrowClick(ServerboundContainerClickPacket packet) {
        return packet.clickType() == ClickType.THROW || packet.slotNum() == -999;
    }

    public static boolean isContainerQuickMoveClick(ServerboundContainerClickPacket packet) {
        return packet.clickType() == ClickType.QUICK_MOVE;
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
        var cache = server.services().nameToIdCache();
        if (cache == null) {
            return Optional.empty();
        }
        return cache.get(name).map(entry -> new ResolvedIdentity(entry.id(), entry.name()));
    }

    public static String getString(CompoundTag tag, String key, String fallback) {
        return tag.getStringOr(key, fallback);
    }

    public static int getInt(CompoundTag tag, String key, int fallback) {
        return tag.getIntOr(key, fallback);
    }

    public static double getDouble(CompoundTag tag, String key, double fallback) {
        return tag.getDoubleOr(key, fallback);
    }

    public static float getFloat(CompoundTag tag, String key, float fallback) {
        return tag.getFloatOr(key, fallback);
    }

    public static boolean getBoolean(CompoundTag tag, String key, boolean fallback) {
        return tag.getBooleanOr(key, fallback);
    }

    public static ListTag getCompoundList(CompoundTag tag, String key) {
        return tag.getListOrEmpty(key);
    }

    public static CompoundTag getCompoundAt(ListTag list, int index) {
        return list.getCompoundOrEmpty(index);
    }

    public static void registerBlockBreak(BlockBreakCallback callback) {
        BlockEvent.BREAK.register((level, pos, state, player, xp) -> callback.onBlockBreak(level, pos, state, player));
    }

    public static void registerRightClickBlock(BlockClickCallback callback) {
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, face) ->
                toInteractionResult(callback.onBlockClick(player, hand, pos, face)));
    }

    public static void registerLeftClickBlock(BlockClickCallback callback) {
        InteractionEvent.LEFT_CLICK_BLOCK.register((player, hand, pos, face) ->
                toInteractionResult(callback.onBlockClick(player, hand, pos, face)));
    }

    private static InteractionResult toInteractionResult(EventResult result) {
        if (result == null || !result.interruptsFurtherEvaluation()) {
            return InteractionResult.PASS;
        }
        return result.isFalse() ? InteractionResult.FAIL : InteractionResult.SUCCESS;
    }

    public static Holder<MobEffect> slownessEffect() {
        return MobEffects.SLOWNESS;
    }

    public static void clearNeutralAnger(Mob mob, ServerPlayer target) {
        if (mob instanceof NeutralMob neutral && neutral.isAngryAt(target, getServerLevel(target))) {
            neutral.stopBeingAngry();
        }
    }

    public static boolean startRidingForced(ServerPlayer player, Entity vehicle) {
        return player != null && vehicle != null && player.startRiding(vehicle, true, false);
    }

    public static boolean isDismountInput(ServerboundPlayerInputPacket packet) {
        return packet != null && packet.input() != null && packet.input().shift();
    }

    public static Object createResourceId(String namespace, String path) {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    public static boolean hasEntityTag(Entity entity, String tag) {
        return entity != null && tag != null && entity.getTags().contains(tag);
    }

    public static int getTeleportEntityId(ClientboundTeleportEntityPacket packet) {
        return packet.id();
    }

    public static int getMotionEntityId(ClientboundSetEntityMotionPacket packet) {
        return packet.getId();
    }

    public static void applyCustomModelData(ItemStack stack, int customModelData) {
        if (stack == null || stack.isEmpty() || customModelData <= 0) {
            return;
        }
        stack.set(
                DataComponents.CUSTOM_MODEL_DATA,
                new CustomModelData(
                        List.of((float) customModelData),
                        List.of(),
                        List.of(String.valueOf(customModelData)),
                        List.of()
                )
        );
    }

    public static void setEntityInvulnerable(Entity entity, boolean invulnerable) {
        if (entity != null) {
            entity.setInvulnerable(invulnerable);
        }
    }

    public static PushReaction pistonIgnoreReaction() {
        return PushReaction.IGNORE;
    }

    public static InteractionHand getUseItemOnHand(ServerboundUseItemOnPacket packet) {
        return packet.getHand();
    }

    public static BlockHitResult getUseItemOnHitResult(ServerboundUseItemOnPacket packet) {
        return packet.getHitResult();
    }

    public static InteractionHand getUseItemHand(ServerboundUseItemPacket packet) {
        return packet.getHand();
    }

    public static void refreshPlayerTracking(ServerPlayer target) {
        if (target == null) {
            return;
        }
        ServerLevel level = getServerLevel(target);
        if (level == null) {
            return;
        }
        var chunkMap = level.getChunkSource().chunkMap;
        chunkMap.move(target);
        for (ServerPlayer viewer : level.players()) {
            if (viewer != target) {
                chunkMap.move(viewer);
            }
        }
    }
}
