package com.hs1n.staffcore.compat;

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
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
                orig.chatSession()
        );
    }

    public static GameProfile withTextureProperty(GameProfile orig, Property textures) {
        if (orig == null || textures == null) {
            return orig;
        }
        GameProfile copy = new GameProfile(orig.getId(), orig.getName());
        PropertyMap existing = orig.getProperties();
        if (existing != null) {
            for (Map.Entry<String, Property> entry : existing.entries()) {
                if (!"textures".equals(entry.getKey())) {
                    copy.getProperties().put(entry.getKey(), entry.getValue());
                }
            }
        }
        copy.getProperties().put("textures", textures);
        return copy;
    }

    public static int getMaxBuildY(ServerLevel level) {
        return level == null ? 320 : level.getMaxBuildHeight();
    }

    public static void registerDemorganMobSpawnGuard(Predicate<Level> isDemorganLevel) {
        if (isDemorganLevel == null) {
            return;
        }
        EntityEvent.LIVING_CHECK_SPAWN.register((entity, levelAccessor, x, y, z, type, spawner) -> {
            if (levelAccessor instanceof Level lvl
                    && isDemorganLevel.test(lvl)
                    && type != MobSpawnType.COMMAND) {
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

    public static void registerRightClickBlock(BlockClickCallback callback) {
        InteractionEvent.RIGHT_CLICK_BLOCK.register(callback::onBlockClick);
    }

    public static void registerLeftClickBlock(BlockClickCallback callback) {
        InteractionEvent.LEFT_CLICK_BLOCK.register(callback::onBlockClick);
    }

    public static Holder<MobEffect> slownessEffect() {
        return MobEffects.MOVEMENT_SLOWDOWN;
    }

    public static void clearNeutralAnger(Mob mob, ServerPlayer target) {
        if (mob instanceof NeutralMob neutral && neutral.isAngryAt(target)) {
            neutral.stopBeingAngry();
        }
    }

    public static boolean startRidingForced(ServerPlayer player, Entity vehicle) {
        return player != null && vehicle != null && player.startRiding(vehicle, true);
    }

    public static boolean isDismountInput(ServerboundPlayerInputPacket packet) {
        return packet != null && packet.isShiftKeyDown();
    }

    public static Object createResourceId(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    public static boolean hasEntityTag(Entity entity, String tag) {
        return entity != null && tag != null && entity.getTags().contains(tag);
    }

    public static int getTeleportEntityId(ClientboundTeleportEntityPacket packet) {
        return packet.getId();
    }

    public static int getMotionEntityId(ClientboundSetEntityMotionPacket packet) {
        return packet.getId();
    }

    public static void applyCustomModelData(ItemStack stack, int customModelData) {
        if (stack == null || stack.isEmpty() || customModelData <= 0) {
            return;
        }
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(customModelData));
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
