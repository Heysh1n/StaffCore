package com.hs1n.staffcore.punish;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.hs1n.heynightlib.util.PathSecurity;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;

public final class PunishmentManager {
    public static final ResourceKey<Level> DEMORGAN_DIMENSION = StaffCompat.dimensionKey("staffcore", "demorgan");
    public static final double DEMORGAN_SPAWN_X = 0.5;
    public static final double DEMORGAN_SPAWN_Y = 64.0;
    public static final double DEMORGAN_SPAWN_Z = 0.5;
    public static final double DEMORGAN_VOID_RESCUE_Y = -100.0;
    private static final int DEMORGAN_PLATFORM_RADIUS = 4;
    private static final int DEMORGAN_BEDROCK_Y = 63;
    private static final long OWNER_MOB_SPAWN_BYPASS_WINDOW_MS = 500L;
    private static final List<int[]> PLATFORM_SCAN_OFFSETS = buildRadialOffsets(DEMORGAN_PLATFORM_RADIUS);

    private static final Set<String> DEMORGAN_TELEPORT_COMMANDS = Set.of(
            "tp", "teleport", "tpa", "tpahere", "tpaccept", "tpyes", "tppos",
            "home", "homes", "sethome", "spawn", "warp", "warps", "back",
            "rtp", "wild", "mvtp", "execute", "spreadplayers"
    );

    private static final Set<String> DEMORGAN_ALLOWED_COMMANDS = Set.of(
            "aa", "adminchat", "chat", "pin"
    );

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Type PACIFIST_MAP_TYPE = new TypeToken<Map<String, PacifistRecord>>() {}.getType();

    private static final Map<UUID, DemorganRecord> DEMORGAN = new ConcurrentHashMap<>();
    private static final Map<UUID, ReturnPoint> PENDING_RELEASES = new ConcurrentHashMap<>();
    private static final Map<UUID, ReturnPoint> ADMIN_TP_RETURN_POINTS = new ConcurrentHashMap<>();
    private static final Map<UUID, PacifistRecord> PACIFIST = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_BORDER_WARN_MS = new ConcurrentHashMap<>();
    private static volatile long lastOwnerMobSpawnBypassMs;

