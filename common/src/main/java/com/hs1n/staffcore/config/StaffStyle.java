package com.hs1n.staffcore.config;

import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.heynightlib.util.TextFormatter;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.staff.StaffProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class StaffStyle {
    private StaffStyle() {
    }

    public static String primaryHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.primaryColor : theme.primaryHex;
    }

    public static String secondaryHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.secondaryColor : theme.secondaryHex;
    }

    public static String accentHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.accentColor : theme.accentHex;
    }

    public static String successHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.successColor : theme.successHex;
    }

    public static String errorHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.errorColor : theme.errorHex;
    }

    public static String staffChatHex() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        return theme == ColorTheme.CUSTOM ? cfg.customTheme.staffChatColor : theme.staffChatHex;
    }

    public static String roleHex(StaffGroup group) {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        ColorTheme theme = cfg.resolveTheme();
        if (theme == ColorTheme.CUSTOM) {
            return cfg.getRoleConfig(group).color;
        }
        return theme.defaultRoleHex(group);
    }

    public static TextColor primaryColor() {
        return ColorTheme.parseColor(primaryHex(), ColorTheme.DARK_RED.primaryHex);
    }

    public static TextColor secondaryColor() {
        return ColorTheme.parseColor(secondaryHex(), ColorTheme.DARK_RED.secondaryHex);
    }

    public static TextColor accentColor() {
        return ColorTheme.parseColor(accentHex(), ColorTheme.DARK_RED.accentHex);
    }

    public static TextColor successColor() {
        return ColorTheme.parseColor(successHex(), ColorTheme.DARK_RED.successHex);
    }

    public static TextColor errorColor() {
        return ColorTheme.parseColor(errorHex(), ColorTheme.DARK_RED.errorHex);
    }

    public static TextColor staffChatColor() {
        return ColorTheme.parseColor(staffChatHex(), ColorTheme.DARK_RED.staffChatHex);
    }

    public static TextColor pacifistColor() {
        return ColorTheme.parseColor(StaffCoreConfig.get().pacifistColor, "#80CBC4");
    }

    public static TextColor roleColor(StaffGroup group) {
        return ColorTheme.parseColor(roleHex(group), ColorTheme.DARK_RED.defaultRoleHex(group));
    }

    public static String rolePrefixText(StaffGroup group) {
        return StaffCoreConfig.get().getRoleConfig(group).prefix;
    }

    public static String roleDisguiseText(StaffGroup group) {
        return StaffCoreConfig.get().getRoleConfig(group).disguiseName;
    }

    public static MutableComponent format(String miniMessageOrLegacy) {
        return TextFormatter.parse(miniMessageOrLegacy);
    }

    public static MutableComponent formatNoItalic(String miniMessageOrLegacy) {
        return TextFormatter.parseNoItalic(miniMessageOrLegacy);
    }

    public static MutableComponent rolePrefixComponent(StaffGroup group) {
        String raw = rolePrefixText(group);
        if (containsMarkup(raw)) {
            return TextFormatter.parse(raw);
        }
        return TextFormatter.parse("<" + roleHex(group) + "><bold>" + raw + "</bold>");
    }

    /**
     * Resolves the active prefix for a staff member on duty: uses LuckPerms prefix when
     * {@code useLuckPermsPrefixes = true} and a non-blank prefix is configured, otherwise
     * falls back to the configured StaffCore role prefix.
     */
    public static MutableComponent resolvePrefixComponent(UUID playerId, StaffGroup group) {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        if (cfg.useLuckPermsPrefixes && playerId != null) {
            String lpPrefix = PermissionService.getPrefix(playerId);
            if (lpPrefix != null && !lpPrefix.isBlank()) {
                return TextFormatter.parse(lpPrefix.trim());
            }
        }
        return rolePrefixComponent(group);
    }

    public static String resolvePrefixRaw(UUID playerId, StaffGroup group) {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        if (cfg.useLuckPermsPrefixes && playerId != null) {
            String lpPrefix = PermissionService.getPrefix(playerId);
            if (lpPrefix != null && !lpPrefix.isBlank()) {
                return lpPrefix.trim();
            }
        }
        return group != null ? rolePrefixText(group) : "";
    }

    public static MutableComponent disguiseNameComponent(StaffGroup group) {
        String raw = roleDisguiseText(group);
        if (containsMarkup(raw)) {
            return TextFormatter.parse(raw);
        }
        return TextFormatter.parse("<" + roleHex(group) + "><bold>" + raw + "</bold>");
    }

    public static Component pacifistOverheadComponent() {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        if (containsMarkup(cfg.pacifistSymbol)) {
            return TextFormatter.parse(cfg.pacifistSymbol);
        }
        return TextFormatter.parse("<" + cfg.pacifistColor + "><bold>" + cfg.pacifistSymbol + "</bold>");
    }

    public static Component regularTabDisplay(StaffGroup group) {
        return disguiseNameComponent(group);
    }

    public static Component maskedAliasComponent(String alias) {
        return Component.literal(alias).withStyle(ChatFormatting.WHITE);
    }

    /**
     * Compact format seen by MODER+ for an ADMIN outside duty (NO_ADMIN) with fake nickname:
     * {@code <ThemeColor>RealName &7(FakeName)} — no rank prefix, no status tags.
     */
    public static Component noAdminMaskedForStaff(StaffProfile profile, String fakeName) {
        return Component.literal(profile.realName)
                .withStyle(Style.EMPTY.withColor(accentColor()).withBold(false))
                .append(TextFormatter.parse(" &7(" + fakeName + ")"));
    }

    /**
     * Format for an ON_DUTY staff member (without [ON_DUTY] / [NO_ADMIN] status tags):
     * {@code [RankOrLuckPermsPrefix] <ThemeColor>RealName}.
     */
    public static Component onDutyDisplay(StaffProfile profile, boolean awaitingPin) {
        MutableComponent line = resolvePrefixComponent(profile.uuidValue(), profile.group())
                .append(Component.literal(" " + profile.realName)
                        .withStyle(Style.EMPTY.withColor(accentColor()).withBold(false)));
        if (awaitingPin) {
            line.append(TextFormatter.parse(" <" + errorHex() + "><bold>[PIN]</bold>"));
        }
        return line;
    }

    public static Component seniorTabDisplay(StaffProfile profile, boolean onDuty, boolean awaitingPin, String alias) {
        if (!onDuty && alias != null && !alias.isBlank()) {
            return noAdminMaskedForStaff(profile, alias);
        }
        return onDutyDisplay(profile, awaitingPin);
    }

    public static Component regularDisguisedChat(StaffGroup group, Component message) {
        return Component.empty()
                .append(disguiseNameComponent(group))
                .append(TextFormatter.parse("<" + secondaryHex() + "> \u00BB "))
                .append(message.copy().withStyle(ChatFormatting.WHITE));
    }

    public static Component maskedVanillaChat(String fakeName, Component message) {
        return Component.literal("<" + fakeName + "> ")
                .withStyle(ChatFormatting.WHITE)
                .append(message.copy().withStyle(ChatFormatting.WHITE));
    }

    public static Component seniorMaskedChat(StaffProfile profile, String fakeName, Component message) {
        return Component.empty()
                .append(noAdminMaskedForStaff(profile, fakeName))
                .append(TextFormatter.parse("<" + secondaryHex() + "> \u00BB "))
                .append(message.copy().withStyle(ChatFormatting.WHITE));
    }

    public static Component seniorDisguisedChat(StaffProfile profile, boolean onDuty, Component message) {
        return Component.empty()
                .append(resolvePrefixComponent(profile.uuidValue(), profile.group()))
                .append(Component.literal(" " + profile.realName).withStyle(Style.EMPTY.withColor(accentColor())))
                .append(TextFormatter.parse("<" + secondaryHex() + "> \u00BB "))
                .append(message.copy().withStyle(ChatFormatting.WHITE));
    }

    public static Component staffChatMessage(StaffGroup group, String senderName, String message) {
        MutableComponent out = TextFormatter.parse("<" + staffChatHex() + "><bold>[AA]</bold> ");
        if (group != null) {
            out.append(rolePrefixComponent(group)).append(Component.literal(" "));
        } else {
            out.append(TextFormatter.parse("<" + primaryHex() + "><bold>[STAFF]</bold> "));
        }
        return out.append(Component.literal(senderName).withStyle(Style.EMPTY.withColor(accentColor())))
                .append(TextFormatter.parse("<" + secondaryHex() + ">: "))
                .append(Component.literal(message).withStyle(ChatFormatting.WHITE));
    }

    public static MutableComponent systemPrefix() {
        String custom = StaffCoreConfig.get().systemPrefixFormat;
        if (custom != null && !custom.isBlank()) {
            return TextFormatter.parse(custom);
        }
        return TextFormatter.parse("<gradient:" + primaryHex() + ":" + accentHex() + "><bold>[StaffCore]</bold></gradient> ");
    }

    public static Component guiTitle(ServerPlayer viewer, String key, Object... args) {
        String localized = StaffLang.tr(viewer, key, args);
        if (containsMarkup(localized)) {
            return TextFormatter.parse(localized);
        }
        return TextFormatter.parse("<gradient:" + primaryHex() + ":" + accentHex() + "><bold>" + localized + "</bold></gradient>");
    }

    public static Component guiTitleLiteral(String title) {
        if (containsMarkup(title)) {
            return TextFormatter.parse(title);
        }
        return TextFormatter.parse("<gradient:" + primaryHex() + ":" + accentHex() + "><bold>" + title + "</bold></gradient>");
    }

    public static Component info(String text) {
        return systemPrefix().append(TextFormatter.parse(text, Style.EMPTY.withColor(secondaryColor())));
    }

    public static Component success(String text) {
        return systemPrefix().append(TextFormatter.parse(text, Style.EMPTY.withColor(successColor())));
    }

    public static Component error(String text) {
        return systemPrefix().append(TextFormatter.parse(text, Style.EMPTY.withColor(errorColor())));
    }

    public static Component alert(String text) {
        return TextFormatter.parse("<" + errorHex() + "><bold>[StaffCore !]</bold> ")
                .append(TextFormatter.parse(text, Style.EMPTY.withColor(accentColor())));
    }

    public static Component infoKey(ServerPlayer player, String key, Object... args) {
        return info(StaffLang.tr(player, key, args));
    }

    public static Component successKey(ServerPlayer player, String key, Object... args) {
        return success(StaffLang.tr(player, key, args));
    }

    public static Component errorKey(ServerPlayer player, String key, Object... args) {
        return error(StaffLang.tr(player, key, args));
    }

    public static Component infoKey(CommandSourceStack source, String key, Object... args) {
        return info(StaffLang.tr(source, key, args));
    }

    public static Component successKey(CommandSourceStack source, String key, Object... args) {
        return success(StaffLang.tr(source, key, args));
    }

    public static Component errorKey(CommandSourceStack source, String key, Object... args) {
        return error(StaffLang.tr(source, key, args));
    }

    public static String formatDuration(long remainingMs) {
        long totalSeconds = Math.max(1L, (remainingMs + 999L) / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format("%dh %02dm %02ds", hours, minutes, seconds);
        }
        if (minutes > 0) {
            return String.format("%dm %02ds", minutes, seconds);
        }
        return String.format("%ds", seconds);
    }

    private static boolean containsMarkup(String raw) {
        return raw != null && (raw.indexOf('<') >= 0 || raw.indexOf('&') >= 0);
    }
}
