package com.hs1n.staffcore.config;

import com.hs1n.heynightlib.config.SimpleJsonConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class StaffCoreConfig {
    private static final SimpleJsonConfig<StaffCoreConfig> HOLDER =
            new SimpleJsonConfig<>("staffcore", StaffCoreConfig.class, StaffCoreConfig::new);

    public String theme = ColorTheme.DARK_RED.name();
    public String defaultLanguage = "auto";
    public String systemPrefixFormat = "";
    public CustomThemePalette customTheme = new CustomThemePalette();
    public Map<String, RoleConfig> roles = defaultRoles();

    public boolean requirePinForAdmin = true;
    public boolean maskAdminNameOutsideDuty = true;
    public boolean useLuckPermsPrefixes = true;
    public boolean syncLuckPermsNodes = true;
    public boolean respectExternalTab = false;
    public boolean respectExternalChat = false;

    public String pacifistSymbol = "\u262E";
    public String pacifistColor = "#80CBC4";
    public double pacifistHazardRadius = 12.0;

    public int demorganBorderRadius = 100;
    public String demorganTabMode = "HIDE";

    public int onboardingCooldownMinutes = 60;
    public int maxPinAttempts = 3;
    public int pinTimeoutSeconds = 60;
    public int auditBufferSizePerStaff = 200;
    public double disguiseTagViewDistance = 32.0;
    public double seniorTagViewDistance = 48.0;
    public boolean auditAllStaffCommands = false;
    public List<String> auditedCommands = defaultAuditedCommands();
    public Map<String, String> messageOverrides = new LinkedHashMap<>();

    public static final class CustomThemePalette {
        public String primaryColor = ColorTheme.DARK_RED.primaryHex;
        public String secondaryColor = ColorTheme.DARK_RED.secondaryHex;
        public String accentColor = ColorTheme.DARK_RED.accentHex;
        public String successColor = ColorTheme.DARK_RED.successHex;
        public String errorColor = ColorTheme.DARK_RED.errorHex;
        public String staffChatColor = ColorTheme.DARK_RED.staffChatHex;
    }

    public static final class RoleConfig {
        public String prefix;
        public String color;
        public String disguiseName;
        public boolean disguiseOnDuty;

        public RoleConfig() {
        }

        public RoleConfig(String prefix, String color, String disguiseName, boolean disguiseOnDuty) {
            this.prefix = prefix;
            this.color = color;
            this.disguiseName = disguiseName;
            this.disguiseOnDuty = disguiseOnDuty;
        }
    }

    public static StaffCoreConfig get() {
        StaffCoreConfig cfg = HOLDER.get();
        cfg.ensureDefaults();
        return cfg;
    }

    public static StaffCoreConfig load() {
        StaffCoreConfig cfg = HOLDER.load();
        cfg.ensureDefaults();
        return cfg;
    }

    public static StaffCoreConfig reload() {
        StaffCoreConfig cfg = HOLDER.reload();
        cfg.ensureDefaults();
        return cfg;
    }

    public static void save() {
        HOLDER.save();
    }

    public ColorTheme resolveTheme() {
        return ColorTheme.fromString(theme);
    }

    public RoleConfig getRoleConfig(StaffGroup group) {
        ensureDefaults();
        if (group == null) {
            return roles.get(StaffGroup.MODER.name());
        }
        RoleConfig exact = roles.get(group.name());
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, RoleConfig> entry : roles.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(group.name()) && entry.getValue() != null) {
                return entry.getValue();
            }
        }
        return defaultRoles().get(group.name());
    }

    public boolean isCommandAudited(String normalizedCommand) {
        if (normalizedCommand == null || normalizedCommand.isBlank()) {
            return false;
        }
        if (auditAllStaffCommands) {
            return true;
        }
        ensureDefaults();
        String target = normalizedCommand.toLowerCase(Locale.ROOT);
        for (String entry : auditedCommands) {
            if (entry != null && entry.trim().toLowerCase(Locale.ROOT).equals(target)) {
                return true;
            }
        }
        return false;
    }

    public void ensureDefaults() {
        if (theme == null || theme.isBlank()) {
            theme = ColorTheme.DARK_RED.name();
        }
        if (defaultLanguage == null || defaultLanguage.isBlank()) {
            defaultLanguage = "auto";
        }
        if (customTheme == null) {
            customTheme = new CustomThemePalette();
        }
        if (roles == null) {
            roles = defaultRoles();
        } else {
            Map<String, RoleConfig> defaults = defaultRoles();
            for (Map.Entry<String, RoleConfig> entry : defaults.entrySet()) {
                RoleConfig current = roles.get(entry.getKey());
                if (current == null) {
                    roles.put(entry.getKey(), entry.getValue());
                } else {
                    if (current.prefix == null || current.prefix.isBlank()) {
                        current.prefix = entry.getValue().prefix;
                    }
                    if (current.color == null || current.color.isBlank()) {
                        current.color = entry.getValue().color;
                    }
                    if (current.disguiseName == null || current.disguiseName.isBlank()) {
                        current.disguiseName = entry.getValue().disguiseName;
                    }
                }
            }
        }
        if (pacifistSymbol == null || pacifistSymbol.isBlank()) {
            pacifistSymbol = "\u262E";
        }
        if (pacifistColor == null || pacifistColor.isBlank()) {
            pacifistColor = "#80CBC4";
        }
        if (pacifistHazardRadius < 2.0) {
            pacifistHazardRadius = 12.0;
        }
        if (demorganBorderRadius < 16) {
            demorganBorderRadius = 100;
        }
        if (demorganTabMode == null || demorganTabMode.isBlank()) {
            demorganTabMode = "HIDE";
        }
        if (systemPrefixFormat == null) {
            systemPrefixFormat = "";
        }
        if (onboardingCooldownMinutes < 0) {
            onboardingCooldownMinutes = 60;
        }
        if (maxPinAttempts < 1) {
            maxPinAttempts = 3;
        }
        if (pinTimeoutSeconds < 10) {
            pinTimeoutSeconds = 60;
        }
        if (auditBufferSizePerStaff < 10) {
            auditBufferSizePerStaff = 200;
        }
        if (disguiseTagViewDistance < 4.0) {
            disguiseTagViewDistance = 32.0;
        }
        if (seniorTagViewDistance < 8.0) {
            seniorTagViewDistance = 48.0;
        }
        if (auditedCommands == null) {
            auditedCommands = defaultAuditedCommands();
        }
        if (messageOverrides == null) {
            messageOverrides = new LinkedHashMap<>();
        }
    }

    private static Map<String, RoleConfig> defaultRoles() {
        Map<String, RoleConfig> map = new LinkedHashMap<>();
        map.put(StaffGroup.MEDIA.name(), new RoleConfig("[MEDIA]", ColorTheme.DARK_RED.mediaHex, "MEDIA", false));
        map.put(StaffGroup.MODER.name(), new RoleConfig("[MODER]", ColorTheme.DARK_RED.moderHex, "MODER", true));
        map.put(StaffGroup.ADMIN.name(), new RoleConfig("[ADMIN]", ColorTheme.DARK_RED.adminHex, "ADMIN", true));
        map.put(StaffGroup.OWNER.name(), new RoleConfig("[OWNER]", ColorTheme.DARK_RED.ownerHex, "OWNER", false));
        return map;
    }

    private static List<String> defaultAuditedCommands() {
        return new ArrayList<>(List.of(
                "gamemode",
                "give",
                "tp",
                "teleport",
                "ban",
                "pardon",
                "kick",
                "op",
                "deop",
                "effect",
                "enchant",
                "fill",
                "setblock",
                "demorgan",
                "undemorgan",
                "pacifist",
                "unpacifist",
                "freeze",
                "unfreeze"
        ));
    }
}
