package com.hs1n.staffcore.staff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.hs1n.heynightlib.util.PathSecurity;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.compat.StaffCompat;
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
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerRecordManager {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type RECORD_LIST_TYPE = new TypeToken<List<PlayerRecord>>() {}.getType();

    private static final Map<UUID, PlayerRecord> RECORDS = new ConcurrentHashMap<>();
    private static volatile Path storageDir;
    private static volatile Path storagePath;

    public static final class NameEntry {
        public String name;
        public long seenAtEpochMs;

        public NameEntry() {
        }

        public NameEntry(String name, long seenAtEpochMs) {
            this.name = name;
            this.seenAtEpochMs = seenAtEpochMs;
        }
    }

    public static final class PlayerRecord {
        public String uuid;
        public String lastName;
        public String lastIp;
        public long firstSeenEpochMs;
        public long lastSeenEpochMs;
        public List<NameEntry> nameHistory = new ArrayList<>();
        public List<String> ipHistory = new ArrayList<>();

        public PlayerRecord() {
        }

        public UUID uuidValue() {
            try {
                return uuid == null ? null : UUID.fromString(uuid);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    private PlayerRecordManager() {
    }

    public static synchronized void load(MinecraftServer server) {
        RECORDS.clear();
        storageDir = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("staffcore")
                .toAbsolutePath()
                .normalize();
        storagePath = PathSecurity.resolveSafeChild(storageDir, "player_history", ".json");

        if (!Files.exists(storagePath)) {
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(storagePath, StandardCharsets.UTF_8)) {
            List<PlayerRecord> loaded = GSON.fromJson(reader, RECORD_LIST_TYPE);
            if (loaded != null) {
                for (PlayerRecord rec : loaded) {
                    if (rec == null || rec.uuidValue() == null) {
                        continue;
                    }
                    if (rec.nameHistory == null) {
                        rec.nameHistory = new ArrayList<>();
                    }
                    if (rec.ipHistory == null) {
                        rec.ipHistory = new ArrayList<>();
                    }
                    RECORDS.put(rec.uuidValue(), rec);
                }
            }
            StaffCore.LOGGER.info("Loaded {} player history record(s)", RECORDS.size());
        } catch (IOException | JsonParseException e) {
            StaffCore.LOGGER.error("Failed to load player records from {}", storagePath, e);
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
            List<PlayerRecord> snapshot = new ArrayList<>(RECORDS.values());
            snapshot.sort(Comparator.comparing(r -> r.lastName == null ? "" : r.lastName, String.CASE_INSENSITIVE_ORDER));

            Path tmp = PathSecurity.resolveSafeSiblingTemp(base, safeTarget);
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(snapshot, RECORD_LIST_TYPE, writer);
            }
            try {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | SecurityException e) {
            StaffCore.LOGGER.error("Failed to save player records to {}", target, e);
        }
    }

    public static synchronized void clear() {
        RECORDS.clear();
        storageDir = null;
        storagePath = null;
    }

    public static synchronized void recordJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        String name = StaffCompat.getPlayerName(player);
        String ip = normalizeIp(player.getIpAddress());
        long now = System.currentTimeMillis();

        PlayerRecord rec = RECORDS.computeIfAbsent(uuid, id -> {
            PlayerRecord created = new PlayerRecord();
            created.uuid = id.toString();
            created.firstSeenEpochMs = now;
            return created;
        });

        rec.lastName = name;
        rec.lastSeenEpochMs = now;

        if (rec.nameHistory.isEmpty() || !name.equals(rec.nameHistory.get(rec.nameHistory.size() - 1).name)) {
            rec.nameHistory.add(new NameEntry(name, now));
        }

        if (ip != null && !ip.isBlank()) {
            rec.lastIp = ip;
            if (!rec.ipHistory.contains(ip)) {
                rec.ipHistory.add(ip);
            }
        }
        save();
    }

    public static PlayerRecord get(UUID uuid) {
        return uuid == null ? null : RECORDS.get(uuid);
    }

    public static PlayerRecord findByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (PlayerRecord rec : RECORDS.values()) {
            if (rec.lastName != null && rec.lastName.equalsIgnoreCase(name)) {
                return rec;
            }
        }
        for (PlayerRecord rec : RECORDS.values()) {
            for (NameEntry entry : rec.nameHistory) {
                if (entry != null && entry.name != null && entry.name.equalsIgnoreCase(name)) {
                    return rec;
                }
            }
        }
        try {
            return RECORDS.get(UUID.fromString(name.trim()));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static List<PlayerRecord> getAllSorted() {
        List<PlayerRecord> list = new ArrayList<>(RECORDS.values());
        list.sort(Comparator.comparingLong((PlayerRecord r) -> -r.lastSeenEpochMs));
        return list;
    }

    public static List<PlayerRecord> findAltAccounts(UUID targetUuid) {
        PlayerRecord target = RECORDS.get(targetUuid);
        if (target == null || target.ipHistory == null || target.ipHistory.isEmpty()) {
            return List.of();
        }
        Set<String> targetIps = new LinkedHashSet<>(target.ipHistory);
        List<PlayerRecord> alts = new ArrayList<>();
        for (PlayerRecord other : RECORDS.values()) {
            UUID otherId = other.uuidValue();
            if (otherId == null || otherId.equals(targetUuid) || other.ipHistory == null) {
                continue;
            }
            for (String ip : other.ipHistory) {
                if (targetIps.contains(ip)) {
                    alts.add(other);
                    break;
                }
            }
        }
        alts.sort(Comparator.comparing(r -> r.lastName == null ? "" : r.lastName, String.CASE_INSENSITIVE_ORDER));
        return alts;
    }

    private static String normalizeIp(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        int colonIdx = trimmed.lastIndexOf(':');
        if (colonIdx > 0 && trimmed.indexOf(':') == colonIdx) {
            trimmed = trimmed.substring(0, colonIdx);
        }
        return trimmed;
    }
}
