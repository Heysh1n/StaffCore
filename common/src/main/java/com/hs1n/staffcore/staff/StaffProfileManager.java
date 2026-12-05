package com.hs1n.staffcore.staff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.compat.ResolvedIdentity;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffGroup;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class StaffProfileManager {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type PROFILE_LIST_TYPE = new TypeToken<List<StaffProfile>>() {}.getType();

    private static final Map<UUID, StaffProfile> PROFILES = new ConcurrentHashMap<>();
    private static volatile Path storagePath;

    private StaffProfileManager() {
    }

    public static synchronized void load(MinecraftServer server) {
        PROFILES.clear();
        storagePath = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("staffcore")
                .resolve("staff_profiles.json");

        if (!Files.exists(storagePath)) {
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(storagePath, StandardCharsets.UTF_8)) {
            List<StaffProfile> loaded = GSON.fromJson(reader, PROFILE_LIST_TYPE);
            if (loaded != null) {
                for (StaffProfile profile : loaded) {
                    if (profile == null) {
                        continue;
                    }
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
                    PROFILES.put(id, profile);
                }
            }
            StaffCore.LOGGER.info("Loaded {} staff profile(s) from {}", PROFILES.size(), storagePath);
        } catch (IOException | JsonParseException e) {
            StaffCore.LOGGER.error("Failed to read staff profiles from {}", storagePath, e);
        }
    }

    public static synchronized void save() {
        Path target = storagePath;
        if (target == null) {
            return;
        }
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            List<StaffProfile> snapshot = new ArrayList<>(PROFILES.values());
            snapshot.sort(Comparator.comparing(p -> p.realName == null ? "" : p.realName, String.CASE_INSENSITIVE_ORDER));

            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(snapshot, PROFILE_LIST_TYPE, writer);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            StaffCore.LOGGER.error("Failed to save staff profiles to {}", target, e);
        }
    }

    public static synchronized void clear() {
        PROFILES.clear();
        storagePath = null;
    }

    public static StaffProfile get(UUID uuid) {
        return uuid == null ? null : PROFILES.get(uuid);
    }

    public static StaffProfile get(ServerPlayer player) {
        return player == null ? null : PROFILES.get(player.getUUID());
    }

    public static StaffProfile findByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (StaffProfile profile : PROFILES.values()) {
            if (profile.realName != null && profile.realName.equalsIgnoreCase(name)) {
                return profile;
            }
        }
        try {
            return PROFILES.get(UUID.fromString(name.trim()));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static Collection<StaffProfile> getAll() {
        return List.copyOf(PROFILES.values());
    }

    public static List<StaffProfile> getAllSorted() {
        List<StaffProfile> list = new ArrayList<>(PROFILES.values());
        list.sort(Comparator
                .comparingInt((StaffProfile p) -> -p.group().rank())
                .thenComparing(p -> p.realName == null ? "" : p.realName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public static synchronized StaffProfile assignStaff(UUID uuid, String realName, StaffGroup group, String assignedBy) {
        StaffProfile profile = new StaffProfile(uuid, realName, group, assignedBy);
        PROFILES.put(uuid, profile);
        save();
        return profile;
    }

    public static synchronized StaffProfile removeStaff(UUID uuid) {
        StaffProfile removed = PROFILES.remove(uuid);
        if (removed != null) {
            save();
        }
        return removed;
    }

    public static synchronized boolean resetPin(UUID uuid) {
        StaffProfile profile = PROFILES.get(uuid);
        if (profile == null) {
            return false;
        }
        profile.pinHash = "";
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
        profile.pinHash = PinHasher.hashPin(profile.uuidValue(), rawPin);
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
