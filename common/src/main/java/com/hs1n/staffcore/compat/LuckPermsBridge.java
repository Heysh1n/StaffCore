package com.hs1n.staffcore.compat;

import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * StaffCore-facing bridge for automatic bidirectional LuckPerms integration (zero compile-time dependency).
 * <p>
 * When LuckPerms is installed on the server, LuckPerms is the authoritative source of truth:
 * <ul>
 *     <li>Reads primary group and {@code staffcore.group.<media|moder|admin|owner>} /
 *         {@code staffcore.role.<...>} nodes on player join and on {@code UserDataRecalculateEvent}.</li>
 *     <li>Synchronizes {@code /setstaff} role assignments and removals back into LuckPerms nodes and
 *         parent groups so {@code /setstaff} and {@code /lp user <nick> parent set <group>} stay consistent.</li>
 * </ul>
 */
public final class LuckPermsBridge {
    public static final List<String> ORDERED_RANKS = List.of("media", "moder", "admin", "owner");

    private LuckPermsBridge() {
    }

    public static boolean isAvailable() {
        return PermissionService.isLuckPermsAvailable();
    }

    public static boolean isSyncEnabled() {
        return StaffCoreConfig.get().syncLuckPermsNodes && isAvailable();
    }

    public static StaffGroup resolveGroup(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        String rank = PermissionService.resolveRank(player, StaffCore.MOD_ID);
        return StaffGroup.fromString(rank);
    }

    public static StaffGroup resolveGroup(UUID playerId) {
        if (playerId == null) {
            return null;
        }
        String rank = PermissionService.resolveRank(playerId, StaffCore.MOD_ID);
        return StaffGroup.fromString(rank);
    }

    /**
     * Pure deterministic resolver used for unit testing LuckPerms primary group &
     * {@code staffcore.group.<media|moder|admin|owner>} / {@code staffcore.role.*} node precedence.
     */
    public static StaffGroup resolveGroupFromSignals(String primaryGroup, Predicate<String> hasPermissionNode) {
        String rank = PermissionService.resolveRankFromInputs(
                StaffCore.MOD_ID,
                ORDERED_RANKS,
                primaryGroup,
                hasPermissionNode
        );
        return StaffGroup.fromString(rank);
    }

    /**
     * Pushes a StaffCore role change back into LuckPerms (nodes + parent group when present).
     *
     * @return {@code true} if LuckPerms was active and accepted the synchronization task.
     */
    public static boolean syncGroupToLuckPerms(UUID playerId, StaffGroup newGroup) {
        if (playerId == null) {
            return false;
        }
        String rankName = newGroup != null ? newGroup.name().toLowerCase(Locale.ROOT) : null;
        if (StaffCoreConfig.get().syncLuckPermsNodes) {
            return PermissionService.syncExclusiveRole(playerId, StaffCore.MOD_ID, rankName);
        }
        PermissionService.trackPlayerRank(playerId, StaffCore.MOD_ID, rankName);
        return false;
    }
}
