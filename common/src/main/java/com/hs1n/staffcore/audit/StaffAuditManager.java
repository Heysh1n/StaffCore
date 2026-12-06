package com.hs1n.staffcore.audit;

import com.hs1n.heynightlib.util.PathSecurity;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Nameable;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class StaffAuditManager {
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern PIN_SECRET_PATTERN = Pattern.compile(
            "(?i)(pinHash|pinSalt)\\s*[:=]\\s*[^\\s,;}\"']+|/([a-z0-9_]+:)?pin\\b[^\\r\\n]*"
    );

    private static final Set<String> PUNISHMENT_COMMANDS = Set.of(
            "ban", "ban-ip", "pardon", "pardon-ip", "kick",
            "tempban", "mute", "unmute", "warn", "jail", "unban",
            "demorgan", "undemorgan", "pacifist", "unpacifist", "freeze", "unfreeze"
    );

    private static final Set<String> TELEPORT_COMMANDS = Set.of(
            "tp", "teleport", "tphere", "tppos", "back", "warp", "spawn"
    );

    private static final Map<UUID, Deque<AuditEntry>> RING_BUFFERS = new ConcurrentHashMap<>();
    private static final Map<String, UUID> NAME_INDEX = new ConcurrentHashMap<>();

    private static final Object FILE_LOCK = new Object();
    private static volatile Path auditDir;
    private static LocalDate openDate;
    private static BufferedWriter openWriter;

    private StaffAuditManager() {
    }

    public static void init(MinecraftServer server) {
        synchronized (FILE_LOCK) {
            closeWriterLocked();
            RING_BUFFERS.clear();
            NAME_INDEX.clear();
            auditDir = server.getServerDirectory()
                    .resolve("logs")
                    .resolve("staff_audit")
                    .toAbsolutePath()
                    .normalize();
            try {
                Files.createDirectories(auditDir);
            } catch (IOException e) {
                StaffCore.LOGGER.error("Failed to create staff audit directory {}", auditDir, e);
            }
        }
    }

    public static void flushAndClose() {
        synchronized (FILE_LOCK) {
            closeWriterLocked();
            RING_BUFFERS.clear();
            NAME_INDEX.clear();
            auditDir = null;
        }
    }

    public static void record(ServerPlayer actor, AuditCategory category, String details) {
        if (actor == null || category == null) {
            return;
        }
        StaffProfile profile = StaffProfileManager.getActive(actor);
        String groupId = profile != null ? profile.group().name() : "OP";
        ServerLevel level = StaffCompat.getServerLevel(actor);
        AuditEntry entry = new AuditEntry(
                System.currentTimeMillis(),
                LocalTime.now().format(TIME_FMT),
                actor.getUUID(),
                StaffCompat.getPlayerName(actor),
                groupId,
                category,
                StaffCompat.dimensionToString(level.dimension()),
                actor.getBlockX(),
                actor.getBlockY(),
                actor.getBlockZ(),
                sanitize(details)
        );
        appendEntry(entry);
    }

    public static void recordForTarget(
            UUID actorUuid,
            String actorName,
            String groupId,
            AuditCategory category,
            String details
    ) {
        if (actorUuid == null || category == null) {
            return;
        }
        AuditEntry entry = new AuditEntry(
                System.currentTimeMillis(),
                LocalTime.now().format(TIME_FMT),
                actorUuid,
                actorName == null ? actorUuid.toString() : actorName,
                groupId == null ? "STAFF" : groupId,
                category,
                "server",
                0, 0, 0,
                sanitize(details)
        );
        appendEntry(entry);
    }

    public static void onCommandPerformed(ServerPlayer player, String rawCommand) {
        if (player == null || rawCommand == null || rawCommand.isBlank()) {
            return;
        }
        if (StaffProfileManager.getActive(player) == null) {
            return;
        }

        String trimmed = rawCommand.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return;
        }

        String root = extractRootCommand(trimmed);
        if ("pin".equals(root)) {
            return;
        }

        if (PUNISHMENT_COMMANDS.contains(root)) {
            record(player, AuditCategory.PUNISHMENT, "/" + trimmed);
            return;
        }

        if (TELEPORT_COMMANDS.contains(root)) {
            DutyManager.markCommandTeleport(player.getUUID());
            record(player, AuditCategory.TELEPORT, "/" + trimmed);
            return;
        }

        if (StaffCoreConfig.get().isCommandAudited(root)) {
            record(player, AuditCategory.COMMAND, "/" + trimmed);
        }
    }

    public static void onDimensionChanged(ServerPlayer player, ResourceKey<Level> from, ResourceKey<Level> to) {
        if (player == null || StaffProfileManager.getActive(player) == null) {
            return;
        }
        DutyManager.markCommandTeleport(player.getUUID());
        record(
                player,
                AuditCategory.TELEPORT,
                "Changed dimension " + StaffCompat.dimensionToString(from)
                        + " -> " + StaffCompat.dimensionToString(to)
        );
    }

    public static void onContainerOpened(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player == null || level == null || pos == null || PinGateManager.isFrozen(player)) {
            return;
        }
        if (StaffProfileManager.getActive(player) == null) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof BaseContainerBlockEntity || be instanceof EnderChestBlockEntity || be instanceof Container)) {
            return;
        }

        String blockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        String customLabel = "";
        if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
            customLabel = " '" + sanitize(nameable.getCustomName().getString()) + "'";
        }

        record(
                player,
                AuditCategory.CONTAINER,
                "Opened " + blockId + customLabel + " at (" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")"
        );
    }

    public static void onContainerClick(ServerPlayer player, ServerboundContainerClickPacket packet) {
        if (player == null || packet == null || PinGateManager.isFrozen(player)) {
            return;
        }
        if (StaffProfileManager.getActive(player) == null) {
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == null || menu == player.inventoryMenu) {
            return;
        }
        if (StaffCompat.getContainerClickId(packet) != menu.containerId) {
            return;
        }

        int slotIndex = StaffCompat.getContainerClickSlot(packet);
        ItemStack slotStack = (slotIndex >= 0 && slotIndex < menu.slots.size())
                ? menu.getSlot(slotIndex).getItem()
                : ItemStack.EMPTY;
        ItemStack carried = menu.getCarried();

        if (slotStack.isEmpty() && carried.isEmpty()) {
            return;
        }

        record(
                player,
                AuditCategory.CONTAINER,
                "Container click (" + menu.getClass().getSimpleName() + ") slot=" + slotIndex
                        + " slotItem=" + describeStack(slotStack)
                        + " cursor=" + describeStack(carried)
        );
    }

    public static List<AuditEntry> getRecentEntries(UUID uuid, int limit) {
        if (uuid == null || limit <= 0) {
            return List.of();
        }
        Deque<AuditEntry> deque = RING_BUFFERS.get(uuid);
        if (deque == null) {
            return List.of();
        }
        synchronized (deque) {
            if (deque.isEmpty()) {
                return List.of();
            }
            List<AuditEntry> all = new ArrayList<>(deque);
            int start = Math.max(0, all.size() - limit);
            return Collections.unmodifiableList(new ArrayList<>(all.subList(start, all.size())));
        }
    }

    public static int getBufferedCount(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        Deque<AuditEntry> deque = RING_BUFFERS.get(uuid);
        if (deque == null) {
            return 0;
        }
        synchronized (deque) {
            return deque.size();
        }
    }

    public static UUID findIndexedUuid(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return null;
        }
        return NAME_INDEX.get(playerName.trim().toLowerCase(Locale.ROOT));
    }

    public static String extractRootCommand(String commandWithoutSlash) {
        String trimmed = commandWithoutSlash == null ? "" : commandWithoutSlash.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        int spaceIdx = trimmed.indexOf(' ');
        String firstToken = spaceIdx >= 0 ? trimmed.substring(0, spaceIdx) : trimmed;
        int colonIdx = firstToken.indexOf(':');
        if (colonIdx >= 0 && colonIdx + 1 < firstToken.length()) {
            firstToken = firstToken.substring(colonIdx + 1);
        }
        return firstToken.toLowerCase(Locale.ROOT);
    }

    private static void appendEntry(AuditEntry entry) {
        int maxBuffer = Math.max(10, StaffCoreConfig.get().auditBufferSizePerStaff);
        Deque<AuditEntry> deque = RING_BUFFERS.computeIfAbsent(entry.actorUuid(), k -> new ArrayDeque<>(maxBuffer + 1));
        synchronized (deque) {
            deque.addLast(entry);
            while (deque.size() > maxBuffer) {
                deque.removeFirst();
            }
        }
        if (entry.actorName() != null && !entry.actorName().isBlank()) {
            NAME_INDEX.put(entry.actorName().toLowerCase(Locale.ROOT), entry.actorUuid());
        }

        writeToDailyLog(entry);
    }

    private static void writeToDailyLog(AuditEntry entry) {
        synchronized (FILE_LOCK) {
            Path dir = auditDir;
            if (dir == null) {
                return;
            }
            try {
                LocalDate today = LocalDate.now();
                if (openWriter == null || !today.equals(openDate)) {
                    closeWriterLocked();
                    Files.createDirectories(dir);
                    Path logFile = PathSecurity.resolveSafeChild(dir, DATE_FMT.format(today), ".log");
                    openWriter = Files.newBufferedWriter(
                            logFile,
                            StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND
                    );
                    openDate = today;
                }
                openWriter.write(entry.toLogLine());
                openWriter.newLine();
                openWriter.flush();
            } catch (IOException | SecurityException e) {
                StaffCore.LOGGER.error("Failed to write staff audit log entry", e);
                closeWriterLocked();
            }
        }
    }

    private static void closeWriterLocked() {
        if (openWriter != null) {
            try {
                openWriter.flush();
                openWriter.close();
            } catch (IOException ignored) {
            }
            openWriter = null;
            openDate = null;
        }
    }

    private static String describeStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "empty";
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + stack.getCount();
    }

    private static String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        String singleLine = raw.replace('\n', ' ').replace('\r', ' ').trim();
        return PIN_SECRET_PATTERN.matcher(singleLine).replaceAll("[REDACTED]");
    }
}
