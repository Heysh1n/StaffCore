package com.hs1n.staffcore.config;

import java.util.Locale;

public enum StaffGroup {
    MODER(1),
    ADMIN(2),
    OWNER(3);

    private final int rank;

    StaffGroup(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean isHigherThan(StaffGroup other) {
        return other == null || this.rank > other.rank;
    }

    public static StaffGroup fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (StaffGroup group : values()) {
            if (group.name().equals(normalized)) {
                return group;
            }
        }
        return null;
    }
}
