package com.hs1n.staffcore.punish;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.staff.StaffPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PunishmentManager {
    public static final ResourceKey<Level> DEMORGAN_DIMENSION = StaffCompat.dimensionKey("staffcore", "demorgan");
    public static final double DEMORGAN_SPAWN_X = 0.5;
    public static final double DEMORGAN_SPAWN_Y = 64.0;
    public static final double DEMORGAN_SPAWN_Z = 0.5;

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type PACIFIST_MAP_TYPE = new TypeToken<Map<String, PacifistRecord>>() {}.getType();

    private static final Map<UUID, DemorganRecord> DEMORGAN = new ConcurrentHashMap<>();
    private static final Map<UUID, ReturnPoint> PENDING_RELEASES = new ConcurrentHashMap<>();
    private static final Map<UUID, PacifistRecord> PACIFIST = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_BORDER_WARN_MS = new ConcurrentHashMap<>();

    private static volatile Path demorganStoragePath;
    private static volatile Path pacifistsStoragePath;
    private static int tickCounter;

    public static final class ReturnPoint {
        public String dimension;
        public double x;
        public double y;
        public double z;
        public float yRot;
        public float xRot;

        public ReturnPoint() {
        }

        public ReturnPoint(String dimension, double x, double y, double z, float yRot, float xRot) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yRot = yRot;
            this.xRot = xRot;
        }
    }

    public static final class DemorganRecord {
        public String uuid;
        public String playerName;
        public long expiresAtEpochMs;
        public String reason;
        public String issuedBy;
        public ReturnPoint returnPoint;

        public DemorganRecord() {
        }

        public UUID uuidValue() {
            try {
                return uuid == null ? null : UUID.fromString(uuid);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    public static final class PacifistRecord {
        public String uuid;
        public String playerName;
        public long expiresAtEpochMs; // 0 = permanent
        public String issuedBy;

        public PacifistRecord() {
        }

        public UUID uuidValue() {
            try {
                return uuid == null ? null : UUID.fromString(uuid);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    private static final class DemorganPayload {
        Map<String, DemorganRecord> demorgan = new LinkedHashMap<>();
        Map<String, ReturnPoint> pendingReleases = new LinkedHashMap<>();
    }

    private PunishmentManager() {
    }

    public static synchronized void load(MinecraftServer server) {
        DEMORGAN.clear();
        PENDING_RELEASES.clear();
        PACIFIST.clear();
        LAST_BORDER_WARN_MS.clear();

        Path dataDir = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("staffcore");
        demorganStoragePath = dataDir.resolve("demorgan.json");
        pacifistsStoragePath = dataDir.resolve("pacifists.json");

        loadDemorgan();
        loadPacifists();
        StaffCore.LOGGER.info("Loaded {} Demorgan and {} Pacifist record(s)", DEMORGAN.size(), PACIFIST.size());
    }

    private static void loadDemorgan() {
        Path path = demorganStoragePath;
        if (path == null) {
            return;
        }
        if (!Files.exists(path)) {
            saveDemorgan();
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            DemorganPayload payload = GSON.fromJson(reader, DemorganPayload.class);
            if (payload != null) {
                if (payload.demorgan != null) {
                    for (Map.Entry<String, DemorganRecord> e : payload.demorgan.entrySet()) {
                        try {
                            UUID id = UUID.fromString(e.getKey());
                            if (e.getValue() != null) {
                                DEMORGAN.put(id, e.getValue());
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                if (payload.pendingReleases != null) {
                    for (Map.Entry<String, ReturnPoint> e : payload.pendingReleases.entrySet()) {
                        try {
                            UUID id = UUID.fromString(e.getKey());
                            if (e.getValue() != null) {
                                PENDING_RELEASES.put(id, e.getValue());
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
            }
        } catch (IOException | JsonParseException e) {
            StaffCore.LOGGER.error("Failed to read Demorgan data from {}", path, e);
        }
    }

    private static void loadPacifists() {
        Path path = pacifistsStoragePath;
        if (path == null) {
            return;
        }
        if (!Files.exists(path)) {
            savePacifists();
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Map<String, PacifistRecord> loaded = GSON.fromJson(reader, PACIFIST_MAP_TYPE);
            if (loaded != null) {
                for (Map.Entry<String, PacifistRecord> e : loaded.entrySet()) {
                    try {
                        UUID id = UUID.fromString(e.getKey());
                        if (e.getValue() != null) {
                            PACIFIST.put(id, e.getValue());
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        } catch (IOException | JsonParseException e) {
            StaffCore.LOGGER.error("Failed to read Pacifist data from {}", path, e);
        }
    }

    public static synchronized void saveDemorgan() {
        Path target = demorganStoragePath;
        if (target == null) {
            return;
        }
        DemorganPayload payload = new DemorganPayload();
        DEMORGAN.forEach((k, v) -> payload.demorgan.put(k.toString(), v));
        PENDING_RELEASES.forEach((k, v) -> payload.pendingReleases.put(k.toString(), v));
        writeAtomicJson(target, payload, DemorganPayload.class);
    }

    public static synchronized void savePacifists() {
        Path target = pacifistsStoragePath;
        if (target == null) {
            return;
        }
        Map<String, PacifistRecord> out = new LinkedHashMap<>();
        PACIFIST.forEach((k, v) -> out.put(k.toString(), v));
        writeAtomicJson(target, out, PACIFIST_MAP_TYPE);
    }

    private static void writeAtomicJson(Path target, Object value, Type type) {
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(value, type, writer);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            StaffCore.LOGGER.error("Failed to save JSON to {}", target, e);
        }
    }

    public static synchronized void clear() {
        DEMORGAN.clear();
        PENDING_RELEASES.clear();
        PACIFIST.clear();
        LAST_BORDER_WARN_MS.clear();
        demorganStoragePath = null;
        pacifistsStoragePath = null;
    }

    public static void configureDemorganLevel(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel level = server.getLevel(DEMORGAN_DIMENSION);
        if (level != null) {
            configureDemorganLevel(level);
        }
    }

    public static void configureDemorganLevel(ServerLevel level) {
        if (level == null || !DEMORGAN_DIMENSION.equals(level.dimension())) {
            return;
        }
        int radius = StaffCoreConfig.get().demorganBorderRadius;
        WorldBorder border = level.getWorldBorder();
        border.setCenter(0.0, 0.0);
        border.setSize(radius * 2.0);
        ensureSpawnPlatform(level);
    }

    /**
     * Generates a 9x9 bedrock starting platform centered at (0, 63, 0).
     */
    private static void ensureSpawnPlatform(ServerLevel level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                pos.set(x, 63, z);
                if (!level.getBlockState(pos).is(Blocks.BEDROCK)) {
                    level.setBlockAndUpdate(pos, Blocks.BEDROCK.defaultBlockState());
                }
                for (int y = 64; y <= 66; y++) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }

    public static boolean isDemorganTabHidden() {
        String mode = StaffCoreConfig.get().demorganTabMode;
        return mode == null || mode.equalsIgnoreCase("HIDE");
    }

    public static boolean shouldHideFromTabForViewer(ServerPlayer viewer, UUID targetUuid) {
        if (!isDemorganTabHidden() || viewer == null || targetUuid == null) {
            return false;
        }
        if (viewer.getUUID().equals(targetUuid)) {
            return false;
        }
        if (!isInDemorganSentence(targetUuid)) {
            return false;
        }
        // Regular players do not see Demorgan prisoners in TAB; ADMIN+ / OWNER / OP still see them.
        return !StaffPermissions.isAdminOrAbove(viewer);
    }

    public static void hidePrisonerInTab(MinecraftServer server, UUID prisonerUuid) {
        if (!isDemorganTabHidden() || server == null || prisonerUuid == null) {
            return;
        }
        ClientboundPlayerInfoRemovePacket removePacket = new ClientboundPlayerInfoRemovePacket(List.of(prisonerUuid));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.connection != null && shouldHideFromTabForViewer(viewer, prisonerUuid)) {
                viewer.connection.send(removePacket);
            }
        }
    }

    public static void restorePrisonerInTab(MinecraftServer server, ServerPlayer prisoner) {
        if (server == null || prisoner == null) {
            return;
        }
        ClientboundPlayerInfoUpdatePacket restorePacket =
                ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(prisoner));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.connection != null && !viewer.getUUID().equals(prisoner.getUUID())) {
                viewer.connection.send(restorePacket);
            }
        }
    }

    public static void syncHiddenPrisonersForJoiningViewer(MinecraftServer server, ServerPlayer viewer) {
        if (!isDemorganTabHidden() || server == null || viewer == null || viewer.connection == null) {
            return;
        }
        if (StaffPermissions.isAdminOrAbove(viewer)) {
            return;
        }
        List<UUID> hiddenIds = new ArrayList<>();
        for (UUID prisonerId : DEMORGAN.keySet()) {
            if (!prisonerId.equals(viewer.getUUID()) && isInDemorganSentence(prisonerId)) {
                hiddenIds.add(prisonerId);
            }
        }
        if (!hiddenIds.isEmpty()) {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(hiddenIds));
        }
    }

    public static boolean isInDemorganDimension(ServerPlayer player) {
        return player != null && DEMORGAN_DIMENSION.equals(StaffCompat.getServerLevel(player).dimension());
    }

    public static boolean isInDemorganSentence(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        DemorganRecord rec = DEMORGAN.get(uuid);
        return rec != null && System.currentTimeMillis() < rec.expiresAtEpochMs;
    }

    public static DemorganRecord getDemorganRecord(UUID uuid) {
        return uuid == null ? null : DEMORGAN.get(uuid);
    }

    public static Collection<DemorganRecord> getAllDemorganRecords() {
        return List.copyOf(DEMORGAN.values());
    }

    /**
     * Hard 200x200 boundary guard inside staffcore:demorgan for EVERY player (including OWNER & Hidden OP)
     * so extra chunks are never generated outside |x| <= 100, |z| <= 100.
     */
    public static boolean enforceDemorganBounds(ServerPlayer player) {
        if (player == null || !isInDemorganDimension(player)) {
            return false;
        }
        int limit = StaffCoreConfig.get().demorganBorderRadius;
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();

        boolean outX = Math.abs(x) > limit;
        boolean outZ = Math.abs(z) > limit;
        boolean fellIntoVoid = y < 1.0;

        if (!outX && !outZ && !fellIntoVoid) {
            return false;
        }

        double safeLimit = Math.max(2.0, limit - 1.5);
        double clampedX = fellIntoVoid ? DEMORGAN_SPAWN_X : Math.max(-safeLimit, Math.min(safeLimit, x));
        double clampedY = fellIntoVoid ? DEMORGAN_SPAWN_Y : y;
        double clampedZ = fellIntoVoid ? DEMORGAN_SPAWN_Z : Math.max(-safeLimit, Math.min(safeLimit, z));

        ServerLevel level = StaffCompat.getServerLevel(player);
        ensureSpawnPlatform(level);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.connection.teleport(clampedX, clampedY, clampedZ, player.getYRot(), player.getXRot());

        long now = System.currentTimeMillis();
        Long last = LAST_BORDER_WARN_MS.get(player.getUUID());
        if (last == null || now - last > 2_000L) {
            LAST_BORDER_WARN_MS.put(player.getUUID(), now);
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.border_clamp"), true);
        }
        return true;
    }

    public static boolean sendToDemorgan(
            CommandSourceStack actor,
            ServerPlayer target,
            int minutes,
            String reason
    ) {
        if (target == null || minutes <= 0) {
            return false;
        }
        MinecraftServer server = StaffCompat.getServer(target);
        ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
        if (demorganLevel == null) {
            if (actor != null) {
                actor.sendFailure(StaffStyle.errorKey(actor, "staffcore.demorgan.dim_missing"));
            }
            return false;
        }

        configureDemorganLevel(demorganLevel);

        UUID targetId = target.getUUID();
        String targetName = StaffCompat.getPlayerName(target);
        DemorganRecord existing = DEMORGAN.get(targetId);

        ReturnPoint returnPoint;
        if (existing != null && existing.returnPoint != null) {
            returnPoint = existing.returnPoint;
        } else {
            ServerLevel cur = StaffCompat.getServerLevel(target);
            if (DEMORGAN_DIMENSION.equals(cur.dimension())) {
                returnPoint = null;
            } else {
                returnPoint = new ReturnPoint(
                        StaffCompat.dimensionToString(cur.dimension()),
                        target.getX(), target.getY(), target.getZ(),
                        target.getYRot(), target.getXRot()
                );
            }
        }

        DemorganRecord rec = new DemorganRecord();
        rec.uuid = targetId.toString();
        rec.playerName = targetName;
        rec.expiresAtEpochMs = System.currentTimeMillis() + minutes * 60_000L;
        rec.reason = (reason == null || reason.isBlank()) ? "No reason specified" : reason.trim();
        rec.issuedBy = actor != null ? actor.getTextName() : "SERVER";
        rec.returnPoint = returnPoint;

        PENDING_RELEASES.remove(targetId);
        DEMORGAN.put(targetId, rec);
        saveDemorgan();

        target.closeContainer();
        StaffCompat.teleportPlayer(target, demorganLevel, DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z, 0.0f, 0.0f);
        target.setDeltaMovement(Vec3.ZERO);
        target.resetFallDistance();

        hidePrisonerInTab(server, targetId);

        target.sendSystemMessage(StaffStyle.errorKey(target, "staffcore.demorgan.sent_target", minutes, rec.reason));

        if (actor != null) {
            ServerPlayer actorPlayer = actor.getPlayer();
            if (actorPlayer != null) {
                StaffAuditManager.record(
                        actorPlayer,
                        AuditCategory.PUNISHMENT,
                        "Demorgan " + targetName + " for " + minutes + "m: " + rec.reason
                );
            }
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.demorgan.sent", targetName, minutes, rec.reason), true);
        }
        return true;
    }

    public static boolean releaseFromDemorgan(
            CommandSourceStack actor,
            MinecraftServer server,
            UUID targetId,
            String targetName,
            String reason
    ) {
        if (targetId == null) {
            return false;
        }
        DemorganRecord removed = DEMORGAN.remove(targetId);
        if (removed == null) {
            if (actor != null) {
                actor.sendFailure(StaffStyle.errorKey(actor, "staffcore.demorgan.not_in", targetName));
            }
            return false;
        }

        String finalReason = (reason == null || reason.isBlank()) ? "Released" : reason.trim();
        String resolvedName = removed.playerName != null ? removed.playerName : targetName;
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(targetId) : null;

        if (online != null) {
            teleportBackFromDemorgan(online, removed.returnPoint);
            restorePrisonerInTab(server, online);
            online.sendSystemMessage(StaffStyle.successKey(online, "staffcore.demorgan.released_target"));
        } else if (removed.returnPoint != null) {
            PENDING_RELEASES.put(targetId, removed.returnPoint);
        }
        saveDemorgan();

        if (actor != null) {
            ServerPlayer actorPlayer = actor.getPlayer();
            if (actorPlayer != null) {
                StaffAuditManager.record(
                        actorPlayer,
                        AuditCategory.PUNISHMENT,
                        "UnDemorgan " + resolvedName + ": " + finalReason
                );
            }
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.demorgan.released", resolvedName, finalReason), true);
        }
        return true;
    }

    public static boolean teleportToDemorgan(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = StaffCompat.getServer(player);
        ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
        if (demorganLevel == null) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.dim_missing"));
            return false;
        }
        configureDemorganLevel(demorganLevel);
        StaffCompat.teleportPlayer(player, demorganLevel, DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z, 0.0f, 0.0f);
        player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.tp_self"));
        return true;
    }

    private static void teleportBackFromDemorgan(ServerPlayer player, ReturnPoint point) {
        MinecraftServer server = StaffCompat.getServer(player);
        if (point != null && point.dimension != null) {
            ResourceKey<Level> dim = StaffCompat.parseDimension(point.dimension);
            ServerLevel level = server.getLevel(dim);
            if (level != null && !DEMORGAN_DIMENSION.equals(level.dimension())) {
                StaffCompat.teleportPlayer(player, level, point.x, point.y, point.z, point.yRot, point.xRot);
                player.resetFallDistance();
                return;
            }
        }
        StaffCompat.teleportToRespawnOrWorldSpawn(player);
    }

    // ==================== Pacifist (world/data/staffcore/pacifists.json) ====================

    public static boolean isPacifist(Player player) {
        return player != null && isPacifist(player.getUUID());
    }

    public static boolean isPacifist(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        PacifistRecord rec = PACIFIST.get(uuid);
        if (rec == null) {
            return false;
        }
        if (rec.expiresAtEpochMs > 0L && System.currentTimeMillis() >= rec.expiresAtEpochMs) {
            PACIFIST.remove(uuid);
            savePacifists();
            return false;
        }
        return true;
    }

    public static PacifistRecord getPacifistRecord(UUID uuid) {
        return uuid == null ? null : PACIFIST.get(uuid);
    }

    public static boolean applyPacifist(
            CommandSourceStack actor,
            MinecraftServer server,
            UUID targetId,
            String targetName,
            int minutes
    ) {
        if (targetId == null) {
            return false;
        }
        PacifistRecord rec = new PacifistRecord();
        rec.uuid = targetId.toString();
        rec.playerName = targetName;
        rec.expiresAtEpochMs = minutes > 0 ? System.currentTimeMillis() + minutes * 60_000L : 0L;
        rec.issuedBy = actor != null ? actor.getTextName() : "SERVER";
        PACIFIST.put(targetId, rec);
        savePacifists();

        String symbol = StaffCoreConfig.get().pacifistSymbol;
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(targetId) : null;
        if (online != null) {
            String durForTarget = minutes > 0
                    ? minutes + "m"
                    : StaffLang.tr(online, "staffcore.pacifist.permanent");
            online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.pacifist.applied_target", symbol, durForTarget));
        }

        if (actor != null) {
            String durForActor = minutes > 0
                    ? minutes + "m"
                    : StaffLang.tr(actor, "staffcore.pacifist.permanent");
            ServerPlayer actorPlayer = actor.getPlayer();
            if (actorPlayer != null) {
                StaffAuditManager.record(
                        actorPlayer,
                        AuditCategory.PUNISHMENT,
                        "Pacifist applied to " + targetName + " (" + (minutes > 0 ? minutes + "m" : "permanent") + ")"
                );
            }
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.pacifist.applied", targetName, symbol, durForActor), true);
        }
        return true;
    }

    public static boolean removePacifist(
            CommandSourceStack actor,
            MinecraftServer server,
            UUID targetId,
            String targetName
    ) {
        if (targetId == null) {
            return false;
        }
        PacifistRecord removed = PACIFIST.remove(targetId);
        if (removed == null) {
            if (actor != null) {
                actor.sendFailure(StaffStyle.errorKey(actor, "staffcore.pacifist.not_active", targetName));
            }
            return false;
        }
        savePacifists();
        DisguiseManager.despawnPacifistTagsForTarget(server, targetId);

        String resolvedName = removed.playerName != null ? removed.playerName : targetName;
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(targetId) : null;
        if (online != null) {
            online.sendSystemMessage(StaffStyle.successKey(online, "staffcore.pacifist.removed_target"));
        }

        if (actor != null) {
            ServerPlayer actorPlayer = actor.getPlayer();
            if (actorPlayer != null) {
                StaffAuditManager.record(actorPlayer, AuditCategory.PUNISHMENT, "Pacifist removed from " + resolvedName);
            }
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.pacifist.removed", resolvedName), true);
        }
        return true;
    }

    public static boolean isPvpBlockedByPacifist(ServerPlayer victim, DamageSource source) {
        if (victim == null || source == null) {
            return false;
        }
        ServerPlayer attacker = resolveAttackingPlayer(source);
        if (attacker == null || attacker.getUUID().equals(victim.getUUID())) {
            return false;
        }
        if (isPacifist(attacker) || isPacifist(victim)) {
            attacker.sendSystemMessage(StaffStyle.errorKey(attacker, "staffcore.pacifist.pvp_blocked"), true);
            return true;
        }
        return false;
    }

    private static ServerPlayer resolveAttackingPlayer(DamageSource source) {
        Entity entity = source.getEntity();
        if (entity instanceof ServerPlayer sp) {
            return sp;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof ServerPlayer sp) {
            return sp;
        }
        if (direct instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }
        return null;
    }

    public static boolean isHazardousPacifistItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item == Items.TNT
                || item == Items.TNT_MINECART
                || item == Items.END_CRYSTAL
                || item == Items.RESPAWN_ANCHOR
                || item == Items.FLINT_AND_STEEL
                || item == Items.FIRE_CHARGE
                || item == Items.LAVA_BUCKET;
    }

    public static boolean isHazardousPacifistBlock(BlockState state) {
        return state != null && (state.is(Blocks.TNT) || state.is(Blocks.RESPAWN_ANCHOR));
    }

    public static boolean shouldBlockPacifistHazard(ServerPlayer actor, Vec3 location) {
        if (actor == null || !isPacifist(actor)) {
            return false;
        }
        double radius = StaffCoreConfig.get().pacifistHazardRadius;
        if (isAnyOtherPlayerNearby(actor, location, radius)) {
            actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.pacifist.hazard_blocked"), true);
            return true;
        }
        return false;
    }

    private static boolean isAnyOtherPlayerNearby(ServerPlayer actor, Vec3 center, double radius) {
        ServerLevel level = StaffCompat.getServerLevel(actor);
        double maxDistSqr = radius * radius;
        for (ServerPlayer other : level.players()) {
            if (other.getUUID().equals(actor.getUUID()) || other.isSpectator()) {
                continue;
            }
            if (other.position().distanceToSqr(center) <= maxDistSqr) {
                return true;
            }
        }
        return false;
    }

    // ==================== Lifecycle & Tick ====================

    public static void onPlayerJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        MinecraftServer server = StaffCompat.getServer(player);

        // Hide currently jailed Demorgan prisoners from joining regular player's TAB
        syncHiddenPrisonersForJoiningViewer(server, player);

        ReturnPoint pending = PENDING_RELEASES.remove(uuid);
        if (pending != null) {
            saveDemorgan();
            teleportBackFromDemorgan(player, pending);
            restorePrisonerInTab(server, player);
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.released_target"));
            return;
        }

        DemorganRecord rec = DEMORGAN.get(uuid);
        if (rec != null) {
            if (System.currentTimeMillis() >= rec.expiresAtEpochMs) {
                DEMORGAN.remove(uuid);
                saveDemorgan();
                teleportBackFromDemorgan(player, rec.returnPoint);
                restorePrisonerInTab(server, player);
                player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.released_target"));
            } else {
                ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
                if (demorganLevel != null) {
                    configureDemorganLevel(demorganLevel);
                    if (!isInDemorganDimension(player)) {
                        StaffCompat.teleportPlayer(player, demorganLevel, DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z, 0.0f, 0.0f);
                    }
                }
                hidePrisonerInTab(server, uuid);
            }
        }
    }

    public static void onPlayerRespawn(ServerPlayer player) {
        if (player == null || !isInDemorganSentence(player.getUUID())) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(player);
        ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
        if (demorganLevel != null) {
            configureDemorganLevel(demorganLevel);
            StaffCompat.teleportPlayer(player, demorganLevel, DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z, 0.0f, 0.0f);
        }
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null) {
            return;
        }

        // 1. Enforce 200x200 boundary EVERY tick for EVERY player in staffcore:demorgan (including OWNER/OP).
        ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
        if (demorganLevel != null) {
            for (ServerPlayer player : new ArrayList<>(demorganLevel.players())) {
                enforceDemorganBounds(player);
            }
        }

        // 2. Sentence expiration & actionbar countdown every second (20 ticks).
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;

        long now = System.currentTimeMillis();
        boolean demorganDirty = false;
        boolean pacifistDirty = false;

        for (Map.Entry<UUID, DemorganRecord> entry : new ArrayList<>(DEMORGAN.entrySet())) {
            UUID uuid = entry.getKey();
            DemorganRecord rec = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);

            if (now >= rec.expiresAtEpochMs) {
                DEMORGAN.remove(uuid);
                demorganDirty = true;
                if (player != null) {
                    teleportBackFromDemorgan(player, rec.returnPoint);
                    restorePrisonerInTab(server, player);
                    player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.released_target"));
                } else if (rec.returnPoint != null) {
                    PENDING_RELEASES.put(uuid, rec.returnPoint);
                }
            } else if (player != null) {
                if (demorganLevel != null && !isInDemorganDimension(player)) {
                    configureDemorganLevel(demorganLevel);
                    StaffCompat.teleportPlayer(player, demorganLevel, DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z, 0.0f, 0.0f);
                }
                long remaining = rec.expiresAtEpochMs - now;
                player.sendSystemMessage(
                        StaffStyle.infoKey(player, "staffcore.demorgan.actionbar", StaffStyle.formatDuration(remaining), rec.reason),
                        true
                );
            }
        }

        for (Map.Entry<UUID, PacifistRecord> entry : new ArrayList<>(PACIFIST.entrySet())) {
            PacifistRecord rec = entry.getValue();
            if (rec.expiresAtEpochMs > 0L && now >= rec.expiresAtEpochMs) {
                UUID uuid = entry.getKey();
                PACIFIST.remove(uuid);
                pacifistDirty = true;
                DisguiseManager.despawnPacifistTagsForTarget(server, uuid);
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player != null) {
                    player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.pacifist.removed_target"));
                }
            }
        }

        if (demorganDirty) {
            saveDemorgan();
        }
        if (pacifistDirty) {
            savePacifists();
        }
    }
}
