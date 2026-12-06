package com.hs1n.staffcore.staff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.heynightlib.util.PathSecurity;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.LuckPermsBridge;
import com.hs1n.staffcore.compat.ResolvedIdentity;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.disguise.MobDisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class StaffProfileManager {
    private static final Gson STORAGE_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type STORED_LIST_TYPE = new TypeToken<List<StoredStaffProfile>>() {}.getType();

    private static final Map<UUID, StaffProfile> PROFILES = new ConcurrentHashMap<>();
    private static volatile Path storageDir;
    private static volatile Path storagePath;
    private static volatile MinecraftServer activeServer;

    /**
     * Private server-side disk persistence DTO — the ONLY representation that serializes
     * {@code pinHash} and {@code pinSalt} to {@code world/data/staffcore/staff_profiles.json}.
     */
    private static final class StoredStaffProfile {
        String uuid;
        String realName;
        String groupId;
        String pinHash;
        String pinSalt;
        boolean active = true;
        int onboardingStage;
        long cooldownUntilEpochMs;
        boolean cooldownBypassed;
        long assignedAtEpochMs;
        String assignedBy;

        static StoredStaffProfile from(StaffProfile p) {
            StoredStaffProfile dto = new StoredStaffProfile();
            dto.uuid = p.uuid;
            dto.realName = p.realName;
            dto.groupId = p.groupId;
            dto.pinHash = p.pinHash == null ? "" : p.pinHash;
            dto.pinSalt = p.pinSalt == null ? "" : p.pinSalt;
            dto.active = p.active;
            dto.onboardingStage = p.onboardingStage;
            dto.cooldownUntilEpochMs = p.cooldownUntilEpochMs;
            dto.cooldownBypassed = p.cooldownBypassed;
            dto.assignedAtEpochMs = p.assignedAtEpochMs;
            dto.assignedBy = p.assignedBy;
            return dto;
        }

        StaffProfile toProfile() {
            StaffProfile p = new StaffProfile();
            p.uuid = this.uuid;
            p.realName = this.realName;
            p.groupId = this.groupId;
            p.pinHash = this.pinHash == null ? "" : this.pinHash;
            p.pinSalt = this.pinSalt == null ? "" : this.pinSalt;
            p.active = this.active;
            p.onboardingStage = this.onboardingStage;
            p.cooldownUntilEpochMs = this.cooldownUntilEpochMs;
            p.cooldownBypassed = this.cooldownBypassed;
            p.assignedAtEpochMs = this.assignedAtEpochMs;
            p.assignedBy = this.assignedBy;
            return p;
        }
    }

    private StaffProfileManager() {
    }

    public static synchronized void load(MinecraftServer server) {
        activeServer = server;
        PROFILES.clear();
        storageDir = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("staffcore")
                .toAbsolutePath()
                .normalize();
        storagePath = PathSecurity.resolveSafeChild(storageDir, "staff_profiles", ".json");

        if (!Files.exists(storagePath)) {
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(storagePath, StandardCharsets.UTF_8)) {
            List<StoredStaffProfile> loaded = STORAGE_GSON.fromJson(reader, STORED_LIST_TYPE);
            if (loaded != null) {
                for (StoredStaffProfile dto : loaded) {
                    if (dto == null) {
                        continue;
                    }
                    StaffProfile profile = dto.toProfile();
                    UUID id = profile.uuidValue();
                    if (id == null) {
                        continue;
                    }
                    if (profile.groupId == null || StaffGroup.fromString(profile.groupId) == null) {
                        profile.groupId = StaffGroup.MODER.name();
                    } else {
                        profile.groupId = profile.group().name();
                    }
                    if (profile.realName == null) {
                        profile.realName = id.toString();
                    }
                    if (profile.pinHash == null) {
                        profile.pinHash = "";
                    }
                    if (profile.pinSalt == null) {
                        profile.pinSalt = "";
                    }
                    PROFILES.put(id, profile);
                }
            }
            StaffCore.LOGGER.info("Loaded {} staff profile(s) ({} active) from {}",
                    PROFILES.size(), getAllActive().size(), storagePath);
        } catch (IOException | JsonParseException e) {
            StaffCore.LOGGER.error("Failed to read staff profiles from {}", storagePath, e);
        }
    }

    public static synchronized void save() {
        Path base = storageDir;
        Path target = storagePath;
        if (base == null || target == null) {
            return;
        }
        try {
            Path safeTarget = PathSecurity.assertWithinDirectory(base, target);
            Path parent = safeTarget.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            List<StaffProfile> snapshot = new ArrayList<>(PROFILES.values());
            snapshot.sort(Comparator.comparing(p -> p.realName == null ? "" : p.realName, String.CASE_INSENSITIVE_ORDER));
            List<StoredStaffProfile> dtoList = new ArrayList<>(snapshot.size());
            for (StaffProfile p : snapshot) {
                dtoList.add(StoredStaffProfile.from(p));
            }

            Path tmp = PathSecurity.resolveSafeSiblingTemp(base, safeTarget);
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                STORAGE_GSON.toJson(dtoList, STORED_LIST_TYPE, writer);
            }
            try {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | SecurityException e) {
            StaffCore.LOGGER.error("Failed to save staff profiles to {}", target, e);
        }
    }

    public static synchronized void clear() {
        PROFILES.clear();
        storageDir = null;
        storagePath = null;
        activeServer = null;
    }

    /**
     * Returns any stored profile (active or archived with preserved PIN hash).
     */
    public static StaffProfile get(UUID uuid) {
        return uuid == null ? null : PROFILES.get(uuid);
    }

    public static StaffProfile get(ServerPlayer player) {
        return player == null ? null : PROFILES.get(player.getUUID());
    }

    /**
     * Returns the profile ONLY if the player currently holds an active staff role.
     */
    public static StaffProfile getActive(UUID uuid) {
        StaffProfile profile = get(uuid);
        return profile != null && profile.isActiveStaff() ? profile : null;
    }

    public static StaffProfile getActive(ServerPlayer player) {
        return player == null ? null : getActive(player.getUUID());
    }

    public static StaffProfile findByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        StaffProfile inactiveFallback = null;
        for (StaffProfile profile : PROFILES.values()) {
            if (profile.realName != null && profile.realName.equalsIgnoreCase(name)) {
                if (profile.isActiveStaff()) {
                    return profile;
                }
                inactiveFallback = profile;
            }
        }
        if (inactiveFallback != null) {
            return inactiveFallback;
        }
        try {
            return PROFILES.get(UUID.fromString(name.trim()));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static StaffProfile findActiveByName(String name) {
        StaffProfile found = findByName(name);
        return found != null && found.isActiveStaff() ? found : null;
    }

    public static Collection<StaffProfile> getAll() {
        return List.copyOf(PROFILES.values());
    }

    public static List<StaffProfile> getAllActive() {
        List<StaffProfile> list = new ArrayList<>();
        for (StaffProfile p : PROFILES.values()) {
            if (p.isActiveStaff()) {
                list.add(p);
            }
        }
        return list;
    }

    public static List<StaffProfile> getAllSorted() {
        List<StaffProfile> list = new ArrayList<>(PROFILES.values());
        list.sort(Comparator
                .comparingInt((StaffProfile p) -> -p.group().rank())
                .thenComparing(p -> p.realName == null ? "" : p.realName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public static List<StaffProfile> getAllActiveSorted() {
        List<StaffProfile> list = getAllActive();
        list.sort(Comparator
                .comparingInt((StaffProfile p) -> -p.group().rank())
                .thenComparing(p -> p.realName == null ? "" : p.realName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    /**
     * Assigns or changes a player's staff role while preserving existing {@code pinHash}:
     * <ul>
     *     <li>PLAYER -&gt; staff without PIN: requires initial PIN setup (stage 0).</li>
     *     <li>PLAYER -&gt; staff with preserved PIN: restores READY stage and requires old PIN verification.</li>
     *     <li>Staff -&gt; Staff (promotion/demotion inside staff): preserves PIN hash and active auth state.</li>
     * </ul>
     */
    public static synchronized StaffProfile assignOrUpdateRole(
            MinecraftServer server,
            UUID uuid,
            String realName,
            StaffGroup newGroup,
            String assignedBy,
            boolean syncLuckPerms
    ) {
        StaffProfile existing = PROFILES.get(uuid);
        boolean wasActiveStaff = existing != null && existing.isActiveStaff();
        StaffGroup previousGroup = wasActiveStaff ? existing.group() : null;
        boolean hadPin = existing != null && existing.hasPin();

        StaffProfile profile;
        if (existing == null) {
            profile = new StaffProfile(uuid, realName, newGroup, assignedBy);
            if (newGroup == StaffGroup.MEDIA) {
                profile.onboardingStage = StaffProfile.STAGE_READY;
                profile.cooldownBypassed = true;
            }
            PROFILES.put(uuid, profile);
        } else {
            profile = existing;
            if (realName != null && !realName.isBlank()) {
                profile.realName = realName;
            }
            profile.groupId = newGroup.name();
            profile.assignedBy = assignedBy;
            profile.assignedAtEpochMs = System.currentTimeMillis();
            profile.active = true;

            if (newGroup == StaffGroup.MEDIA) {
                profile.onboardingStage = StaffProfile.STAGE_READY;
                profile.cooldownUntilEpochMs = 0L;
            } else if (!hadPin) {
                profile.pinHash = "";
                profile.pinSalt = "";
                profile.onboardingStage = StaffProfile.STAGE_PENDING_PIN_SETUP;
                profile.cooldownUntilEpochMs = 0L;
            } else if (!wasActiveStaff) {
                // Returning from PLAYER with preserved PIN hash -> must verify old PIN
                profile.onboardingStage = StaffProfile.STAGE_READY;
                profile.cooldownUntilEpochMs = 0L;
            }
            // If wasActiveStaff && hadPin: preserve pinHash and onboardingStage untouched!
        }
        save();

        if (syncLuckPerms && StaffCoreConfig.get().syncLuckPermsNodes) {
            LuckPermsBridge.syncGroupToLuckPerms(uuid, newGroup);
        } else {
            PermissionService.trackPlayerRank(uuid, StaffCore.MOD_ID, newGroup.name().toLowerCase(Locale.ROOT));
        }

        String resolvedName = profile.realName != null ? profile.realName : uuid.toString();
        String auditDetail = wasActiveStaff
                ? "Role changed " + (previousGroup != null ? previousGroup.name() : "?") + " -> " + newGroup.name()
                        + " (pinPreserved=" + hadPin + ") by " + assignedBy
                : "Assigned to " + newGroup.name()
                        + " (pinPreserved=" + hadPin + ", stage=" + profile.stageName() + ") by " + assignedBy;
        StaffAuditManager.recordForTarget(uuid, resolvedName, newGroup.name(), AuditCategory.STAFF_CHANGE, auditDetail);

        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(uuid) : null;
        if (online != null) {
            if (!StaffPermissions.canUseMediaPanel(online)) {
                MobDisguiseManager.clearDisguise(online, false);
            }
            if (newGroup == StaffGroup.MEDIA) {
                if (DutyManager.isOnDuty(online)) {
                    DutyManager.exitDuty(online, false, true);
                } else if (DutyManager.isVanished(uuid)) {
                    DutyManager.setVanished(online, false, false);
                }
                PinGateManager.unfreezeForRemoval(online);
                DisguiseManager.onExitDutyComplete(online);
                online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.rank_changed_target", newGroup.name()));
                DisguiseManager.refreshAllTabs(server);
            } else if (!wasActiveStaff || previousGroup == StaffGroup.MEDIA) {
                if (!hadPin) {
                    PinGateManager.requirePinSetup(online, profile);
                } else {
                    StaffCoreConfig cfg = StaffCoreConfig.get();
                    if (newGroup == StaffGroup.ADMIN && !cfg.requirePinForAdmin) {
                        PinGateManager.applyAuthenticatedRole(online, profile);
                    } else {
                        PinGateManager.requirePinVerify(online, profile);
                    }
                }
            } else {
                // Rank changed while already active moderation staff -> never reset PIN!
                if (!PinGateManager.isFrozen(online) && profile.isReady()) {
                    if (newGroup == StaffGroup.MODER && !DutyManager.isOnDuty(online)) {
                        DutyManager.enterDuty(online);
                    } else if (DutyManager.isOnDuty(online)) {
                        DisguiseManager.onEnterDuty(online);
                    } else if (newGroup == StaffGroup.ADMIN) {
                        DutyManager.onAdminEnterNoAdminMode(online);
                    } else {
                        DisguiseManager.onExitDutyComplete(online);
                    }
                    online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.rank_changed_target", newGroup.name()));
                    DisguiseManager.refreshAllTabs(server);
                } else {
                    online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.rank_changed_target", newGroup.name()));
                    DisguiseManager.refreshTabForAll(server, online);
                }
            }
        }
        return profile;
    }

    /**
     * Demotes a staff member back to regular PLAYER: terminates active duty/vanish/PIN/disguise
     * session cleanly while preserving {@code pinHash} in the archived profile for future re-hire.
     */
    public static synchronized StaffProfile demoteToPlayer(
            MinecraftServer server,
            UUID uuid,
            String actorName,
            boolean syncLuckPerms
    ) {
        StaffProfile profile = PROFILES.get(uuid);
        if (profile == null || !profile.isActiveStaff()) {
            return null;
        }
        String removedName = profile.realName;
        String removedGroup = profile.group().name();

        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(uuid) : null;
        if (online != null) {
            if (DutyManager.isOnDuty(online)) {
                DutyManager.exitDuty(online, false, true);
            } else if (DutyManager.isVanished(uuid)) {
                DutyManager.setVanished(online, false, false);
            }
            PinGateManager.unfreezeForRemoval(online);
            MobDisguiseManager.clearDisguise(online, false);
            DisguiseManager.onExitDutyComplete(online);
        } else {
            MobDisguiseManager.clearDisguiseByUuid(server, uuid);
        }
        StaffChatManager.clear(uuid);

        if (profile.hasPin()) {
            // Preserve pinHash in archived profile so returning to staff asks for the old PIN
            profile.active = false;
            profile.cooldownUntilEpochMs = 0L;
        } else {
            PROFILES.remove(uuid);
        }
        save();

        if (syncLuckPerms && StaffCoreConfig.get().syncLuckPermsNodes) {
            LuckPermsBridge.syncGroupToLuckPerms(uuid, null);
        } else {
            PermissionService.trackPlayerRank(uuid, StaffCore.MOD_ID, null);
        }

        StaffAuditManager.recordForTarget(
                uuid,
                removedName,
                removedGroup,
                AuditCategory.STAFF_CHANGE,
                "Removed from staff (" + removedGroup + ", pinPreserved=" + profile.hasPin() + ") by " + actorName
        );

        if (online != null) {
            online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.removed_target", removedGroup));
            DisguiseManager.refreshTabForAll(server, online);
        }
        return profile;
    }

    /**
     * Listener invoked by {@link PermissionService} when LuckPerms recalculates a player's
     * permissions or groups for the {@code staffcore} role scheme.
     */
    public static void onExternalRoleChanged(UUID playerId, String oldRank, String newRank) {
        MinecraftServer server = activeServer;
        if (server == null || playerId == null) {
            return;
        }
        StaffGroup targetGroup = StaffGroup.fromString(newRank);
        StaffProfile current = getActive(playerId);

        if (targetGroup != null) {
            if (current != null && current.group() == targetGroup) {
                return;
            }
            String resolvedName = resolveBestName(server, playerId);
            assignOrUpdateRole(server, playerId, resolvedName, targetGroup, "LuckPerms", false);
        } else if (oldRank != null && current != null) {
            demoteToPlayer(server, playerId, "LuckPerms", false);
        }
    }

    private static String resolveBestName(MinecraftServer server, UUID uuid) {
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(uuid) : null;
        if (online != null) {
            return StaffCompat.getPlayerName(online);
        }
        StaffProfile existing = PROFILES.get(uuid);
        if (existing != null && existing.realName != null && !existing.realName.isBlank()) {
            return existing.realName;
        }
        PlayerRecordManager.PlayerRecord rec = PlayerRecordManager.get(uuid);
        if (rec != null && rec.lastName != null && !rec.lastName.isBlank()) {
            return rec.lastName;
        }
        return uuid.toString();
    }

    public static synchronized StaffProfile assignStaff(UUID uuid, String realName, StaffGroup group, String assignedBy) {
        return assignOrUpdateRole(activeServer, uuid, realName, group, assignedBy, true);
    }

    public static synchronized StaffProfile removeStaff(UUID uuid) {
        return demoteToPlayer(activeServer, uuid, "SERVER", true);
    }

    public static synchronized boolean resetPin(UUID uuid) {
        StaffProfile profile = PROFILES.get(uuid);
        if (profile == null) {
            return false;
        }
        profile.pinHash = "";
        profile.pinSalt = "";
        profile.onboardingStage = StaffProfile.STAGE_PENDING_PIN_SETUP;
        profile.cooldownUntilEpochMs = 0L;
        save();
        return true;
    }

    public static synchronized boolean updateRealName(UUID uuid, String realName) {
        StaffProfile profile = PROFILES.get(uuid);
        if (profile == null || realName == null || realName.isBlank()) {
            return false;
        }
        if (!realName.equals(profile.realName)) {
            profile.realName = realName;
            save();
            return true;
        }
        return false;
    }

    public static synchronized boolean completePinSetup(
            StaffProfile profile,
            String rawPin,
            boolean skipCooldown,
            int cooldownMinutes
    ) {
        if (profile == null || profile.uuidValue() == null) {
            return false;
        }
        String salt = PinHasher.generateSalt();
        profile.pinSalt = salt;
        profile.pinHash = PinHasher.hashPin(profile.uuidValue(), rawPin, salt);
        if (skipCooldown || cooldownMinutes <= 0) {
            profile.onboardingStage = StaffProfile.STAGE_READY;
            profile.cooldownUntilEpochMs = 0L;
            profile.cooldownBypassed = true;
        } else {
            profile.onboardingStage = StaffProfile.STAGE_COOLDOWN_ACTIVE;
            profile.cooldownUntilEpochMs = System.currentTimeMillis() + cooldownMinutes * 60_000L;
        }
        save();
        return profile.isReady();
    }

    public static synchronized boolean bypassCooldown(UUID uuid) {
        StaffProfile profile = PROFILES.get(uuid);
        if (profile == null) {
            return false;
        }
        profile.cooldownBypassed = true;
        profile.cooldownUntilEpochMs = 0L;
        if (profile.onboardingStage == StaffProfile.STAGE_COOLDOWN_ACTIVE) {
            profile.onboardingStage = StaffProfile.STAGE_READY;
        }
        save();
        return true;
    }

    public static synchronized boolean checkCooldownExpired(StaffProfile profile) {
        if (profile == null || !profile.isCooldownActive()) {
            return false;
        }
        if (profile.cooldownBypassed || System.currentTimeMillis() >= profile.cooldownUntilEpochMs) {
            profile.onboardingStage = StaffProfile.STAGE_READY;
            profile.cooldownUntilEpochMs = 0L;
            save();
            return true;
        }
        return false;
    }

    public static Optional<ResolvedIdentity> resolvePlayer(MinecraftServer server, String nameOrUuid) {
        if (server == null || nameOrUuid == null || nameOrUuid.isBlank()) {
            return Optional.empty();
        }
        ServerPlayer online = server.getPlayerList().getPlayerByName(nameOrUuid);
        if (online != null) {
            return Optional.of(new ResolvedIdentity(online.getUUID(), StaffCompat.getPlayerName(online)));
        }
        StaffProfile existing = findByName(nameOrUuid);
        if (existing != null && existing.uuidValue() != null) {
            return Optional.of(new ResolvedIdentity(existing.uuidValue(), existing.realName));
        }
        PlayerRecordManager.PlayerRecord rec = PlayerRecordManager.findByName(nameOrUuid);
        if (rec != null && rec.uuidValue() != null) {
            return Optional.of(new ResolvedIdentity(rec.uuidValue(), rec.lastName));
        }
        return StaffCompat.findOfflinePlayer(server, nameOrUuid);
    }
}
