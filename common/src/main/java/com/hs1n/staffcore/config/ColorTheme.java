package com.hs1n.staffcore.config;

import net.minecraft.network.chat.TextColor;

import java.util.Locale;

public enum ColorTheme {
    DARK_RED(
            "#C62828", "#B0BEC5", "#FF8A80", "#66BB6A", "#EF5350", "#FF5252",
            "#E040FB", "#E53935", "#FF6F00", "#B71C1C"
    ),
    CYBER_BLUE(
            "#00B0FF", "#90CAF9", "#80D8FF", "#00E676", "#FF5252", "#40C4FF",
            "#EA80FC", "#00E5FF", "#2979FF", "#7C4DFF"
    ),
    GOLD_CLASSIC(
            "#FFC107", "#FFE082", "#FFF59D", "#81C784", "#FF5252", "#FFB300",
            "#CE93D8", "#FFD54F", "#FFA000", "#E53935"
    ),
    CUSTOM(
            "#C62828", "#B0BEC5", "#FF8A80", "#66BB6A", "#EF5350", "#FF5252",
            "#E040FB", "#E53935", "#FF6F00", "#B71C1C"
    );

    public final String primaryHex;
    public final String secondaryHex;
    public final String accentHex;
    public final String successHex;
    public final String errorHex;
    public final String staffChatHex;
    public final String mediaHex;
    public final String moderHex;
    public final String adminHex;
    public final String ownerHex;

    ColorTheme(
            String primaryHex,
            String secondaryHex,
            String accentHex,
            String successHex,
            String errorHex,
            String staffChatHex,
            String mediaHex,
            String moderHex,
            String adminHex,
            String ownerHex
    ) {
        this.primaryHex = primaryHex;
        this.secondaryHex = secondaryHex;
        this.accentHex = accentHex;
        this.successHex = successHex;
        this.errorHex = errorHex;
        this.staffChatHex = staffChatHex;
        this.mediaHex = mediaHex;
        this.moderHex = moderHex;
        this.adminHex = adminHex;
        this.ownerHex = ownerHex;
    }

    public String defaultRoleHex(StaffGroup group) {
        if (group == null) {
            return primaryHex;
        }
        return switch (group) {
            case MEDIA -> mediaHex;
            case MODER -> moderHex;
            case ADMIN -> adminHex;
            case OWNER -> ownerHex;
        };
    }

    public static ColorTheme fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return DARK_RED;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (ColorTheme theme : values()) {
            if (theme.name().equals(normalized)) {
                return theme;
            }
        }
        return DARK_RED;
    }

    public static TextColor parseColor(String raw, String fallbackHex) {
        TextColor parsed = tryParseColor(raw);
        if (parsed != null) {
            return parsed;
        }
        TextColor fallback = tryParseColor(fallbackHex);
        return fallback != null ? fallback : TextColor.fromRgb(0xFFFFFF);
    }

    private static TextColor tryParseColor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("#") && trimmed.length() == 7) {
            try {
                int rgb = Integer.parseInt(trimmed.substring(1), 16);
                return TextColor.fromRgb(rgb & 0xFFFFFF);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return TextColor.parseColor(trimmed.toLowerCase(Locale.ROOT)).result().orElse(null);
    }
}
