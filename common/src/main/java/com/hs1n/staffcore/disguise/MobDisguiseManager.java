package com.hs1n.staffcore.disguise;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.mojang.datafixers.util.Pair;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side mob disguise manager for the {@code MEDIA} content-creator role ({@code /mediapanel}).
 * <p>
 * Rewrites outgoing entity spawn and metadata packets for OTHER viewers so the player appears as
 * the chosen vanilla mob while preserving normal first/third-person view and controls for the
 * disguised player themselves. Guarantees clean reset on button click, disconnect/relog, or role removal.
 */
public final class MobDisguiseManager {
    private static final double SYNC_RANGE_SQR = 128.0 * 128.0;
    /**
     * Universal {@link Entity} base {@link SynchedEntityData} indices (0..7: shared flags, air supply,
     * custom name, custom name visibility, silent, noGravity, pose, frozen ticks). Stripping indices
     * >= 8 prevents any LivingEntity/Player serializer mismatch on clients rendering a mob entity.
     */
    private static final int MAX_SAFE_ENTITY_DATA_ID = 7;

    private static final EquipmentSlot[] EQUIPMENT_SLOTS = {
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private static final Map<UUID, MobPreset> ACTIVE_DISGUISES = new ConcurrentHashMap<>();

    public enum MobPreset {
        PIG("pig", "staffcore.media.mob.pig", Items.PORKCHOP),
        COW("cow", "staffcore.media.mob.cow", Items.BEEF),
        SHEEP("sheep", "staffcore.media.mob.sheep", Items.MUTTON),
        CHICKEN("chicken", "staffcore.media.mob.chicken", Items.FEATHER),
        WOLF("wolf", "staffcore.media.mob.wolf", Items.BONE),
        CAT("cat", "staffcore.media.mob.cat", Items.COD),
        FOX("fox", "staffcore.media.mob.fox", Items.SWEET_BERRIES),
        CREEPER("creeper", "staffcore.media.mob.creeper", Items.GUNPOWDER),
        ZOMBIE("zombie", "staffcore.media.mob.zombie", Items.ROTTEN_FLESH),
        SKELETON("skeleton", "staffcore.media.mob.skeleton", Items.ARROW),
        ENDERMAN("enderman", "staffcore.media.mob.enderman", Items.ENDER_PEARL),
        ALLAY("allay", "staffcore.media.mob.allay", Items.AMETHYST_SHARD),
        AXOLOTL("axolotl", "staffcore.media.mob.axolotl", Items.TROPICAL_FISH);

        private final String id;
        private final String langKey;
        private final Item icon;

        MobPreset(String id, String langKey, Item icon) {
            this.id = id;
            this.langKey = langKey;
            this.icon = icon;
        }

        public String id() {
            return id;
        }

        public String langKey() {
            return langKey;
        }

        public Item icon() {
            return icon;
        }

        public EntityType<?> entityType() {
            return StaffCompat.mobEntityType(id);
        }

        public static MobPreset fromId(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (MobPreset preset : values()) {
                if (preset.id.equals(norm) || preset.name().equalsIgnoreCase(norm)) {
                    return preset;
                }
            }
            return null;
        }
    }

    private MobDisguiseManager() {
    }

    public static boolean hasAnyDisguise() {
        return !ACTIVE_DISGUISES.isEmpty();
    }

    public static MobPreset getActiveDisguise(UUID uuid) {
        return uuid == null ? null : ACTIVE_DISGUISES.get(uuid);
    }

    public static boolean isDisguised(UUID uuid) {
        return uuid != null && ACTIVE_DISGUISES.containsKey(uuid);
    }

    public static boolean setDisguise(ServerPlayer player, MobPreset preset) {
        if (player == null || preset == null) {
            return false;
        }
        if (!StaffPermissions.canUseMediaPanel(player)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.common.no_permission"));
            return false;
        }
        EntityType<?> mobType = preset.entityType();
        if (mobType == null) {
            return false;
        }
        ACTIVE_DISGUISES.put(player.getUUID(), preset);
        refreshDisguiseAppearanceForViewers(StaffCompat.getServer(player), player);
        StaffAuditManager.record(player, AuditCategory.COMMAND, "Mob disguise enabled: " + preset.id());
        player.sendSystemMessage(StaffStyle.successKey(
                player,
                "staffcore.media.disguise_set",
                StaffLang.tr(player, preset.langKey())
        ));
        return true;
    }

    public static boolean clearDisguise(ServerPlayer player, boolean notify) {
        if (player == null) {
            return false;
        }
        MobPreset removed = ACTIVE_DISGUISES.remove(player.getUUID());
        if (removed == null) {
            if (notify) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.media.disguise_none"));
            }
            return false;
        }
        refreshDisguiseAppearanceForViewers(StaffCompat.getServer(player), player);
        StaffAuditManager.record(player, AuditCategory.COMMAND, "Mob disguise reset (was " + removed.id() + ")");
        if (notify) {
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.media.disguise_reset"));
        }
        return true;
    }

