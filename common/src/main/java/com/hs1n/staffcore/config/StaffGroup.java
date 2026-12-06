package com.hs1n.staffcore.config;

import java.util.Locale;

public enum StaffGroup {
    MEDIA(0),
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

    /**
     * Returns {@code true} only for moderation/administration ranks ({@link #MODER}, {@link #ADMIN}, {@link #OWNER}).
     * {@link #MEDIA} is strictly a content-creator role with zero moderation permissions.
     */
    public boolean isModerationRole() {
        return this.rank >= MODER.rank;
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