    private static volatile Path storageDir;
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
                .resolve("staffcore")
                .toAbsolutePath()
                .normalize();
        storageDir = dataDir;
        demorganStoragePath = PathSecurity.resolveSafeChild(dataDir, "demorgan", ".json");
        pacifistsStoragePath = PathSecurity.resolveSafeChild(dataDir, "pacifists", ".json");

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
        Path base = storageDir;
        if (base == null || target == null) {
            return;
        }
        try {
            Path safeTarget = PathSecurity.assertWithinDirectory(base, target);
            Path parent = safeTarget.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = PathSecurity.resolveSafeSiblingTemp(base, safeTarget);
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(value, type, writer);
            }
            try {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, safeTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | SecurityException e) {
            StaffCore.LOGGER.error("Failed to save JSON to {}", target, e);
        }
    }

    public static synchronized void clear() {
        DEMORGAN.clear();
        PENDING_RELEASES.clear();
        ADMIN_TP_RETURN_POINTS.clear();
        PACIFIST.clear();
        LAST_BORDER_WARN_MS.clear();
        lastOwnerMobSpawnBypassMs = 0L;
        storageDir = null;
        demorganStoragePath = null;
        pacifistsStoragePath = null;
    }

    public static void onPlayerQuit(ServerPlayer player) {
        if (player != null) {
            ADMIN_TP_RETURN_POINTS.remove(player.getUUID());
            LAST_BORDER_WARN_MS.remove(player.getUUID());
        }
    }

    private static List<int[]> buildRadialOffsets(int radius) {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                offsets.add(new int[]{dx, dz});
            }
        }
        offsets.sort(Comparator.comparingInt((int[] p) -> p[0] * p[0] + p[1] * p[1])
                .thenComparingInt(p -> Math.abs(p[0]) + Math.abs(p[1]))
                .thenComparingInt(p -> p[0])
                .thenComparingInt(p -> p[1]));
        return List.copyOf(offsets);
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
     * Only clears initial air headroom when creating a brand-new bedrock tile so
     * subsequent scans respect placed structures and use {@link #findSafePlatformSpot(ServerLevel)}.
     */
    private static void ensureSpawnPlatform(ServerLevel level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -DEMORGAN_PLATFORM_RADIUS; x <= DEMORGAN_PLATFORM_RADIUS; x++) {
            for (int z = -DEMORGAN_PLATFORM_RADIUS; z <= DEMORGAN_PLATFORM_RADIUS; z++) {
                pos.set(x, DEMORGAN_BEDROCK_Y, z);
                if (!level.getBlockState(pos).is(Blocks.BEDROCK)) {
                    level.setBlockAndUpdate(pos, Blocks.BEDROCK.defaultBlockState());
                    for (int y = DEMORGAN_BEDROCK_Y + 1; y <= DEMORGAN_BEDROCK_Y + 3; y++) {
                        pos.set(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        }
                    }
                }
            }
        }
    }

    /**
     * Pure column scanner for safe bedrock landing: inspects the top-most non-air block first;
     * if it is not {@link Blocks#BEDROCK} (e.g. blocks or fluids stacked above), scans downward
     * for an open {@link Blocks#BEDROCK} surface with 2 clear air blocks (and no fluid) directly above it.
     *
     * @return safe bedrock Y coordinate, or {@code -1} if this column has no open bedrock landing.
     */
    public static int findSafeBedrockSurfaceY(int topY, int minY, IntFunction<BlockState> stateAtY) {
        if (stateAtY == null || topY < minY) {
            return -1;
        }
        int highestOccupied = -1;
        for (int y = topY; y >= minY; y--) {
            BlockState state = stateAtY.apply(y);
            if (isOccupiedOrFluid(state)) {
                highestOccupied = y;
                break;
            }
        }
        if (highestOccupied < minY) {
            return -1;
        }
        BlockState topState = stateAtY.apply(highestOccupied);
        if (topState != null && topState.is(Blocks.BEDROCK)
                && isClearAir(stateAtY.apply(highestOccupied + 1))
                && isClearAir(stateAtY.apply(highestOccupied + 2))) {
            return highestOccupied;
        }
        // Top of column is obstructed (blocks/fluids) -> scan down for an open bedrock pocket.
        for (int y = highestOccupied - 1; y >= minY; y--) {
            BlockState state = stateAtY.apply(y);
            if (state != null && state.is(Blocks.BEDROCK)
                    && isClearAir(stateAtY.apply(y + 1))
                    && isClearAir(stateAtY.apply(y + 2))) {
                return y;
            }
        }
        return -1;
    }

    private static boolean isClearAir(BlockState state) {
        return state == null || (state.isAir() && state.getFluidState().isEmpty());
    }

    private static boolean isOccupiedOrFluid(BlockState state) {
        return state != null && (!state.isAir() || !state.getFluidState().isEmpty());
    }

    /**
     * Finds a safe landing position on the Demorgan bedrock platform by scanning radially from (0, 0).
     * Prefers columns whose topmost non-air block is open {@link Blocks#BEDROCK} with 2 clear air blocks above;
     * if all columns have overhead blocks/fluids, falls back to any open bedrock pocket, and if the entire
     * platform is buried, clears a safe 1x2 shaft at (0, 64..65, 0) above bedrock.
     */
    public static Vec3 findSafePlatformSpot(ServerLevel level) {
        if (level == null) {
            return new Vec3(DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z);
        }
        level.getChunk(0, 0);
        ensureSpawnPlatform(level);
        int topY = Math.min(StaffCompat.getMaxBuildY(level) - 3, 160);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        // Pass 1: prefer open-sky bedrock columns (top non-air block is BEDROCK with 2 air blocks above).
        for (int[] offset : PLATFORM_SCAN_OFFSETS) {
            int cx = offset[0];
            int cz = offset[1];
            int highestOccupied = -1;
            for (int y = topY; y >= DEMORGAN_BEDROCK_Y; y--) {
                cursor.set(cx, y, cz);
                if (isOccupiedOrFluid(level.getBlockState(cursor))) {
                    highestOccupied = y;
                    break;
                }
            }
            if (highestOccupied >= DEMORGAN_BEDROCK_Y) {
                cursor.set(cx, highestOccupied, cz);
                if (level.getBlockState(cursor).is(Blocks.BEDROCK)
                        && isClearAir(level.getBlockState(cursor.set(cx, highestOccupied + 1, cz)))
                        && isClearAir(level.getBlockState(cursor.set(cx, highestOccupied + 2, cz)))) {
                    return new Vec3(cx + 0.5, highestOccupied + 1.0, cz + 0.5);
                }
            }
        }

        // Pass 2: top blocks obstructed -> scan downward & sideways across platform for open bedrock with 2 air blocks.
        for (int[] offset : PLATFORM_SCAN_OFFSETS) {
            int cx = offset[0];
            int cz = offset[1];
            int safeY = findSafeBedrockSurfaceY(topY, DEMORGAN_BEDROCK_Y, y -> level.getBlockState(cursor.set(cx, y, cz)));
            if (safeY >= DEMORGAN_BEDROCK_Y) {
                return new Vec3(cx + 0.5, safeY + 1.0, cz + 0.5);
            }
        }

        // Emergency fallback: guarantee open 1x2 headroom at center above bedrock.
        level.setBlockAndUpdate(new BlockPos(0, DEMORGAN_BEDROCK_Y, 0), Blocks.BEDROCK.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(0, DEMORGAN_BEDROCK_Y + 1, 0), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(0, DEMORGAN_BEDROCK_Y + 2, 0), Blocks.AIR.defaultBlockState());
        return new Vec3(DEMORGAN_SPAWN_X, DEMORGAN_SPAWN_Y, DEMORGAN_SPAWN_Z);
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

    public static boolean isDemorganLevel(Level level) {
        return level != null && DEMORGAN_DIMENSION.equals(level.dimension());
    }

    public static boolean isInDemorganDimension(ServerPlayer player) {
        return player != null && DEMORGAN_DIMENSION.equals(StaffCompat.getServerLevel(player).dimension());
    }

    public static boolean isExplosionDamageInDemorgan(Entity entity, DamageSource source) {
        if (entity == null || source == null) {
            return false;
        }
        return isDemorganLevel(entity.level()) && source.is(DamageTypeTags.IS_EXPLOSION);
    }

    public static boolean isForbiddenDemorganItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (stack.is(ItemTags.BOATS) || stack.is(ItemTags.CHEST_BOATS)
                || item instanceof BoatItem
                || item instanceof MinecartItem
                || item instanceof MobBucketItem
                || item instanceof SolidBucketItem
                || item instanceof SpawnEggItem
                || item instanceof DispensibleContainerItem
                || (item instanceof BucketItem && item != Items.BUCKET)) {
            return true;
        }
        return item == Items.END_CRYSTAL
                || item == Items.RESPAWN_ANCHOR
                || item == Items.TNT
                || item == Items.TNT_MINECART
                || item == Items.MINECART
                || item == Items.CHEST_MINECART
                || item == Items.FURNACE_MINECART
                || item == Items.HOPPER_MINECART
                || item == Items.COMMAND_BLOCK_MINECART
                || item == Items.FLINT_AND_STEEL
                || item == Items.FIRE_CHARGE
                || item == Items.LAVA_BUCKET
                || item == Items.WATER_BUCKET
                || item == Items.POWDER_SNOW_BUCKET
                || item == Items.AXOLOTL_BUCKET
                || item == Items.COD_BUCKET
                || item == Items.SALMON_BUCKET
                || item == Items.TROPICAL_FISH_BUCKET
                || item == Items.PUFFERFISH_BUCKET
                || item == Items.TADPOLE_BUCKET
                || item == Items.ENDER_PEARL
                || item == Items.CHORUS_FRUIT
                || item == Items.SPLASH_POTION
                || item == Items.LINGERING_POTION
                || item == Items.BOW
                || item == Items.CROSSBOW
                || item == Items.TRIDENT;
    }

    public static boolean isDemorganBypassActor(ServerPlayer player) {
        return player != null
                && (StaffPermissions.isOwnerOrOp(player) || StaffPermissions.canBypassDemorganRestrictions(player));
    }

    public static void markOwnerDemorganSpawnBypass() {
        lastOwnerMobSpawnBypassMs = System.currentTimeMillis();
    }

    public static boolean shouldBlockDemorganEntityAdd(Entity entity, Level level) {
        if (entity == null || !isDemorganLevel(level)) {
            return false;
        }
        if (entity instanceof Mob || entity instanceof EndCrystal) {
            return (System.currentTimeMillis() - lastOwnerMobSpawnBypassMs) > OWNER_MOB_SPAWN_BYPASS_WINDOW_MS;
        }
        return false;
    }

    public static boolean isDemorganTeleportCommand(String rawCommand) {
        String root = StaffAuditManager.extractRootCommand(rawCommand);
        return !root.isEmpty() && DEMORGAN_TELEPORT_COMMANDS.contains(root.toLowerCase(Locale.ROOT));
    }

    public static boolean shouldBlockDemorganCommand(ServerPlayer player, String rawCommand) {
        if (player == null) {
            return false;
        }
        boolean inSentence = isInDemorganSentence(player.getUUID());
        boolean inDimension = isInDemorganDimension(player);
        if (!inSentence && !inDimension) {
            return false;
        }
        if (StaffPermissions.isOwnerOrOp(player) || StaffPermissions.canBypassDemorganRestrictions(player)) {
            return false;
        }
        String root = StaffAuditManager.extractRootCommand(rawCommand);
        if (DEMORGAN_TELEPORT_COMMANDS.contains(root)) {
            return true;
        }
        return inSentence && !DEMORGAN_ALLOWED_COMMANDS.contains(root);
    }

    public static boolean shouldBlockDemorganItem(ServerPlayer player, ItemStack stack) {
        if (player == null || (!isInDemorganDimension(player) && !isInDemorganSentence(player.getUUID()))) {
            return false;
        }
        if (isDemorganBypassActor(player)) {
            if (stack != null && !stack.isEmpty()) {
                Item item = stack.getItem();
                if (item instanceof SpawnEggItem || item instanceof MobBucketItem || item == Items.END_CRYSTAL) {
                    markOwnerDemorganSpawnBypass();
                }
            }
            return false;
        }
        if (isForbiddenDemorganItem(stack)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.item_blocked"), true);
            return true;
        }
        return false;
    }

    public static boolean shouldBlockDemorganBlockPlace(ServerPlayer player, BlockState state) {
        if (player == null || state == null || !isInDemorganDimension(player)) {
            return false;
        }
        if (isDemorganBypassActor(player)) {
            return false;
        }
        if (state.is(Blocks.TNT)
                || state.is(Blocks.RESPAWN_ANCHOR)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.WATER)
                || state.is(Blocks.LAVA)
                || !state.getFluidState().isEmpty()) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.item_blocked"), true);
            return true;
        }
        return false;
    }

    public static boolean shouldBlockDemorganBlockInteract(ServerPlayer player, BlockState targetState, ItemStack held) {
        if (player == null || (!isInDemorganDimension(player) && !isInDemorganSentence(player.getUUID()))) {
            return false;
        }
        if (shouldBlockDemorganItem(player, held)) {
            return true;
        }
        if (isDemorganBypassActor(player)) {
            return false;
        }
        if (targetState != null && targetState.is(Blocks.RESPAWN_ANCHOR)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.item_blocked"), true);
            return true;
        }
        if (held != null && held.is(Items.END_CRYSTAL)
                && targetState != null && (targetState.is(Blocks.OBSIDIAN) || targetState.is(Blocks.BEDROCK))) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.item_blocked"), true);
            return true;
        }
        return false;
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
     * so extra chunks are never generated outside |x| <= 100, |z| <= 100, plus void rescue at Y < -100.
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
        boolean fellIntoVoid = y < DEMORGAN_VOID_RESCUE_Y;

        if (!outX && !outZ && !fellIntoVoid) {
            return false;
        }

        ServerLevel level = StaffCompat.getServerLevel(player);
        double targetX;
        double targetY;
        double targetZ;
        if (fellIntoVoid) {
            if (player.isPassenger()) {
                player.stopRiding();
            }
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
            Vec3 safeSpot = findSafePlatformSpot(level);
            targetX = safeSpot.x;
            targetY = safeSpot.y;
            targetZ = safeSpot.z;
        } else {
            double safeLimit = Math.max(2.0, limit - 1.5);
            targetX = Math.max(-safeLimit, Math.min(safeLimit, x));
            targetY = y;
            targetZ = Math.max(-safeLimit, Math.min(safeLimit, z));
        }

        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.connection.teleport(targetX, targetY, targetZ, player.getYRot(), player.getXRot());

        long now = System.currentTimeMillis();
        Long last = LAST_BORDER_WARN_MS.get(player.getUUID());
        if (last == null || now - last > 2_000L) {
            LAST_BORDER_WARN_MS.put(player.getUUID(), now);
            String msgKey = fellIntoVoid ? "staffcore.demorgan.void_rescue" : "staffcore.demorgan.border_clamp";
            player.sendSystemMessage(StaffStyle.errorKey(player, msgKey), true);
        }
        return true;
    }

    /**
     * Guaranteed cross-dimension teleport into {@code staffcore:demorgan} directly onto the top
     * open bedrock surface with 2 clear air blocks above it — safely handles sleeping, riding,
     * elytra gliding, creative/survival flight, and unloaded spawn chunks.
     */
    private static void teleportSafelyToDemorganPlatform(ServerPlayer player, ServerLevel demorganLevel, boolean disableSurvivalFlight) {
        if (player == null || demorganLevel == null) {
            return;
        }
        demorganLevel.getChunk(0, 0);
        configureDemorganLevel(demorganLevel);
        Vec3 safeSpot = findSafePlatformSpot(demorganLevel);

        player.closeContainer();
        if (player.isSleeping()) {
            player.stopSleepInBed(true, true);
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        if (player.isFallFlying()) {
            player.stopFallFlying();
        }
        if (disableSurvivalFlight && player.getAbilities().flying && !player.isCreative() && !player.isSpectator()) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();

        StaffCompat.teleportPlayer(player, demorganLevel, safeSpot.x, safeSpot.y, safeSpot.z, 0.0f, 0.0f);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (player.connection != null && player.distanceToSqr(safeSpot) > 1.0) {
            player.connection.teleport(safeSpot.x, safeSpot.y, safeSpot.z, 0.0f, 0.0f);
        }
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

        teleportSafelyToDemorganPlatform(target, demorganLevel, true);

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

    public static void saveAdminTpOrigin(UUID uuid, ReturnPoint origin) {
        if (uuid != null && origin != null) {
            ADMIN_TP_RETURN_POINTS.put(uuid, origin);
        }
    }

    public static ReturnPoint consumeAdminTpOrigin(UUID uuid) {
        return uuid == null ? null : ADMIN_TP_RETURN_POINTS.remove(uuid);
    }

    public static boolean hasAdminTpOrigin(UUID uuid) {
        return uuid != null && ADMIN_TP_RETURN_POINTS.containsKey(uuid);
    }

    public static boolean teleportToDemorgan(ServerPlayer player) {
        return teleportToDemorganOrBack(player);
    }

    public static boolean teleportToDemorganOrBack(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (isInDemorganDimension(player) && !isInDemorganSentence(uuid) && hasAdminTpOrigin(uuid)) {
            return returnFromDemorganTp(player);
        }
        MinecraftServer server = StaffCompat.getServer(player);
        ServerLevel demorganLevel = server.getLevel(DEMORGAN_DIMENSION);
        if (demorganLevel == null) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.dim_missing"));
            return false;
        }
        ServerLevel currentLevel = StaffCompat.getServerLevel(player);
        if (!DEMORGAN_DIMENSION.equals(currentLevel.dimension())) {
            saveAdminTpOrigin(uuid, new ReturnPoint(
                    StaffCompat.dimensionToString(currentLevel.dimension()),
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    player.getYRot(),
                    player.getXRot()
            ));
        }
        teleportSafelyToDemorganPlatform(player, demorganLevel, false);
        player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.tp_self"));
        return true;
    }

    public static boolean returnFromDemorganTp(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (isInDemorganSentence(uuid)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.command_blocked"));
            return false;
        }
        ReturnPoint saved = consumeAdminTpOrigin(uuid);
        if (saved != null) {
            teleportBackFromDemorgan(player, saved);
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.tp_back"));
            return true;
        }
        if (isInDemorganDimension(player)) {
            StaffCompat.teleportToRespawnOrWorldSpawn(player);
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.demorgan.tp_back"));
            return true;
        }
        player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.no_return_point"));
        return false;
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

    public static boolean isPacifistMeleeWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return stack.is(ItemTags.SWORDS)
                || stack.is(ItemTags.AXES)
                || item instanceof AxeItem
                || item instanceof MaceItem
                || item instanceof TridentItem
                || item == Items.MACE
                || item == Items.TRIDENT;
    }

    public static boolean isPacifistRangedWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item == Items.BOW
                || item == Items.CROSSBOW
                || item == Items.TRIDENT
                || item == Items.SNOWBALL
                || item == Items.EGG
                || item == Items.SPLASH_POTION
                || item == Items.LINGERING_POTION
                || item instanceof BowItem
                || item instanceof CrossbowItem
                || item instanceof TridentItem;
    }

    public static boolean shouldBlockPacifistMeleeAttack(ServerPlayer attacker, ServerPlayer victim) {
        if (attacker == null || victim == null || attacker.getUUID().equals(victim.getUUID())) {
            return false;
        }
        if (isPacifist(attacker) || isPacifist(victim)) {
            attacker.sendSystemMessage(StaffStyle.errorKey(attacker, "staffcore.pacifist.pvp_blocked"), true);
            return true;
        }
        return false;
    }

    /**
     * Blocks Pacifist ranged/throwable weapon usage when aimed at or used near another player
     * (and prevents targeting a Pacifist player with ranged weapons).
     */
    public static boolean shouldBlockPacifistRangedUse(ServerPlayer actor, ItemStack held) {
        if (actor == null || !isPacifistRangedWeapon(held)) {
            return false;
        }
        boolean actorPacifist = isPacifist(actor);
        Item item = held.getItem();
        boolean isAreaPotion = item == Items.SPLASH_POTION || item == Items.LINGERING_POTION;

        if (isAreaPotion) {
            double radius = StaffCoreConfig.get().pacifistHazardRadius;
            if (actorPacifist && isAnyOtherPlayerNearby(actor, actor.position(), radius)) {
                actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.pacifist.pvp_blocked"), true);
                return true;
            }
            if (!actorPacifist && isAnyPacifistNearby(actor, actor.position(), radius)) {
                actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.pacifist.pvp_blocked"), true);
                return true;
            }
        }

        ServerPlayer aimed = findAimedPlayer(actor, 48.0);
        if (aimed != null && (actorPacifist || isPacifist(aimed))) {
            actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.pacifist.pvp_blocked"), true);
            return true;
        }
        return false;
    }

    /**
     * Intercepts projectile impacts (arrows, tridents, snowballs, eggs, splash/lingering potions)
     * BEFORE damage or knockback is applied when either shooter or target is a Pacifist.
     */
    public static boolean shouldBlockPacifistProjectileHit(Projectile projectile, HitResult hitResult) {
        if (projectile == null || hitResult == null) {
            return false;
        }
        Entity owner = projectile.getOwner();
        if (!(owner instanceof ServerPlayer attacker)) {
            return false;
        }
        boolean attackerPacifist = isPacifist(attacker);

        if (hitResult instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof ServerPlayer victim) {
            if (!attacker.getUUID().equals(victim.getUUID()) && (attackerPacifist || isPacifist(victim))) {
                attacker.sendSystemMessage(StaffStyle.errorKey(attacker, "staffcore.pacifist.pvp_blocked"), true);
                return true;
            }
        }

        if (projectile instanceof ItemSupplier thrown) {
            ItemStack item = thrown.getItem();
            if (item.is(Items.SPLASH_POTION) || item.is(Items.LINGERING_POTION)) {
                Vec3 impact = hitResult.getLocation();
                double splashGuardRadius = 5.0;
                if (attackerPacifist && isAnyOtherPlayerNearby(attacker, impact, splashGuardRadius)) {
                    attacker.sendSystemMessage(StaffStyle.errorKey(attacker, "staffcore.pacifist.pvp_blocked"), true);
                    return true;
                }
                if (!attackerPacifist && isAnyPacifistNearby(attacker, impact, splashGuardRadius)) {
                    attacker.sendSystemMessage(StaffStyle.errorKey(attacker, "staffcore.pacifist.pvp_blocked"), true);
                    return true;
                }
            }
        }
        return false;
    }

    private static ServerPlayer findAimedPlayer(ServerPlayer actor, double maxDistance) {
        ServerLevel level = StaffCompat.getServerLevel(actor);
        Vec3 eye = actor.getEyePosition();
        Vec3 look = actor.getLookAngle().normalize();
        double maxDistSqr = maxDistance * maxDistance;
        ServerPlayer closest = null;
        double closestDistSqr = maxDistSqr;

        for (ServerPlayer other : level.players()) {
            if (other.getUUID().equals(actor.getUUID()) || other.isSpectator()) {
                continue;
            }
            Vec3 targetCenter = other.getBoundingBox().getCenter();
            Vec3 toTarget = targetCenter.subtract(eye);
            double distSqr = toTarget.lengthSqr();
            if (distSqr > closestDistSqr || distSqr < 1.0e-4) {
                continue;
            }
            double proj = toTarget.dot(look);
            if (proj <= 0.0) {
                continue;
            }
            // Perpendicular distance from look ray to target center
            double perpSqr = distSqr - proj * proj;
            if (perpSqr <= 1.6 * 1.6) {
                closest = other;
                closestDistSqr = distSqr;
            }
        }
        return closest;
    }

    private static boolean isAnyPacifistNearby(ServerPlayer actor, Vec3 center, double radius) {
        ServerLevel level = StaffCompat.getServerLevel(actor);
        double maxDistSqr = radius * radius;
        for (ServerPlayer other : level.players()) {
            if (other.getUUID().equals(actor.getUUID()) || other.isSpectator()) {
                continue;
            }
            if (isPacifist(other) && other.position().distanceToSqr(center) <= maxDistSqr) {
                return true;
            }
        }
        return false;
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
                    if (!isInDemorganDimension(player)) {
                        teleportSafelyToDemorganPlatform(player, demorganLevel, true);
                    } else {
                        configureDemorganLevel(demorganLevel);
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
            teleportSafelyToDemorganPlatform(player, demorganLevel, true);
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
                    teleportSafelyToDemorganPlatform(player, demorganLevel, true);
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