    public static void clearDisguiseByUuid(MinecraftServer server, UUID uuid) {
        if (uuid == null) {
            return;
        }
        MobPreset removed = ACTIVE_DISGUISES.remove(uuid);
        if (removed != null && server != null) {
            ServerPlayer online = server.getPlayerList().getPlayer(uuid);
            if (online != null) {
                refreshDisguiseAppearanceForViewers(server, online);
            }
        }
    }

    public static void onPlayerQuit(ServerPlayer player) {
        if (player != null) {
            ACTIVE_DISGUISES.remove(player.getUUID());
        }
    }

    public static void clearAll() {
        ACTIVE_DISGUISES.clear();
    }

    /**
     * Checks if an outgoing packet for a disguised player should be suppressed for {@code viewer}
     * (e.g. equipment packets or player-only synched metadata updates that have no universal Entity fields).
     */
    public static boolean shouldDropOutgoingPacket(ServerPlayer viewer, Packet<?> packet) {
        if (viewer == null || packet == null || ACTIVE_DISGUISES.isEmpty()) {
            return false;
        }
        if (packet instanceof ClientboundSetEquipmentPacket equipPacket) {
            ServerPlayer target = findDisguisedTargetByEntityId(viewer, equipPacket.getEntity());
            return target != null && !target.getUUID().equals(viewer.getUUID());
        }
        if (packet instanceof ClientboundSetEntityDataPacket dataPacket) {
            ServerPlayer target = findDisguisedTargetByEntityId(viewer, dataPacket.id());
            if (target != null && !target.getUUID().equals(viewer.getUUID())) {
                return filterSafeEntityData(dataPacket.packedItems()).isEmpty();
            }
        }
        return false;
    }

    /**
     * Rewrites {@link ClientboundAddEntityPacket} and {@link ClientboundSetEntityDataPacket}
     * for other viewers so a disguised {@code MEDIA} player renders cleanly as the selected mob.
     * Never alters packets sent to the disguised player themselves.
     */
    public static Packet<? super ClientGamePacketListener> rewriteOutgoingPacket(
            ServerPlayer viewer,
            Packet<? super ClientGamePacketListener> packet
    ) {
        if (viewer == null || packet == null || ACTIVE_DISGUISES.isEmpty()) {
            return packet;
        }
        if (packet instanceof ClientboundAddEntityPacket addPacket) {
            ServerPlayer target = findDisguisedTargetByUuidOrId(viewer, addPacket.getUUID(), addPacket.getId());
            if (target == null || target.getUUID().equals(viewer.getUUID())) {
                return packet;
            }
            MobPreset preset = ACTIVE_DISGUISES.get(target.getUUID());
            EntityType<?> mobType = preset != null ? preset.entityType() : null;
            if (mobType == null) {
                return packet;
            }
            return new ClientboundAddEntityPacket(
                    target.getId(),
                    target.getUUID(),
                    target.getX(),
                    target.getY(),
                    target.getZ(),
                    target.getXRot(),
                    target.getYRot(),
                    mobType,
                    0,
                    target.getDeltaMovement(),
                    target.getYHeadRot()
            );
        }
        if (packet instanceof ClientboundSetEntityDataPacket dataPacket) {
            ServerPlayer target = findDisguisedTargetByEntityId(viewer, dataPacket.id());
            if (target == null || target.getUUID().equals(viewer.getUUID())) {
                return packet;
            }
            List<SynchedEntityData.DataValue<?>> safeItems = filterSafeEntityData(dataPacket.packedItems());
            return new ClientboundSetEntityDataPacket(dataPacket.id(), safeItems);
        }
        return packet;
    }

