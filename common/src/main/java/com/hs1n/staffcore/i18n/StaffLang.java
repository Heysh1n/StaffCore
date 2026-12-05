package com.hs1n.staffcore.i18n;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.config.StaffCoreConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class StaffLang {
    private static final Gson GSON = new Gson();
    private static final Type STRING_MAP_TYPE = new TypeToken<Map<String, String>>() {}.getType();
    private static final String[] SUPPORTED_LOCALES = {"en_us", "ru_ru", "tr_tr"};

    private static final Map<String, Map<String, String>> BUNDLES = new HashMap<>();
    private static volatile boolean loaded;

    private StaffLang() {
    }

    public static synchronized void load() {
        BUNDLES.clear();
        for (String locale : SUPPORTED_LOCALES) {
            BUNDLES.put(locale, loadLocaleBundle(locale));
        }
        loaded = true;
    }

    private static Map<String, String> loadLocaleBundle(String locale) {
        String resourcePath = "assets/" + StaffCore.MOD_ID + "/lang/" + locale + ".json";
        try (InputStream stream = StaffLang.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (stream == null) {
                StaffCore.LOGGER.warn("Missing bundled lang file: {}", resourcePath);
                return Collections.emptyMap();
            }
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                Map<String, String> parsed = GSON.fromJson(reader, STRING_MAP_TYPE);
                return parsed != null ? parsed : Collections.emptyMap();
            }
        } catch (Exception e) {
            StaffCore.LOGGER.error("Failed to load bundled lang file: {}", resourcePath, e);
            return Collections.emptyMap();
        }
    }

    public static String resolveLocale(ServerPlayer player) {
        StaffCoreConfig cfg = StaffCoreConfig.get();
        String configured = cfg.defaultLanguage == null ? "auto" : cfg.defaultLanguage.trim().toLowerCase(Locale.ROOT);
        if (!configured.equals("auto") && !configured.isEmpty()) {
            return normalizeLocale(configured);
        }
        if (player != null && player.clientInformation() != null) {
            return normalizeLocale(player.clientInformation().language());
        }
        return "en_us";
    }

    public static String resolveLocale(CommandSourceStack source) {
        return resolveLocale(source != null ? source.getPlayer() : null);
    }

    private static String normalizeLocale(String raw) {
        if (raw == null || raw.isBlank()) {
            return "en_us";
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("ru")) {
            return "ru_ru";
        }
        if (lower.startsWith("tr")) {
            return "tr_tr";
        }
        return "en_us";
    }

    public static String get(String locale, String key, Object... args) {
        if (!loaded) {
            load();
        }
        StaffCoreConfig cfg = StaffCoreConfig.get();
        String template = null;
        if (cfg.messageOverrides != null) {
            template = cfg.messageOverrides.get(key);
        }
        if (template == null) {
            Map<String, String> bundle = BUNDLES.get(normalizeLocale(locale));
            if (bundle != null) {
                template = bundle.get(key);
            }
        }
        if (template == null) {
            Map<String, String> en = BUNDLES.get("en_us");
            if (en != null) {
                template = en.get(key);
            }
        }
        if (template == null) {
            template = key;
        }
        if (args == null || args.length == 0) {
            return template;
        }
        try {
            return String.format(Locale.ROOT, template, args);
        } catch (Exception ignored) {
            return template;
        }
    }

    public static String tr(ServerPlayer player, String key, Object... args) {
        return get(resolveLocale(player), key, args);
    }

    public static String tr(CommandSourceStack source, String key, Object... args) {
        return get(resolveLocale(source), key, args);
    }

    public static String trDefault(String key, Object... args) {
        return get("en_us", key, args);
    }
}
