package com.hs1n.staffcore.disguise;

import com.hs1n.heynightlib.util.SkinResolver;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.mixin.ClientboundPlayerInfoUpdatePacketAccessor;
import com.hs1n.staffcore.mixin.DisplayInvoker;
import com.hs1n.staffcore.mixin.TextDisplayInvoker;
import com.hs1n.staffcore.punish.PunishmentManager;
import com.hs1n.staffcore.staff.StaffChatManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.datafixers.util.Pair;
import dev.architectury.event.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public final class DisguiseManager {
    public static final Pattern FAKE_NICK_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,16}$");
    private static final String HIDE_TEAM_NAME = "sc_hidetag";
    private static final double STAFF_TAG_Y_OFFSET = 0.35;
    private static final double PACIFIST_TAG_Y_OFFSET = 0.65;
    private static final double FRONT_FOV_DOT_THRESHOLD = 0.20;
    private static final int TAG_BACKGROUND_ARGB = 0x66000000;
    private static final int PACIFIST_BACKGROUND_ARGB = 0x00000000;
    private static final EquipmentSlot[] VANISH_EQUIPMENT_SLOTS = {
            EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private static final AtomicInteger VIRTUAL_ENTITY_IDS = new AtomicInteger(1_900_000_000);

    // Random or custom fake usernames for ADMIN outside duty (NO_ADMIN)
    private static final Map<UUID, String> OUTSIDE_DUTY_ALIASES = new ConcurrentHashMap<>();
    // Custom fake usernames set via /fakechange while ON_DUTY in active disguise mode
    private static final Map<UUID, String> ON_DUTY_CUSTOM_DISGUISES = new ConcurrentHashMap<>();
    // Custom skin texture properties applied ONLY when /fc <customNick> [skinSource] is used
    private static final Map<UUID, Property> FAKE_SKIN_PROPERTIES = new ConcurrentHashMap<>();
    // viewerUuid -> (targetUuid -> TrackedTag) for staff disguise / admin alias tags
    private static final Map<UUID, Map<UUID, TrackedTag>> STAFF_TAGS = new ConcurrentHashMap<>();
    // viewerUuid -> (targetUuid -> TrackedTag) for Pacifist overhead symbol (strictly overhead only)
    private static final Map<UUID, Map<UUID, TrackedTag>> PACIFIST_TAGS = new ConcurrentHashMap<>();
    // playerUuid -> previous scoreboard team name
    private static final Map<UUID, String> PREVIOUS_TEAMS = new ConcurrentHashMap<>();

    public enum FakeChangeStatus {
        SUCCESS,
        NOT_DISGUISED,
        INVALID_NICK,
        CONFLICT,
        INVALID_SKIN_SOURCE
    }

    public record FakeChangeResult(
            FakeChangeStatus status,
            String previousNick,
            String newNick,
            boolean skinLookupStarted
    ) {
    }

    private static final class TrackedTag {
        final int entityId;
        final UUID entityUuid;
        Component lastText;
        double lastX;
        double lastY;
        double lastZ;
        ResourceKey<Level> lastDimension;

        TrackedTag(int entityId, UUID entityUuid, Component text, double x, double y, double z, ResourceKey<Level> dim) {
            this.entityId = entityId;
            this.entityUuid = entityUuid;
            this.lastText = text;
            this.lastX = x;
            this.lastY = y;
            this.lastZ = z;
            this.lastDimension = dim;
        }
    }

    private DisguiseManager() {
    }

    public static int allocateVirtualEntityId() {
        return VIRTUAL_ENTITY_IDS.getAndIncrement();
    }

    public static boolean shouldDisguiseOnDuty(StaffProfile profile) {
        if (profile == null) {
            return false;
        }
        StaffCoreConfig.RoleConfig roleCfg = StaffCoreConfig.get().getRoleConfig(profile.group());
        return roleCfg != null && roleCfg.disguiseOnDuty;
    }

    public static String getOutsideDutyAlias(UUID uuid) {
        return uuid == null ? null : OUTSIDE_DUTY_ALIASES.get(uuid);
    }

    public static String getOnDutyCustomDisguise(UUID uuid) {
        return uuid == null ? null : ON_DUTY_CUSTOM_DISGUISES.get(uuid);
    }

    public static String getActiveFakeNick(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        String customDuty = ON_DUTY_CUSTOM_DISGUISES.get(uuid);
        if (customDuty != null) {
            return customDuty;
        }
        return OUTSIDE_DUTY_ALIASES.get(uuid);
    }

    public static boolean isValidFakeNick(String nick) {
        return nick != null && FAKE_NICK_PATTERN.matcher(nick).matches();
    }

    public static boolean isFakeNickConflict(MinecraftServer server, UUID selfUuid, String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return true;
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        if (server != null) {
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (StaffCompat.getPlayerName(online).equalsIgnoreCase(candidate)) {
                    return true;
                }
            }
        }
        for (Map.Entry<UUID, String> entry : OUTSIDE_DUTY_ALIASES.entrySet()) {
            if (!entry.getKey().equals(selfUuid) && entry.getValue() != null
                    && entry.getValue().toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        for (Map.Entry<UUID, String> entry : ON_DUTY_CUSTOM_DISGUISES.entrySet()) {
            if (!entry.getKey().equals(selfUuid) && entry.getValue() != null
                    && entry.getValue().toLowerCase(Locale.ROOT).equals(lower)) {
                return true;
            }
        }
        return false;
    }

    public static boolean canUseFakeChange(ServerPlayer player) {
        if (player == null || PinGateManager.isFrozen(player)) {
            return false;
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        if (profile == null || !profile.isReady()) {
            return false;
        }
        if (isAdminMaskedOutsideDuty(profile, uuid) || DutyManager.isInNoAdminMode(uuid)) {
            return true;
        }
        return DutyManager.isOnDuty(uuid) && shouldDisguiseOnDuty(profile);
    }

    public static Property getFakeSkinProperty(UUID uuid) {
        return uuid == null ? null : FAKE_SKIN_PROPERTIES.get(uuid);
    }

    public static FakeChangeResult changeFakeNick(ServerPlayer player, String requestedNick) {
        return changeFakeNick(player, requestedNick, null);
    }

    /**
     * Changes the disguised staff member's fake nickname:
     * <ul>
     *     <li>When {@code requestedNick} is null/blank (random nick from {@code /fc}): updates ONLY
     *         nick and TAB; does NOT modify the player's skin.</li>
     *     <li>When {@code requestedNick} is specified ({@code /fc <customNick> [skinSource]}): checks
     *         {@link SkinResolver} (with SSRF-guard &amp; domain whitelist) for a matching skin (or explicit
     *         {@code skinSource} from trusted whitelist URL / cache / username) and applies it asynchronously.</li>
     * </ul>
     */
    public static FakeChangeResult changeFakeNick(ServerPlayer player, String requestedNick, String skinSource) {
        if (player == null) {
            return new FakeChangeResult(FakeChangeStatus.NOT_DISGUISED, null, null, false);
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        if (profile == null || !profile.isReady() || !profile.group().isModerationRole() || PinGateManager.isFrozen(player)) {
            return new FakeChangeResult(FakeChangeStatus.NOT_DISGUISED, null, null, false);
        }

        boolean inNoAdmin = !DutyManager.isOnDuty(uuid)
                && (isAdminMaskedOutsideDuty(profile, uuid) || DutyManager.isInNoAdminMode(uuid));
        boolean inDutyDisguise = DutyManager.isOnDuty(uuid) && shouldDisguiseOnDuty(profile);
        if (!inNoAdmin && !inDutyDisguise) {
            return new FakeChangeResult(FakeChangeStatus.NOT_DISGUISED, null, null, false);
        }

        MinecraftServer server = StaffCompat.getServer(player);
        String previousNick = inNoAdmin
                ? OUTSIDE_DUTY_ALIASES.get(uuid)
                : ON_DUTY_CUSTOM_DISGUISES.getOrDefault(uuid, StaffStyle.roleDisguiseText(profile.group()));

        boolean isRandomNick = requestedNick == null || requestedNick.isBlank();
        String trimmedSkinSource = (skinSource == null || skinSource.isBlank()) ? null : skinSource.trim();
        if (!isRandomNick && trimmedSkinSource != null && !SkinResolver.isValidCustomSkinSource(trimmedSkinSource)) {
            return new FakeChangeResult(FakeChangeStatus.INVALID_SKIN_SOURCE, previousNick, trimmedSkinSource, false);
        }

        String nextNick;
        if (isRandomNick) {
            Set<String> exclusions = new HashSet<>();
            exclusions.addAll(OUTSIDE_DUTY_ALIASES.values());
            exclusions.addAll(ON_DUTY_CUSTOM_DISGUISES.values());
            if (previousNick != null && !previousNick.isBlank()) {
                exclusions.add(previousNick);
            }
            nextNick = RandomNameGenerator.generateUnique(server, exclusions);
        } else {
            String trimmed = requestedNick.trim();
            if (!isValidFakeNick(trimmed)) {
                return new FakeChangeResult(FakeChangeStatus.INVALID_NICK, previousNick, trimmed, false);
            }
            if (isFakeNickConflict(server, uuid, trimmed)) {
                return new FakeChangeResult(FakeChangeStatus.CONFLICT, previousNick, trimmed, false);
            }
            nextNick = trimmed;
        }

        if (inNoAdmin) {
            OUTSIDE_DUTY_ALIASES.put(uuid, nextNick);
            addToHiddenTeam(server, player);
        } else {
            ON_DUTY_CUSTOM_DISGUISES.put(uuid, nextNick);
            addToHiddenTeam(server, player);
        }

        // Immediately update TAB and overhead tags for all viewers
        refreshTabForAll(server, player);
        tickServer(server);

        if (isRandomNick) {
            // /fc with no arguments (random nick): strictly nick & TAB only; do NOT change skin.
            return new FakeChangeResult(FakeChangeStatus.SUCCESS, previousNick, nextNick, false);
        }

        // Custom nick specified: resolve skin via SkinResolver (SSRF-guarded + domain-whitelisted).
        var future = trimmedSkinSource != null
                ? SkinResolver.resolveFromCustomSourceAsync(server, trimmedSkinSource, null)
                : SkinResolver.resolveAsync(server, nextNick, null);

        future.whenComplete((result, err) -> {
            if (server == null || server.isStopped()) {
                return;
            }
            server.execute(() -> {
                ServerPlayer online = server.getPlayerList().getPlayer(uuid);
                if (online == null) {
                    return;
                }
                String activeNow = getActiveFakeNick(uuid);
                if (!nextNick.equals(activeNow)) {
                    return;
                }
                if (err == null && result != null && result.isPresent()) {
                    SkinResolver.ResolvedSkin resolved = result.get();
                    FAKE_SKIN_PROPERTIES.put(uuid, resolved.toProperty());
                    refreshSkinForViewers(server, online);
                    online.sendSystemMessage(StaffStyle.successKey(
                            online,
                            "staffcore.fakechange.skin_applied",
                            nextNick,
                            resolved.source()
                    ));
                } else {
                    online.sendSystemMessage(StaffStyle.infoKey(
                            online,
                            "staffcore.fakechange.skin_not_found",
                            trimmedSkinSource != null ? trimmedSkinSource : nextNick
                    ));
                }
            });
        });
        return new FakeChangeResult(FakeChangeStatus.SUCCESS, previousNick, nextNick, true);
    }

    /**
     * Pushes updated TAB profile textures and entity respawn to other viewers so custom /fc skins
     * (and resets) become visible immediately.
     */
    public static void refreshSkinForViewers(MinecraftServer server, ServerPlayer target) {
        if (server == null || target == null) {
            return;
        }
        UUID targetId = target.getUUID();
        ClientboundPlayerInfoRemovePacket removeTab = new ClientboundPlayerInfoRemovePacket(List.of(targetId));
        ClientboundPlayerInfoUpdatePacket initTab =
                ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == target || viewer.connection == null) {
                continue;
            }
            if (PunishmentManager.shouldHideFromTabForViewer(viewer, targetId)
                    || shouldHideVanishedFrom(viewer, target)) {
                continue;
            }
            viewer.connection.send(removeTab);
            viewer.connection.send(initTab);
        }
        if (!MobDisguiseManager.isDisguised(targetId)) {
            MobDisguiseManager.refreshDisguiseAppearanceForViewers(server, target);
        }
    }

    public static String ensureOutsideDutyAlias(MinecraftServer server, UUID uuid) {
        return OUTSIDE_DUTY_ALIASES.computeIfAbsent(
                uuid,
                id -> {
                    Set<String> active = new HashSet<>(OUTSIDE_DUTY_ALIASES.values());
                    active.addAll(ON_DUTY_CUSTOM_DISGUISES.values());
                    return RandomNameGenerator.generateUnique(server, active);
                }
        );
    }

    public static boolean isAdminMaskedOutsideDuty(StaffProfile profile, UUID uuid) {
        if (profile == null || profile.group() != StaffGroup.ADMIN) {
            return false;
        }
        if (DutyManager.isOnDuty(uuid) || PinGateManager.isFrozen(uuid)) {
            return false;
        }
        if (OUTSIDE_DUTY_ALIASES.containsKey(uuid)) {
            return true;
        }
        return StaffCoreConfig.get().maskAdminNameOutsideDuty && DutyManager.isInNoAdminMode(uuid);
    }

    public static boolean isVanishedOrPinFrozen(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        return DutyManager.isVanished(uuid) || PinGateManager.isFrozen(uuid);
    }

    public static boolean shouldHideVanishedFrom(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null) {
            return false;
        }
        return shouldHideVanishedFrom(viewer, target.getUUID());
    }

    public static boolean shouldHideVanishedFrom(ServerPlayer viewer, UUID targetUuid) {
        if (viewer == null || targetUuid == null) {
            return false;
        }
        if (viewer.getUUID().equals(targetUuid)) {
            return false;
        }
        if (!DutyManager.isVanished(targetUuid) && !PinGateManager.isFrozen(targetUuid)) {
            return false;
        }
        return !StaffPermissions.canSeeVanished(viewer, targetUuid);
    }

    public static void addToHiddenTeam(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return;
        }
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam hideTeam = getOrCreateHideTeam(scoreboard);
        String scoreboardName = StaffCompat.getPlayerName(player);
        PlayerTeam existing = scoreboard.getPlayersTeam(scoreboardName);
        if (existing != null && !HIDE_TEAM_NAME.equals(existing.getName())) {
            PREVIOUS_TEAMS.putIfAbsent(player.getUUID(), existing.getName());
        }
        if (existing == null || !HIDE_TEAM_NAME.equals(existing.getName())) {
            scoreboard.addPlayerToTeam(scoreboardName, hideTeam);
        }
    }

    public static void removeFromHiddenTeam(MinecraftServer server, ServerPlayer player) {
        if (server == null || player == null) {
            return;
        }
        ServerScoreboard scoreboard = server.getScoreboard();
        String scoreboardName = StaffCompat.getPlayerName(player);
        PlayerTeam current = scoreboard.getPlayersTeam(scoreboardName);
        if (current != null && HIDE_TEAM_NAME.equals(current.getName())) {
            scoreboard.removePlayerFromTeam(scoreboardName, current);
        }
        String prevTeamName = PREVIOUS_TEAMS.remove(player.getUUID());
        if (prevTeamName != null) {
            PlayerTeam prev = scoreboard.getPlayerTeam(prevTeamName);
            if (prev != null) {
                scoreboard.addPlayerToTeam(scoreboardName, prev);
            }
        }
    }

    private static PlayerTeam getOrCreateHideTeam(ServerScoreboard scoreboard) {
        PlayerTeam team = scoreboard.getPlayerTeam(HIDE_TEAM_NAME);
        if (team == null) {
            team = scoreboard.addPlayerTeam(HIDE_TEAM_NAME);
        }
        team.setNameTagVisibility(Team.Visibility.NEVER);
        team.setSeeFriendlyInvisibles(false);
        team.setCollisionRule(Team.CollisionRule.NEVER);
        return team;
    }

    public static void onEnterNoAdminMode(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.group() == StaffGroup.ADMIN && StaffCoreConfig.get().maskAdminNameOutsideDuty) {
            ensureOutsideDutyAlias(server, player.getUUID());
            addToHiddenTeam(server, player);
        } else {
            OUTSIDE_DUTY_ALIASES.remove(player.getUUID());
            removeFromHiddenTeam(server, player);
        }
        refreshTabForAll(server, player);
    }

    public static void onEnterDuty(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        StaffProfile profile = StaffProfileManager.getActive(player);
        OUTSIDE_DUTY_ALIASES.remove(player.getUUID());
        ON_DUTY_CUSTOM_DISGUISES.remove(player.getUUID());
        boolean hadFakeSkin = FAKE_SKIN_PROPERTIES.remove(player.getUUID()) != null;
        if (shouldDisguiseOnDuty(profile) || (profile != null && profile.group().isModerationRole() && !StaffCoreConfig.get().respectExternalTab)) {
            addToHiddenTeam(server, player);
        } else {
            removeFromHiddenTeam(server, player);
        }
        despawnStaffTagsForTarget(server, player.getUUID());
        refreshTabForAll(server, player);
        if (hadFakeSkin) {
            refreshSkinForViewers(server, player);
        }
    }

    public static void onExitDutyToNoAdmin(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        ON_DUTY_CUSTOM_DISGUISES.remove(player.getUUID());
        boolean hadFakeSkin = FAKE_SKIN_PROPERTIES.remove(player.getUUID()) != null;
        despawnStaffTagsForTarget(server, player.getUUID());
        onEnterNoAdminMode(player);
        if (hadFakeSkin) {
            refreshSkinForViewers(server, player);
        }
    }

    public static void onExitDutyComplete(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        OUTSIDE_DUTY_ALIASES.remove(player.getUUID());
        ON_DUTY_CUSTOM_DISGUISES.remove(player.getUUID());
        boolean hadFakeSkin = FAKE_SKIN_PROPERTIES.remove(player.getUUID()) != null;
        removeFromHiddenTeam(server, player);
        despawnStaffTagsForTarget(server, player.getUUID());
        refreshTabForAll(server, player);
        if (hadFakeSkin) {
            refreshSkinForViewers(server, player);
        }
    }

    public static void onPlayerQuit(ServerPlayer player) {
        MinecraftServer server = StaffCompat.getServer(player);
        UUID uuid = player.getUUID();
        OUTSIDE_DUTY_ALIASES.remove(uuid);
        ON_DUTY_CUSTOM_DISGUISES.remove(uuid);
        FAKE_SKIN_PROPERTIES.remove(uuid);
        removeFromHiddenTeam(server, player);
        STAFF_TAGS.remove(uuid);
        PACIFIST_TAGS.remove(uuid);
        despawnStaffTagsForTarget(server, uuid);
        despawnPacifistTagsForTarget(server, uuid);
    }

    public static void onServerStopping(MinecraftServer server) {
        if (server != null) {
            ServerScoreboard scoreboard = server.getScoreboard();
            PlayerTeam team = scoreboard.getPlayerTeam(HIDE_TEAM_NAME);
            if (team != null) {
                for (String member : new ArrayList<>(team.getPlayers())) {
                    scoreboard.removePlayerFromTeam(member, team);
                }
                scoreboard.removePlayerTeam(team);
            }
        }
        OUTSIDE_DUTY_ALIASES.clear();
        ON_DUTY_CUSTOM_DISGUISES.clear();
        FAKE_SKIN_PROPERTIES.clear();
        STAFF_TAGS.clear();
        PACIFIST_TAGS.clear();
        PREVIOUS_TEAMS.clear();
    }

    public static boolean shouldDropOutgoingPacket(ServerPlayer viewer, Packet<?> packet) {
        if (viewer == null || packet == null) {
            return false;
        }
        if (packet instanceof ClientboundPlayerInfoUpdatePacket infoPacket) {
            List<ClientboundPlayerInfoUpdatePacket.Entry> entries = infoPacket.entries();
            if (entries == null || entries.isEmpty()) {
                return true;
            }
            for (ClientboundPlayerInfoUpdatePacket.Entry entry : entries) {
                if (!PunishmentManager.shouldHideFromTabForViewer(viewer, entry.profileId())
                        && !shouldHideVanishedFrom(viewer, entry.profileId())) {
                    return false;
                }
            }
            return true;
        }
        if (packet instanceof ClientboundBundlePacket bundlePacket) {
            for (Packet<? super ClientGamePacketListener> sub : bundlePacket.subPackets()) {
                if (!shouldDropOutgoingPacket(viewer, sub)) {
                    return false;
                }
            }
            return true;
        }
        if (MobDisguiseManager.shouldDropOutgoingPacket(viewer, packet)) {
            return true;
        }
        if (!DutyManager.hasAnyVanished() && !PinGateManager.hasAnyFrozen()) {
            return false;
        }
        return isVanishBlockedEntityPacket(viewer, packet);
    }

    private static boolean isVanishBlockedEntityPacket(ServerPlayer viewer, Packet<?> packet) {
        if (packet instanceof ClientboundAddEntityPacket addPacket) {
            if (shouldHideVanishedFrom(viewer, addPacket.getUUID())) {
                return true;
            }
            ServerPlayer target = findPlayerByEntityId(viewer, addPacket.getId());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundSetEntityDataPacket dataPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, dataPacket.id());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundSetEquipmentPacket equipPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, equipPacket.getEntity());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundTeleportEntityPacket tpPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, StaffCompat.getTeleportEntityId(tpPacket));
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundSetEntityMotionPacket motionPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, StaffCompat.getMotionEntityId(motionPacket));
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundAnimatePacket animatePacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, animatePacket.getId());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundUpdateMobEffectPacket effectPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, effectPacket.getEntityId());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundRemoveMobEffectPacket removeEffectPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, removeEffectPacket.entityId());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundSoundEntityPacket soundPacket) {
            ServerPlayer target = findPlayerByEntityId(viewer, soundPacket.getId());
            return target != null && shouldHideVanishedFrom(viewer, target);
        }
        if (packet instanceof ClientboundMoveEntityPacket movePacket) {
            Entity e = movePacket.getEntity(StaffCompat.getServerLevel(viewer));
            return e instanceof ServerPlayer sp && shouldHideVanishedFrom(viewer, sp);
        }
        if (packet instanceof ClientboundRotateHeadPacket rotPacket) {
            Entity e = rotPacket.getEntity(StaffCompat.getServerLevel(viewer));
            return e instanceof ServerPlayer sp && shouldHideVanishedFrom(viewer, sp);
        }
        return false;
    }

    public static ClientboundPlayerInfoUpdatePacket rewritePlayerInfoPacket(
            ServerPlayer viewer,
            ClientboundPlayerInfoUpdatePacket original
    ) {
        if (viewer == null || original == null) {
            return original;
        }
        List<ClientboundPlayerInfoUpdatePacket.Entry> entries = original.entries();
        if (entries == null || entries.isEmpty()) {
            return original;
        }
        EnumSet<ClientboundPlayerInfoUpdatePacket.Action> actions = original.actions();
        boolean isAddPlayer = actions.contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER);
        boolean rewritesDisplay = isAddPlayer
                || actions.contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME);

        boolean changed = false;
        List<ClientboundPlayerInfoUpdatePacket.Entry> rewrittenEntries = new ArrayList<>(entries.size());

        for (ClientboundPlayerInfoUpdatePacket.Entry entry : entries) {
            if (PunishmentManager.shouldHideFromTabForViewer(viewer, entry.profileId())
                    || shouldHideVanishedFrom(viewer, entry.profileId())) {
                changed = true;
                continue;
            }
            GameProfile patchedProfile = entry.profile();
            boolean profileChanged = false;
            if (isAddPlayer && patchedProfile != null && !viewer.getUUID().equals(entry.profileId())) {
                Property fakeSkin = FAKE_SKIN_PROPERTIES.get(entry.profileId());
                if (fakeSkin != null) {
                    patchedProfile = StaffCompat.withTextureProperty(patchedProfile, fakeSkin);
                    profileChanged = true;
                }
            }
            Component custom = rewritesDisplay ? computeTabDisplayName(viewer, entry.profileId()) : null;
            if (profileChanged || custom != null) {
                rewrittenEntries.add(StaffCompat.copyEntryWithProfileAndDisplayName(
                        entry,
                        patchedProfile,
                        custom != null ? custom : entry.displayName()
                ));
                changed = true;
                continue;
            }
            rewrittenEntries.add(entry);
        }

        if (!changed) {
            return original;
        }

        EnumSet<ClientboundPlayerInfoUpdatePacket.Action> newActions = EnumSet.copyOf(actions);
        if (rewritesDisplay && !rewrittenEntries.isEmpty()) {
            newActions.add(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME);
        }
        ClientboundPlayerInfoUpdatePacket replacement = new ClientboundPlayerInfoUpdatePacket(newActions, List.of());
        ((ClientboundPlayerInfoUpdatePacketAccessor) replacement).staffcore$setEntries(rewrittenEntries);
        return replacement;
    }

    public static boolean shouldHideEquipmentFrom(ServerPlayer viewer, ServerPlayer target) {
        return shouldHideVanishedFrom(viewer, target);
    }

    public static ClientboundSetEquipmentPacket rewriteEquipmentPacket(
            ServerPlayer viewer,
            ClientboundSetEquipmentPacket original
    ) {
        if (viewer == null || original == null) {
            return original;
        }
        if (!DutyManager.hasAnyVanished() && !PinGateManager.hasAnyFrozen()) {
            return original;
        }
        ServerPlayer target = findPlayerByEntityId(viewer, original.getEntity());
        if (target == null || !shouldHideEquipmentFrom(viewer, target)) {
            return original;
        }
        return createEmptyEquipmentPacket(target.getId());
    }

    public static ClientboundBundlePacket rewriteBundlePacket(
            ServerPlayer viewer,
            ClientboundBundlePacket original
    ) {
        if (viewer == null || original == null) {
            return original;
        }
        if (!DutyManager.hasAnyVanished() && !PinGateManager.hasAnyFrozen() && !MobDisguiseManager.hasAnyDisguise()) {
            return original;
        }
        boolean changed = false;
        List<Packet<? super ClientGamePacketListener>> rewritten = new ArrayList<>();
        for (Packet<? super ClientGamePacketListener> sub : original.subPackets()) {
            if (shouldDropOutgoingPacket(viewer, sub)) {
                changed = true;
                continue;
            }
            if (sub instanceof ClientboundPlayerInfoUpdatePacket infoPacket) {
                ClientboundPlayerInfoUpdatePacket updated = rewritePlayerInfoPacket(viewer, infoPacket);
                if (updated != infoPacket) {
                    changed = true;
                }
                if (!updated.entries().isEmpty()) {
                    rewritten.add(updated);
                } else {
                    changed = true;
                }
            } else if (sub instanceof ClientboundSetEquipmentPacket equip) {
                ClientboundSetEquipmentPacket updated = rewriteEquipmentPacket(viewer, equip);
                if (updated != equip) {
                    changed = true;
                }
                rewritten.add(updated);
            } else {
                Packet<? super ClientGamePacketListener> mobRewritten =
                        MobDisguiseManager.rewriteOutgoingPacket(viewer, sub);
                if (mobRewritten != sub) {
                    changed = true;
                }
                rewritten.add(mobRewritten);
            }
        }
        return changed ? new ClientboundBundlePacket(rewritten) : original;
    }

    /**
     * Synchronizes complete vanish visibility (entity despawn/spawn, TAB removal/restoration,
     * and equipment) for {@code target} across all online viewers.
     */
    public static void syncVanishVisibilityForAll(MinecraftServer server, ServerPlayer target) {
        if (server == null || target == null) {
            return;
        }
        UUID targetId = target.getUUID();
        boolean hiddenState = isVanishedOrPinFrozen(target);
        ClientboundRemoveEntitiesPacket removeEntityPacket = new ClientboundRemoveEntitiesPacket(target.getId());
        ClientboundPlayerInfoRemovePacket removeTabPacket = new ClientboundPlayerInfoRemovePacket(List.of(targetId));
        ClientboundPlayerInfoUpdatePacket initTabPacket =
                ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target));

        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == target || viewer.connection == null) {
                continue;
            }
            if (hiddenState && shouldHideVanishedFrom(viewer, target)) {
                viewer.connection.send(removeEntityPacket);
                viewer.connection.send(removeTabPacket);
                removeTag(viewer, STAFF_TAGS.computeIfAbsent(viewer.getUUID(), k -> new ConcurrentHashMap<>()), targetId);
            } else if (!hiddenState && !PunishmentManager.shouldHideFromTabForViewer(viewer, targetId)) {
                viewer.connection.send(initTabPacket);
            }
        }
        StaffCompat.refreshPlayerTracking(target);
        syncEquipmentForAll(server, target);
    }

    /**
     * Synchronizes all currently vanished/PIN-frozen players for a newly joined or promoted {@code viewer}.
     */
    public static void syncAllVanishedForViewer(MinecraftServer server, ServerPlayer viewer) {
        if (server == null || viewer == null || viewer.connection == null) {
            return;
        }
        if (!DutyManager.hasAnyVanished() && !PinGateManager.hasAnyFrozen()) {
            return;
        }
        List<UUID> hiddenTabIds = new ArrayList<>();
        ServerLevel viewerLevel = StaffCompat.getServerLevel(viewer);
        for (ServerPlayer target : server.getPlayerList().getPlayers()) {
            if (target == viewer) {
                continue;
            }
            UUID targetId = target.getUUID();
            if (!DutyManager.isVanished(targetId) && !PinGateManager.isFrozen(targetId)) {
                continue;
            }
            if (shouldHideVanishedFrom(viewer, target)) {
                hiddenTabIds.add(targetId);
                viewer.connection.send(new ClientboundRemoveEntitiesPacket(target.getId()));
            } else {
                viewer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target)));
                if (StaffCompat.getServerLevel(target) == viewerLevel) {
                    viewer.connection.send(createRealEquipmentPacket(target));
                }
            }
        }
        if (!hiddenTabIds.isEmpty()) {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(hiddenTabIds));
        }
    }

    public static void syncEquipmentForAll(MinecraftServer server, ServerPlayer target) {
        if (server == null || target == null) {
            return;
        }
        ServerLevel targetLevel = StaffCompat.getServerLevel(target);
        ClientboundSetEquipmentPacket emptyPacket = createEmptyEquipmentPacket(target.getId());
        ClientboundSetEquipmentPacket realPacket = createRealEquipmentPacket(target);
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == target || viewer.connection == null) {
                continue;
            }
            if (StaffCompat.getServerLevel(viewer) != targetLevel) {
                continue;
            }
            if (shouldHideVanishedFrom(viewer, target)) {
                viewer.connection.send(emptyPacket);
            } else {
                viewer.connection.send(realPacket);
            }
        }
    }

    public static void syncAllVanishedEquipmentForViewer(MinecraftServer server, ServerPlayer viewer) {
        syncAllVanishedForViewer(server, viewer);
    }

    private static ServerPlayer findPlayerByEntityId(ServerPlayer viewer, int entityId) {
        ServerLevel level = StaffCompat.getServerLevel(viewer);
        Entity entity = level.getEntity(entityId);
        if (entity instanceof ServerPlayer sp) {
            return sp;
        }
        if (entity == null) {
            MinecraftServer server = StaffCompat.getServer(viewer);
            if (server != null) {
                for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                    if (online.getId() == entityId) {
                        return online;
                    }
                }
            }
        }
        return null;
    }

    private static ClientboundSetEquipmentPacket createEmptyEquipmentPacket(int entityId) {
        List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>(VANISH_EQUIPMENT_SLOTS.length);
        for (EquipmentSlot slot : VANISH_EQUIPMENT_SLOTS) {
            slots.add(Pair.of(slot, ItemStack.EMPTY));
        }
        return new ClientboundSetEquipmentPacket(entityId, slots);
    }

    private static ClientboundSetEquipmentPacket createRealEquipmentPacket(ServerPlayer target) {
        List<Pair<EquipmentSlot, ItemStack>> slots = new ArrayList<>(VANISH_EQUIPMENT_SLOTS.length);
        for (EquipmentSlot slot : VANISH_EQUIPMENT_SLOTS) {
            slots.add(Pair.of(slot, target.getItemBySlot(slot).copy()));
        }
        return new ClientboundSetEquipmentPacket(target.getId(), slots);
    }

    private static Component computeTabDisplayName(ServerPlayer viewer, UUID targetUuid) {
        StaffProfile profile = StaffProfileManager.getActive(targetUuid);
        if (profile == null || !profile.group().isModerationRole()) {
            // Regular player, MEDIA role, or Hidden OP -> NEVER altered in TAB (Pacifist also never touches TAB).
            return null;
        }

        MinecraftServer server = StaffCompat.getServer(viewer);
        StaffCoreConfig cfg = StaffCoreConfig.get();
        boolean onDuty = DutyManager.isOnDuty(targetUuid);
        boolean frozen = PinGateManager.isFrozen(targetUuid);
        boolean senior = StaffPermissions.canSeeRealIdentity(viewer, profile);
        boolean staffViewer = senior || StaffPermissions.isModerOrAbove(viewer);

        // Case 1: ADMIN outside duty with random nickname mask enabled
        if (isAdminMaskedOutsideDuty(profile, targetUuid)
                || (profile.group() == StaffGroup.ADMIN && profile.isReady() && !onDuty && !frozen
                && cfg.maskAdminNameOutsideDuty)) {
            String alias = ensureOutsideDutyAlias(server, targetUuid);
            if (staffViewer) {
                return StaffStyle.noAdminMaskedForStaff(profile, alias);
            }
            return StaffStyle.maskedAliasComponent(alias);
        }

        // Case 2: MODER joining stage 2 (prevent 1-tick real name flash before PLAYER_JOIN)
        boolean joiningModer = profile.group() == StaffGroup.MODER && profile.isReady() && !onDuty && !frozen;
        if (!onDuty && !frozen && !joiningModer) {
            return null;
        }

        boolean disguised = shouldDisguiseOnDuty(profile);
        if (!disguised && cfg.respectExternalTab) {
            return null;
        }

        if (senior || !disguised) {
            return StaffStyle.onDutyDisplay(profile, frozen || joiningModer);
        }

        String customDutyNick = ON_DUTY_CUSTOM_DISGUISES.get(targetUuid);
        if (customDutyNick != null && !customDutyNick.isBlank()) {
            return StaffStyle.maskedAliasComponent(customDutyNick);
        }

        return StaffStyle.regularTabDisplay(profile.group());
    }

    public static void refreshTabForAll(MinecraftServer server, ServerPlayer target) {
        if (server == null || target == null) {
            return;
        }
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
                target
        );
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.connection != null) {
                viewer.connection.send(packet);
            }
        }
    }

    public static void refreshAllTabsForViewer(MinecraftServer server, ServerPlayer viewer) {
        if (server == null || viewer == null || viewer.connection == null) {
            return;
        }
        List<ServerPlayer> all = server.getPlayerList().getPlayers();
        if (all.isEmpty()) {
            return;
        }
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME),
                all
        );
        viewer.connection.send(packet);
    }

    public static void refreshAllTabs(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            refreshAllTabsForViewer(server, viewer);
        }
    }

    public static EventResult handlePublicChat(ServerPlayer sender, Component message) {
        if (sender == null) {
            return EventResult.pass();
        }
        if (PinGateManager.isFrozen(sender)) {
            PinGateManager.remindFrozen(sender);
            return EventResult.interruptFalse();
        }
        if (StaffChatManager.isAdminChatMode(sender)) {
            if (StaffPermissions.canUseStaffChat(sender)) {
                StaffChatManager.sendFromPlayer(sender, message.getString());
                return EventResult.interruptFalse();
            }
            StaffChatManager.setAdminChatMode(sender, false);
        }

        StaffProfile profile = StaffProfileManager.getActive(sender);
        if (profile == null || !profile.group().isModerationRole()) {
            // Regular player, MEDIA role, or Hidden OP -> normal vanilla chat (Pacifist never adds chat prefix).
            return EventResult.pass();
        }

        if (StaffCoreConfig.get().respectExternalChat) {
            return EventResult.pass();
        }

        MinecraftServer server = StaffCompat.getServer(sender);

        // Case 1: ADMIN in NO_ADMIN mode with outside-duty name masking
        if (isAdminMaskedOutsideDuty(profile, sender.getUUID())) {
            String alias = ensureOutsideDutyAlias(server, sender.getUUID());
            Component regularLine = StaffStyle.maskedVanillaChat(alias, message);
            Component seniorLine = StaffStyle.seniorMaskedChat(profile, alias, message);
            for (ServerPlayer recipient : server.getPlayerList().getPlayers()) {
                if (StaffPermissions.isModerOrAbove(recipient) || StaffPermissions.canSeeRealIdentity(recipient, sender)) {
                    recipient.sendSystemMessage(seniorLine);
                } else {
                    recipient.sendSystemMessage(regularLine);
                }
            }
            server.sendSystemMessage(seniorLine);
            return EventResult.interruptFalse();
        }

        // Case 2: MODER or ADMIN on duty with disguise enabled
        if (DutyManager.isOnDuty(sender) && shouldDisguiseOnDuty(profile)) {
            String customDutyNick = ON_DUTY_CUSTOM_DISGUISES.get(sender.getUUID());
            Component regularLine = (customDutyNick != null && !customDutyNick.isBlank())
                    ? StaffStyle.maskedVanillaChat(customDutyNick, message)
                    : StaffStyle.regularDisguisedChat(profile.group(), message);
            Component seniorLine = StaffStyle.seniorDisguisedChat(profile, true, message);
            for (ServerPlayer recipient : server.getPlayerList().getPlayers()) {
                if (StaffPermissions.canSeeRealIdentity(recipient, sender)) {
                    recipient.sendSystemMessage(seniorLine);
                } else {
                    recipient.sendSystemMessage(regularLine);
                }
            }
            server.sendSystemMessage(seniorLine);
            return EventResult.interruptFalse();
        }

        return EventResult.pass();
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null) {
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.size() <= 1) {
            clearAllViewerTags(players);
            return;
        }

        StaffCoreConfig cfg = StaffCoreConfig.get();
        double regularMaxDistSqr = cfg.disguiseTagViewDistance * cfg.disguiseTagViewDistance;
        double seniorMaxDistSqr = cfg.seniorTagViewDistance * cfg.seniorTagViewDistance;

        for (ServerPlayer viewer : players) {
            if (viewer.connection == null) {
                continue;
            }
            UUID viewerId = viewer.getUUID();
            ServerLevel viewerLevel = StaffCompat.getServerLevel(viewer);
            Map<UUID, TrackedTag> activeStaffTags = STAFF_TAGS.computeIfAbsent(viewerId, k -> new ConcurrentHashMap<>());
            Map<UUID, TrackedTag> activePacifistTags = PACIFIST_TAGS.computeIfAbsent(viewerId, k -> new ConcurrentHashMap<>());

            for (ServerPlayer target : players) {
                UUID targetId = target.getUUID();
                if (viewerId.equals(targetId)) {
                    continue;
                }

                // --- 1. Staff disguise / Admin outside-duty alias / Senior overhead tag ---
                StaffProfile profile = StaffProfileManager.getActive(targetId);
                Component desiredStaffText = null;
                if (profile != null) {
                    desiredStaffText = computeOverheadStaffTag(
                            server, viewer, target, profile, viewerLevel, regularMaxDistSqr, seniorMaxDistSqr
                    );
                }
                if (desiredStaffText != null) {
                    double tx = target.getX();
                    double ty = target.getY() + target.getBbHeight() + STAFF_TAG_Y_OFFSET;
                    double tz = target.getZ();
                    upsertTag(viewer, activeStaffTags, targetId, viewerLevel, desiredStaffText, tx, ty, tz, TAG_BACKGROUND_ARGB);
                } else {
                    removeTag(viewer, activeStaffTags, targetId);
                }

                // --- 2. Pacifist unicode symbol strictly overhead ---
                boolean showPacifist = PunishmentManager.isPacifist(targetId)
                        && canSeeOverheadInDirectLos(viewer, target, viewerLevel, regularMaxDistSqr, PACIFIST_TAG_Y_OFFSET, true);
                if (showPacifist) {
                    double px = target.getX();
                    double py = target.getY() + target.getBbHeight() + PACIFIST_TAG_Y_OFFSET;
                    double pz = target.getZ();
                    upsertTag(
                            viewer,
                            activePacifistTags,
                            targetId,
                            viewerLevel,
                            StaffStyle.pacifistOverheadComponent(),
                            px, py, pz,
                            PACIFIST_BACKGROUND_ARGB
                    );
                } else {
                    removeTag(viewer, activePacifistTags, targetId);
                }
            }

            // Cleanup tags for players who left
            cleanupMissingTargets(viewer, activeStaffTags, players);
            cleanupMissingTargets(viewer, activePacifistTags, players);
        }
    }

    private static Component computeOverheadStaffTag(
            MinecraftServer server,
            ServerPlayer viewer,
            ServerPlayer target,
            StaffProfile profile,
            ServerLevel viewerLevel,
            double regularMaxDistSqr,
            double seniorMaxDistSqr
    ) {
        UUID targetId = target.getUUID();
        boolean onDuty = DutyManager.isOnDuty(targetId);
        boolean frozen = PinGateManager.isFrozen(targetId);
        boolean maskedOutsideDuty = isAdminMaskedOutsideDuty(profile, targetId);

        if (!onDuty && !frozen && !maskedOutsideDuty) {
            return null;
        }

        boolean senior = StaffPermissions.canSeeRealIdentity(viewer, target);
        boolean staffViewer = senior || StaffPermissions.isModerOrAbove(viewer);

        // Masked ADMIN outside duty (NO_ADMIN)
        if (maskedOutsideDuty) {
            String alias = ensureOutsideDutyAlias(server, targetId);
            if (staffViewer) {
                if (viewerLevel != StaffCompat.getServerLevel(target)
                        || viewer.distanceToSqr(target) > seniorMaxDistSqr) {
                    return null;
                }
                return StaffStyle.noAdminMaskedForStaff(profile, alias);
            }
            if (canSeeOverheadInDirectLos(viewer, target, viewerLevel, regularMaxDistSqr, STAFF_TAG_Y_OFFSET, true)) {
                return StaffStyle.maskedAliasComponent(alias);
            }
            return null;
        }

        if (senior) {
            if (viewerLevel != StaffCompat.getServerLevel(target)
                    || viewer.distanceToSqr(target) > seniorMaxDistSqr) {
                return null;
            }
            return StaffStyle.onDutyDisplay(profile, frozen);
        }

        // Non-senior viewer:
        if (frozen) {
            return null;
        }

        if (onDuty) {
            if (DutyManager.isVanished(targetId) || target.isInvisible()) {
                return null;
            }
            if (canSeeOverheadInDirectLos(viewer, target, viewerLevel, regularMaxDistSqr, STAFF_TAG_Y_OFFSET, true)) {
                if (shouldDisguiseOnDuty(profile)) {
                    String customDutyNick = ON_DUTY_CUSTOM_DISGUISES.get(targetId);
                    if (customDutyNick != null && !customDutyNick.isBlank()) {
                        return StaffStyle.maskedAliasComponent(customDutyNick);
                    }
                    return StaffStyle.disguiseNameComponent(profile.group());
                }
                if (!StaffCoreConfig.get().respectExternalTab) {
                    return StaffStyle.onDutyDisplay(profile, false);
                }
            }
        }
        return null;
    }

    private static boolean canSeeOverheadInDirectLos(
            ServerPlayer viewer,
            ServerPlayer target,
            ServerLevel level,
            double maxDistSqr,
            double yOffset,
            boolean hideWhenInvisible
    ) {
        if (level != StaffCompat.getServerLevel(target)) {
            return false;
        }
        if (target.isSpectator()) {
            return false;
        }
        if (hideWhenInvisible && target.isInvisible()) {
            return false;
        }
        if (isInsideBlocks(level, target, yOffset)) {
            return false;
        }

        Vec3 viewerEye = viewer.getEyePosition();
        Vec3 targetEye = target.getEyePosition();
        Vec3 tagPos = new Vec3(target.getX(), target.getY() + target.getBbHeight() + yOffset, target.getZ());

        if (viewerEye.distanceToSqr(targetEye) > maxDistSqr) {
            return false;
        }

        Vec3 toTarget = targetEye.subtract(viewerEye);
        double lenSqr = toTarget.lengthSqr();
        if (lenSqr > 1.0e-4) {
            Vec3 dir = toTarget.scale(1.0 / Math.sqrt(lenSqr));
            if (viewer.getLookAngle().normalize().dot(dir) < FRONT_FOV_DOT_THRESHOLD) {
                return false;
            }
        }

        BlockHitResult eyeClip = level.clip(new ClipContext(
                viewerEye, targetEye, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer
        ));
        if (eyeClip.getType() != HitResult.Type.MISS) {
            return false;
        }

        BlockHitResult tagClip = level.clip(new ClipContext(
                viewerEye, tagPos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer
        ));
        return tagClip.getType() == HitResult.Type.MISS;
    }

    private static boolean isInsideBlocks(ServerLevel level, ServerPlayer target, double yOffset) {
        BlockPos eyePos = BlockPos.containing(target.getEyePosition());
        BlockPos bodyPos = BlockPos.containing(target.getX(), target.getY() + 0.5, target.getZ());
        BlockPos tagPos = BlockPos.containing(target.getX(), target.getY() + target.getBbHeight() + yOffset, target.getZ());
        return isOpaqueBlock(level, eyePos) || isOpaqueBlock(level, bodyPos) || isOpaqueBlock(level, tagPos);
    }

    private static boolean isOpaqueBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        return state.isSuffocating(level, pos) || state.isCollisionShapeFullBlock(level, pos);
    }

    private static void upsertTag(
            ServerPlayer viewer,
            Map<UUID, TrackedTag> activeForViewer,
            UUID targetId,
            ServerLevel level,
            Component text,
            double x,
            double y,
            double z,
            int backgroundArgb
    ) {
        ResourceKey<Level> dim = level.dimension();
        TrackedTag existing = activeForViewer.get(targetId);

        if (existing == null || !dim.equals(existing.lastDimension)) {
            if (existing != null) {
                viewer.connection.send(new ClientboundRemoveEntitiesPacket(existing.entityId));
            }
            int entityId = allocateVirtualEntityId();
            UUID entityUuid = UUID.randomUUID();
            TrackedTag created = new TrackedTag(entityId, entityUuid, text, x, y, z, dim);
            activeForViewer.put(targetId, created);

            Display.TextDisplay dummy = buildVirtualDisplay(level, entityId, text, x, y, z, backgroundArgb);
            viewer.connection.send(new ClientboundAddEntityPacket(
                    entityId,
                    entityUuid,
                    x, y, z,
                    0.0f, 0.0f,
                    StaffCompat.textDisplayType(),
                    0,
                    Vec3.ZERO,
                    0.0
            ));
            List<SynchedEntityData.DataValue<?>> values = dummy.getEntityData().getNonDefaultValues();
            if (values != null && !values.isEmpty()) {
                viewer.connection.send(new ClientboundSetEntityDataPacket(entityId, values));
            }
            return;
        }

        if (!text.equals(existing.lastText)) {
            existing.lastText = text;
            Display.TextDisplay dummy = buildVirtualDisplay(level, existing.entityId, text, x, y, z, backgroundArgb);
            List<SynchedEntityData.DataValue<?>> values = dummy.getEntityData().getNonDefaultValues();
            if (values != null && !values.isEmpty()) {
                viewer.connection.send(new ClientboundSetEntityDataPacket(existing.entityId, values));
            }
        }

        double dx = x - existing.lastX;
        double dy = y - existing.lastY;
        double dz = z - existing.lastZ;
        if ((dx * dx + dy * dy + dz * dz) > 1.0e-5) {
            existing.lastX = x;
            existing.lastY = y;
            existing.lastZ = z;
            Display.TextDisplay posDummy = new Display.TextDisplay(StaffCompat.textDisplayType(), level);
            posDummy.setId(existing.entityId);
            posDummy.setPos(x, y, z);
            viewer.connection.send(StaffCompat.createTeleportPacket(posDummy));
        }
    }

    private static Display.TextDisplay buildVirtualDisplay(
            ServerLevel level,
            int entityId,
            Component text,
            double x,
            double y,
            double z,
            int backgroundArgb
    ) {
        Display.TextDisplay dummy = new Display.TextDisplay(StaffCompat.textDisplayType(), level);
        dummy.setId(entityId);
        dummy.setPos(x, y, z);
        ((DisplayInvoker) dummy).staffcore$setBillboardConstraints(Display.BillboardConstraints.CENTER);
        ((DisplayInvoker) dummy).staffcore$setViewRange(1.0f);
        ((DisplayInvoker) dummy).staffcore$setPosRotInterpolationDuration(2);
        ((TextDisplayInvoker) dummy).staffcore$setText(text);
        ((TextDisplayInvoker) dummy).staffcore$setFlags(Display.TextDisplay.FLAG_SHADOW);
        ((TextDisplayInvoker) dummy).staffcore$setBackgroundColor(backgroundArgb);
        return dummy;
    }

    private static void removeTag(ServerPlayer viewer, Map<UUID, TrackedTag> map, UUID targetId) {
        TrackedTag removed = map.remove(targetId);
        if (removed != null && viewer.connection != null) {
            viewer.connection.send(new ClientboundRemoveEntitiesPacket(removed.entityId));
        }
    }

    private static void cleanupMissingTargets(ServerPlayer viewer, Map<UUID, TrackedTag> map, List<ServerPlayer> online) {
        for (UUID trackedId : new ArrayList<>(map.keySet())) {
            boolean found = false;
            for (ServerPlayer p : online) {
                if (p.getUUID().equals(trackedId)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                removeTag(viewer, map, trackedId);
            }
        }
    }

    private static void despawnStaffTagsForTarget(MinecraftServer server, UUID targetId) {
        despawnInMap(server, STAFF_TAGS, targetId);
    }

    public static void despawnPacifistTagsForTarget(MinecraftServer server, UUID targetId) {
        despawnInMap(server, PACIFIST_TAGS, targetId);
    }

    private static void despawnInMap(MinecraftServer server, Map<UUID, Map<UUID, TrackedTag>> outer, UUID targetId) {
        for (Map.Entry<UUID, Map<UUID, TrackedTag>> entry : outer.entrySet()) {
            TrackedTag removed = entry.getValue().remove(targetId);
            if (removed != null && server != null) {
                ServerPlayer viewer = server.getPlayerList().getPlayer(entry.getKey());
                if (viewer != null && viewer.connection != null) {
                    viewer.connection.send(new ClientboundRemoveEntitiesPacket(removed.entityId));
                }
            }
        }
    }

    private static void clearAllViewerTags(List<ServerPlayer> players) {
        for (ServerPlayer viewer : players) {
            despawnAllFromMap(viewer, STAFF_TAGS);
            despawnAllFromMap(viewer, PACIFIST_TAGS);
        }
        STAFF_TAGS.clear();
        PACIFIST_TAGS.clear();
    }

    private static void despawnAllFromMap(ServerPlayer viewer, Map<UUID, Map<UUID, TrackedTag>> outer) {
        if (viewer == null || viewer.connection == null) {
            return;
        }
        Map<UUID, TrackedTag> tags = outer.remove(viewer.getUUID());
        if (tags != null && !tags.isEmpty()) {
            int[] ids = tags.values().stream().mapToInt(t -> t.entityId).toArray();
            viewer.connection.send(new ClientboundRemoveEntitiesPacket(ids));
        }
    }
}
