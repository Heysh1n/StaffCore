package com.hs1n.staffcore.staff;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class StaffChatManager {
    private static final Set<UUID> ADMIN_CHAT_MODE = ConcurrentHashMap.newKeySet();

    private StaffChatManager() {
    }

    public static boolean isAdminChatMode(ServerPlayer player) {
        return player != null && ADMIN_CHAT_MODE.contains(player.getUUID());
    }

    public static boolean isAdminChatMode(UUID uuid) {
        return uuid != null && ADMIN_CHAT_MODE.contains(uuid);
    }

    public static boolean setAdminChatMode(ServerPlayer player, boolean enabled) {
        if (player == null) {
            return false;
        }
        if (enabled) {
            ADMIN_CHAT_MODE.add(player.getUUID());
        } else {
            ADMIN_CHAT_MODE.remove(player.getUUID());
        }
        return enabled;
    }

    public static boolean toggleAdminChatMode(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (ADMIN_CHAT_MODE.remove(uuid)) {
            return false;
        }
        ADMIN_CHAT_MODE.add(uuid);
        return true;
    }

    public static void clear(UUID uuid) {
        if (uuid != null) {
            ADMIN_CHAT_MODE.remove(uuid);
        }
    }

    public static void onPlayerQuit(ServerPlayer player) {
        if (player != null) {
            ADMIN_CHAT_MODE.remove(player.getUUID());
        }
    }

    public static void clearAll() {
        ADMIN_CHAT_MODE.clear();
    }

    public static boolean sendFromSource(CommandSourceStack source, String message) {
        if (source == null) {
            return false;
        }
        if (message == null || message.isBlank()) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.empty_message"));
            return false;
        }
        ServerPlayer sender = source.getPlayer();
        if (sender != null && PinGateManager.isFrozen(sender)) {
            PinGateManager.remindFrozen(sender);
            return false;
        }
        dispatch(source.getServer(), sender, message.trim());
        return true;
    }

    public static void sendFromPlayer(ServerPlayer sender, String message) {
        if (sender == null || message == null || message.isBlank()) {
            return;
        }
        dispatch(StaffCompat.getServer(sender), sender, message.trim());
    }

    private static void dispatch(MinecraftServer server, ServerPlayer sender, String trimmed) {
        if (server == null) {
            return;
        }
        StaffGroup group = null;
        String senderName = "CONSOLE";
        if (sender != null) {
            senderName = StaffCompat.getPlayerName(sender);
            StaffProfile profile = StaffProfileManager.getActive(sender);
            if (profile != null) {
                group = profile.group();
            } else if (StaffPermissions.isOwnerOrOp(sender)) {
                group = StaffGroup.OWNER;
            }
        } else {
            group = StaffGroup.OWNER;
        }

        Component formatted = StaffStyle.staffChatMessage(group, senderName, trimmed);
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (StaffPermissions.canUseStaffChat(online)) {
                online.sendSystemMessage(formatted);
            }
        }
        server.sendSystemMessage(formatted);

        if (sender != null && StaffProfileManager.getActive(sender) != null) {
            StaffAuditManager.record(sender, AuditCategory.STAFF_CHAT, trimmed);
        }
    }
}