    public static List<SynchedEntityData.DataValue<?>> filterSafeEntityData(
            List<SynchedEntityData.DataValue<?>> items
    ) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<SynchedEntityData.DataValue<?>> filtered = new ArrayList<>(Math.min(items.size(), 8));
        for (SynchedEntityData.DataValue<?> value : items) {
            if (value != null && value.id() >= 0 && value.id() <= MAX_SAFE_ENTITY_DATA_ID) {
                filtered.add(value);
            }
        }
        return filtered;
    }

    /**
     * Respawns {@code target} for every other online viewer in the same dimension within tracking range
     * so mob disguise switches and resets take effect instantaneously.
     */
    public static void refreshDisguiseAppearanceForViewers(MinecraftServer server, ServerPlayer target) {
        if (server == null || target == null) {
            return;
        }
        ServerLevel level = StaffCompat.getServerLevel(target);
        if (level == null) {
            return;
        }
        MobPreset preset = ACTIVE_DISGUISES.get(target.getUUID());
        EntityType<?> spawnType = preset != null && preset.entityType() != null
                ? preset.entityType()
                : target.getType();

        ClientboundRemoveEntitiesPacket removePacket = new ClientboundRemoveEntitiesPacket(target.getId());
        ClientboundAddEntityPacket spawnPacket = new ClientboundAddEntityPacket(
                target.getId(),
                target.getUUID(),
                target.getX(),
                target.getY(),
                target.getZ(),
                target.getXRot(),
                target.getYRot(),
                spawnType,
                0,
                target.getDeltaMovement(),
                target.getYHeadRot()
        );

        List<SynchedEntityData.DataValue<?>> allData = target.getEntityData().getNonDefaultValues();
        List<SynchedEntityData.DataValue<?>> metadataToSend = preset != null
                ? filterSafeEntityData(allData)
                : (allData != null ? allData : List.of());
        ClientboundSetEntityDataPacket dataPacket = metadataToSend.isEmpty()
                ? null
                : new ClientboundSetEntityDataPacket(target.getId(), metadataToSend);

        byte headRotByte = (byte) Math.floor(target.getYHeadRot() * 256.0F / 360.0F);
        ClientboundRotateHeadPacket headPacket = new ClientboundRotateHeadPacket(target, headRotByte);
        ClientboundSetEquipmentPacket realEquipPacket = preset == null ? createRealEquipmentPacket(target) : null;

        for (ServerPlayer viewer : level.players()) {
            if (viewer == target || viewer.connection == null) {
                continue;
            }
            if (DisguiseManager.shouldHideVanishedFrom(viewer, target)) {
                continue;
            }
            if (viewer.distanceToSqr(target) > SYNC_RANGE_SQR) {
                continue;
            }
            viewer.connection.send(removePacket);
            viewer.connection.send(spawnPacket);
            if (dataPacket != null) {
                viewer.connection.send(dataPacket);
            }
            viewer.connection.send(headPacket);
            if (realEquipPacket != null) {
                viewer.connection.send(realEquipPacket);
            }
        }
        StaffCompat.refreshPlayerTracking(target);
    }

    private static ClientboundSetEquipmentPacket createRealEquipmentPacket(ServerPlayer target) {
        List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>(EQUIPMENT_SLOTS.length);
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            slots.add(Pair.of(slot, target.getItemBySlot(slot).copy()));
        }
        return new ClientboundSetEquipmentPacket(target.getId(), slots);
    }

    private static ServerPlayer findDisguisedTargetByUuidOrId(ServerPlayer viewer, UUID uuid, int entityId) {
        if (uuid != null && ACTIVE_DISGUISES.containsKey(uuid)) {
            MinecraftServer server = StaffCompat.getServer(viewer);
            if (server != null) {
                ServerPlayer found = server.getPlayerList().getPlayer(uuid);
                if (found != null) {
                    return found;
                }
            }
        }
        return findDisguisedTargetByEntityId(viewer, entityId);
    }

    private static ServerPlayer findDisguisedTargetByEntityId(ServerPlayer viewer, int entityId) {
        ServerLevel level = StaffCompat.getServerLevel(viewer);
        if (level != null) {
            Entity entity = level.getEntity(entityId);
            if (entity instanceof ServerPlayer sp && ACTIVE_DISGUISES.containsKey(sp.getUUID())) {
                return sp;
            }
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        if (server != null) {
            for (UUID disguisedId : ACTIVE_DISGUISES.keySet()) {
                ServerPlayer sp = server.getPlayerList().getPlayer(disguisedId);
                if (sp != null && sp.getId() == entityId) {
                    return sp;
                }
            }
        }
        return null;
    }
}
