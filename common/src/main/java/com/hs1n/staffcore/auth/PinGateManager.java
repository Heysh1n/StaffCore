package com.hs1n.staffcore.auth;

import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.LuckPermsBridge;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.punish.PunishmentManager;
import com.hs1n.staffcore.staff.PinHasher;
import com.hs1n.staffcore.staff.PlayerRecordManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PinGateManager {
    public static final long DEFAULT_PIN_TIMEOUT_MS = 60_000L;
    private static final long REMINDER_INTERVAL_MS = 3_000L;
    private static final Map<UUID, FreezeSession> FROZEN = new ConcurrentHashMap<>();

    public enum FreezeMode {
        SETUP_PIN,
        VERIFY_PIN
    }

    public static final class FreezeSession {
        public final UUID uuid;
        public final FreezeMode mode;
        public final ResourceKey<Level> dimension;
        public final double x;
        public final double y;
        public final double z;
        public final float yRot;
        public final float xRot;
        public final boolean hadInvisibilityBefore;
        public final long createdAtMs;
        public long lastActivityMs;
        public int failedAttempts;
        public long lastReminderMs;

        public FreezeSession(
                UUID uuid,
                FreezeMode mode,
                ResourceKey<Level> dimension,
                double x,
                double y,
                double z,
                float yRot,
                float xRot,
                boolean hadInvisibilityBefore
        ) {
            this.uuid = uuid;
            this.mode = mode;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yRot = yRot;
            this.xRot = xRot;
            this.hadInvisibilityBefore = hadInvisibilityBefore;
            long now = System.currentTimeMillis();
            this.createdAtMs = now;
            this.lastActivityMs = now;
            this.failedAttempts = 0;
            this.lastReminderMs = 0L;
        }
    }

    private PinGateManager() {
    }

    public static boolean isFrozen(Player player) {
        return player != null && FROZEN.containsKey(player.getUUID());
    }

    public static boolean isFrozen(UUID uuid) {
        return uuid != null && FROZEN.containsKey(uuid);
    }

    public static boolean hasAnyFrozen() {
        return !FROZEN.isEmpty();
    }

    public static boolean isAnyFreezeActive(Player player) {
        return isFrozen(player) || ManualFreezeManager.isFrozen(player);
    }

    public static Component checkLoginCooldown(UUID uuid) {
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        if (profile == null || !profile.isCooldownActive()) {
            return null;
        }
        StaffProfileManager.checkCooldownExpired(profile);
        if (!profile.isCooldownActive()) {
            return null;
        }
        long remaining = profile.remainingCooldownMs(System.currentTimeMillis());
        if (remaining <= 0L) {
            StaffProfileManager.checkCooldownExpired(profile);
            return null;
        }
        return Component.empty()
                .append(StaffStyle.error(StaffLang.trDefault("staffcore.pin.cooldown_denied_header") + "\n"))
                .append(StaffStyle.info(StaffLang.trDefault(
                        "staffcore.pin.cooldown_denied_info",
                        profile.group().name(),
                        StaffStyle.formatDuration(remaining)
                ) + "\n"))
                .append(StaffStyle.info(StaffLang.trDefault("staffcore.pin.cooldown_denied_hint")));
    }

    public static void onPlayerJoin(ServerPlayer player) {
        UUID uuid = player.getUUID();
        String realName = StaffCompat.getPlayerName(player);

        // Always track nickname & IP history for every joining player.
        PlayerRecordManager.recordJoin(player);

        // Enforce or release any pending Demorgan/Pacifist state on login.
        PunishmentManager.onPlayerJoin(player);

        // Sync role from LuckPerms / PermissionService role scheme (LP has authoritative priority when active).
        StaffGroup externalGroup = LuckPermsBridge.resolveGroup(player);
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        if (externalGroup != null && (profile == null || profile.group() != externalGroup)) {
            profile = StaffProfileManager.assignOrUpdateRole(
                    StaffCompat.getServer(player),
                    uuid,
                    realName,
                    externalGroup,
                    "LuckPerms",
                    false
            );
            // assignOrUpdateRole already initiated PIN gate / role setup for the online player
            if (isFrozen(player) || DutyManager.isOnDuty(player) || DutyManager.isInNoAdminMode(uuid)) {
                return;
            }
        } else if (externalGroup == null && profile != null && LuckPermsBridge.isSyncEnabled()) {
            // Group/nodes removed in LuckPerms while offline -> respect LuckPerms priority and demote cleanly
            StaffProfileManager.demoteToPlayer(StaffCompat.getServer(player), uuid, "LuckPerms", false);
            profile = null;
        }

        if (profile == null) {
            // Regular player or Hidden OP: restore any orphaned survival snapshot if demoted while offline.
            DutyManager.restoreOrphanedSnapshotIfPresent(player);
            MinecraftServer server = StaffCompat.getServer(player);
            DisguiseManager.syncAllVanishedForViewer(server, player);
            return;
        }

        StaffProfileManager.updateRealName(uuid, realName);

        // MEDIA is strictly a content-creator role (no moderation permissions, no PIN gate).
        if (profile.group() == StaffGroup.MEDIA) {
            DutyManager.restoreOrphanedSnapshotIfPresent(player);
            MinecraftServer server = StaffCompat.getServer(player);
            DisguiseManager.syncAllVanishedForViewer(server, player);
            return;
        }

        if (profile.isCooldownActive()) {
            Component denial = checkLoginCooldown(uuid);
            if (denial != null) {
                player.connection.disconnect(denial);
                return;
            }
        }

        if (profile.isPendingPinSetup() || !profile.hasPin()) {
            requirePinSetup(player, profile);
            return;
        }

        if (profile.isReady()) {
            StaffCoreConfig cfg = StaffCoreConfig.get();
            if (profile.group() == StaffGroup.ADMIN && !cfg.requirePinForAdmin) {
                onAuthenticatedJoin(player, profile);
                return;
            }
            requirePinVerify(player, profile);
        }
    }

    public static void requirePinSetup(ServerPlayer player, StaffProfile profile) {
        if (player == null || profile == null) {
            return;
        }
        freezePlayer(player, FreezeMode.SETUP_PIN);
        player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.pin.prompt_setup", profile.group().name()));
        DisguiseManager.refreshTabForAll(StaffCompat.getServer(player), player);
    }

    public static void requirePinVerify(ServerPlayer player, StaffProfile profile) {
        if (player == null || profile == null) {
            return;
        }
        freezePlayer(player, FreezeMode.VERIFY_PIN);
        player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.pin.prompt_verify", profile.group().name()));
        DisguiseManager.refreshTabForAll(StaffCompat.getServer(player), player);
    }

    public static void applyAuthenticatedRole(ServerPlayer player, StaffProfile profile) {
        if (player != null && profile != null) {
            onAuthenticatedJoin(player, profile);
        }
    }

    private static void onAuthenticatedJoin(ServerPlayer player, StaffProfile profile) {
        MinecraftServer server = StaffCompat.getServer(player);
        if (profile.group() == StaffGroup.MODER) {
            // MODER always admins in duty mode upon authentication.
            DutyManager.enterDuty(player);
            return;
        }

        if (profile.group() == StaffGroup.ADMIN) {
            // ADMIN spawns in regular player mode (NO_ADMIN), optionally with random outside-duty alias.
            DutyManager.onAdminEnterNoAdminMode(player);
            player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.admin_spawn_no_admin"));
            String alias = DisguiseManager.getOutsideDutyAlias(player.getUUID());
            if (alias != null) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.admin_alias_active", alias));
            }
            DisguiseManager.syncVanishVisibilityForAll(server, player);
            DisguiseManager.syncAllVanishedForViewer(server, player);
            DisguiseManager.refreshAllTabsForViewer(server, player);
            DisguiseManager.refreshTabForAll(server, player);
            return;
        }

        // OWNER: unfrozen, normal mode (can toggle /staff or /aduty freely).
        DisguiseManager.removeFromHiddenTeam(server, player);
        DisguiseManager.syncVanishVisibilityForAll(server, player);
        DisguiseManager.syncAllVanishedForViewer(server, player);
        DisguiseManager.refreshAllTabsForViewer(server, player);
        DisguiseManager.refreshTabForAll(server, player);
    }

    public static void onPlayerQuit(ServerPlayer player) {
        FreezeSession session = FROZEN.remove(player.getUUID());
        if (session != null) {
            if (!session.hadInvisibilityBefore) {
                player.removeEffect(MobEffects.INVISIBILITY);
            }
            DisguiseManager.removeFromHiddenTeam(StaffCompat.getServer(player), player);
        }
    }

    public static void unfreezeForRemoval(ServerPlayer player) {
        FreezeSession session = FROZEN.remove(player.getUUID());
        if (session != null) {
            if (!session.hadInvisibilityBefore) {
                player.removeEffect(MobEffects.INVISIBILITY);
            }
            MinecraftServer server = StaffCompat.getServer(player);
            DisguiseManager.removeFromHiddenTeam(server, player);
            DisguiseManager.syncVanishVisibilityForAll(server, player);
            DisguiseManager.refreshTabForAll(server, player);
        }
    }

    public static void clearAll() {
        FROZEN.clear();
    }

    private static void freezePlayer(ServerPlayer player, FreezeMode mode) {
        player.closeContainer();
        boolean hadInvis = player.hasEffect(MobEffects.INVISIBILITY);
        FreezeSession session = new FreezeSession(
                player.getUUID(),
                mode,
                StaffCompat.getServerLevel(player).dimension(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                player.getXRot(),
                hadInvis
        );
        FROZEN.put(player.getUUID(), session);
        applySilentInvisibility(player);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        MinecraftServer server = StaffCompat.getServer(player);
        DisguiseManager.addToHiddenTeam(server, player);
        DisguiseManager.syncVanishVisibilityForAll(server, player);
        DisguiseManager.syncAllVanishedForViewer(server, player);
    }

    public static void applySilentInvisibility(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(
                MobEffects.INVISIBILITY,
                MobEffectInstance.INFINITE_DURATION,
                0,
                false,
                false,
                false
        ));
    }

    public static void enforceAnchor(ServerPlayer player, boolean forceTeleport) {
        FreezeSession session = FROZEN.get(player.getUUID());
        if (session == null) {
            return;
        }
        double dx = player.getX() - session.x;
        double dy = player.getY() - session.y;
        double dz = player.getZ() - session.z;
        if (forceTeleport || (dx * dx + dy * dy + dz * dz) > 0.0025) {
            player.connection.teleport(session.x, session.y, session.z, session.yRot, session.xRot);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    public static void remindFrozen(ServerPlayer player) {
        FreezeSession session = FROZEN.get(player.getUUID());
        if (session == null) {
            ManualFreezeManager.remindFrozen(player);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - session.lastReminderMs < REMINDER_INTERVAL_MS) {
            return;
        }
        session.lastReminderMs = now;
        String key = session.mode == FreezeMode.SETUP_PIN
                ? "staffcore.pin.actionbar_setup"
                : "staffcore.pin.actionbar_verify";
        player.sendSystemMessage(StaffStyle.errorKey(player, key), true);
    }

    public static void tickServer(MinecraftServer server) {
        if (FROZEN.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        int timeoutSec = Math.max(10, StaffCoreConfig.get().pinTimeoutSeconds);
        long timeoutMs = timeoutSec * 1000L;
        for (FreezeSession session : FROZEN.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.uuid);
            if (player == null) {
                FROZEN.remove(session.uuid);
                continue;
            }
            if ((now - session.lastActivityMs) >= timeoutMs) {
                FROZEN.remove(session.uuid);
                if (!session.hadInvisibilityBefore) {
                    player.removeEffect(MobEffects.INVISIBILITY);
                }
                DisguiseManager.removeFromHiddenTeam(server, player);
                StaffAuditManager.record(
                        player,
                        AuditCategory.PIN_FAIL,
                        "PIN authentication timed out after " + timeoutSec + "s of inactivity"
                );
                if (player.connection != null) {
                    player.connection.disconnect(StaffStyle.errorKey(player, "staffcore.pin.timeout_kick", timeoutSec));
                }
                continue;
            }
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
            enforceAnchor(player, false);
            if (!player.hasEffect(MobEffects.INVISIBILITY)) {
                applySilentInvisibility(player);
            }
            if (now - session.lastReminderMs >= REMINDER_INTERVAL_MS) {
                session.lastReminderMs = now;
                String key = session.mode == FreezeMode.SETUP_PIN
                        ? "staffcore.pin.actionbar_setup"
                        : "staffcore.pin.actionbar_verify";
                player.sendSystemMessage(StaffStyle.infoKey(player, key), true);
            }
        }
    }

    public static boolean handlePinSetup(ServerPlayer player, String rawPin) {
        StaffProfile profile = StaffProfileManager.getActive(player);
        FreezeSession session = FROZEN.get(player.getUUID());
        if (profile == null || !profile.isPendingPinSetup() || session == null || session.mode != FreezeMode.SETUP_PIN) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.pin.not_required"));
            return false;
        }
        session.lastActivityMs = System.currentTimeMillis();

        if (!PinHasher.isValidPin(rawPin)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.pin.invalid_format"));
            return false;
        }

        StaffCoreConfig cfg = StaffCoreConfig.get();
        boolean skipCooldown = StaffPermissions.shouldSkipOnboardingCooldown(player, profile);
        boolean readyImmediately = StaffProfileManager.completePinSetup(
                profile,
                rawPin,
                skipCooldown,
                cfg.onboardingCooldownMinutes
        );

        MinecraftServer server = StaffCompat.getServer(player);
        StaffAuditManager.record(
                player,
                AuditCategory.PIN_SETUP,
                readyImmediately
                        ? "Completed initial PIN setup (cooldown bypassed -> READY)"
                        : "Completed initial PIN setup (cooldown " + cfg.onboardingCooldownMinutes + "m started)"
        );

        FROZEN.remove(player.getUUID());
        if (!session.hadInvisibilityBefore) {
            player.removeEffect(MobEffects.INVISIBILITY);
        }

        if (readyImmediately) {
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.pin.setup_bypassed"));
            onAuthenticatedJoin(player, profile);
            return true;
        }

        DisguiseManager.removeFromHiddenTeam(server, player);
        alertSeniorsKey(
                server,
                "staffcore.pin.alert_cooldown",
                StaffCompat.getPlayerName(player),
                profile.group().name(),
                cfg.onboardingCooldownMinutes
        );

        player.connection.disconnect(Component.empty()
                .append(StaffStyle.success(StaffLang.tr(player, "staffcore.pin.setup_kick_header") + "\n"))
                .append(StaffStyle.info(StaffLang.tr(player, "staffcore.pin.setup_kick_wait", cfg.onboardingCooldownMinutes) + "\n"))
                .append(StaffStyle.info(StaffLang.tr(player, "staffcore.pin.setup_kick_hint"))));
        return true;
    }

    public static boolean handlePinVerify(ServerPlayer player, String rawPin) {
        StaffProfile profile = StaffProfileManager.getActive(player);
        FreezeSession session = FROZEN.get(player.getUUID());
        if (profile == null || !profile.isReady() || session == null || session.mode != FreezeMode.VERIFY_PIN) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.pin.not_required"));
            return false;
        }
        session.lastActivityMs = System.currentTimeMillis();

        MinecraftServer server = StaffCompat.getServer(player);
        if (PinHasher.verifyPin(player.getUUID(), rawPin, profile.pinHash, profile.pinSalt)) {
            FROZEN.remove(player.getUUID());
            if (!session.hadInvisibilityBefore) {
                player.removeEffect(MobEffects.INVISIBILITY);
            }
            StaffAuditManager.record(player, AuditCategory.PIN_SUCCESS, "PIN verified successfully");
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.pin.verified"));
            onAuthenticatedJoin(player, profile);
            return true;
        }

        session.failedAttempts++;
        int maxAttempts = StaffCoreConfig.get().maxPinAttempts;
        StaffAuditManager.record(
                player,
                AuditCategory.PIN_FAIL,
                "Invalid PIN attempt " + session.failedAttempts + "/" + maxAttempts
        );

        if (session.failedAttempts >= maxAttempts) {
            alertSeniorsKey(
                    server,
                    "staffcore.pin.alert_exceeded",
                    StaffCompat.getPlayerName(player),
                    profile.group().name(),
                    session.failedAttempts,
                    maxAttempts
            );
            StaffCore.LOGGER.warn("[StaffCore ALERT] {} ({}) exceeded PIN attempts ({}/{})",
                    StaffCompat.getPlayerName(player), profile.group().name(), session.failedAttempts, maxAttempts);

            FROZEN.remove(player.getUUID());
            if (!session.hadInvisibilityBefore) {
                player.removeEffect(MobEffects.INVISIBILITY);
            }
            DisguiseManager.removeFromHiddenTeam(server, player);
            player.connection.disconnect(StaffStyle.errorKey(player, "staffcore.pin.exceeded_kick", maxAttempts));
            return false;
        }

        int left = maxAttempts - session.failedAttempts;
        player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.pin.invalid_attempts_left", left));
        return false;
    }

    public static void alertSeniorsKey(MinecraftServer server, String key, Object... args) {
        if (server == null) {
            return;
        }
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (StaffPermissions.isSeniorAlertRecipient(online)) {
                online.sendSystemMessage(StaffStyle.alert(StaffLang.tr(online, key, args)));
            }
        }
    }
}
