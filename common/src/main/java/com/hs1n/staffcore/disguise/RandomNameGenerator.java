package com.hs1n.staffcore.disguise;

import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.security.SecureRandom;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class RandomNameGenerator {
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String[] PREFIXES = {
            "Riven", "Kael", "Soren", "Mira", "Talia", "Vexen", "Lukas", "Nora",
            "Dante", "Cora", "Arlo", "Elara", "Milo", "Zane", "Fynn", "Kira",
            "Rowan", "Lyra", "Toby", "Aiden", "Elena", "Jude", "Niko", "Iris",
            "Orin", "Sable", "Bram", "Vega", "Caleb", "Freya", "Theo", "Nova"
    };

    private static final String[] SUFFIXES = {
            "Craft", "Fox", "Wolf", "Sky", "Peak", "Byte", "Mint", "Ash",
            "Wave", "Rune", "Leaf", "Star", "Vibe", "Core", "Edge", "Dash"
    };

    private RandomNameGenerator() {
    }

    public static String generateUnique(MinecraftServer server, Collection<String> activeAliases) {
        Set<String> taken = new HashSet<>();
        if (server != null) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                taken.add(StaffCompat.getPlayerName(p).toLowerCase(Locale.ROOT));
            }
        }
        for (StaffProfile profile : StaffProfileManager.getAll()) {
            if (profile.realName != null) {
                taken.add(profile.realName.toLowerCase(Locale.ROOT));
            }
        }
        if (activeAliases != null) {
            for (String alias : activeAliases) {
                if (alias != null) {
                    taken.add(alias.toLowerCase(Locale.ROOT));
                }
            }
        }

        for (int attempt = 0; attempt < 64; attempt++) {
            String candidate = buildCandidate();
            if (candidate.length() >= 3 && candidate.length() <= 16
                    && !taken.contains(candidate.toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
        return "Player_" + (1000 + RANDOM.nextInt(9000));
    }

    private static String buildCandidate() {
        String base = PREFIXES[RANDOM.nextInt(PREFIXES.length)];
        int pattern = RANDOM.nextInt(3);
        String candidate = switch (pattern) {
            case 0 -> base + "_" + (10 + RANDOM.nextInt(90));
            case 1 -> base + SUFFIXES[RANDOM.nextInt(SUFFIXES.length)];
            default -> base + (100 + RANDOM.nextInt(900));
        };
        if (candidate.length() > 16) {
            candidate = candidate.substring(0, 16);
        }
        return candidate;
    }
}
