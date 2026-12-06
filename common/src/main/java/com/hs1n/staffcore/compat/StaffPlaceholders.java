package com.hs1n.staffcore.compat;

import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;

/**
 * Soft placeholder bridge exposing StaffCore state to external TAB / chat / scoreboard mods:
 * <ul>
 *     <li>Patbox Text Placeholder API ({@code eu.pb4.placeholders.api.Placeholders})</li>
 *     <li>MiniPlaceholders ({@code io.github.miniplaceholders.api.Expansion})</li>
 * </ul>
 * <p>
 * Registered placeholders (namespace {@code staffcore}):
 * {@code staffcore:prefix}, {@code staffcore:display_name}, {@code staffcore:real_name},
 * {@code staffcore:fake_name}, {@code staffcore:rank}, {@code staffcore:duty}, {@code staffcore:vanished}.
 */
public final class StaffPlaceholders {
    public static final List<String> KEYS = List.of(
            "prefix",
            "display_name",
            "real_name",
            "fake_name",
            "rank",
            "duty",
            "vanished"
    );

    private static final AtomicBoolean PATBOX_REGISTERED = new AtomicBoolean(false);
    private static final AtomicBoolean MINI_REGISTERED = new AtomicBoolean(false);
    private static volatile MinecraftServer activeServer;

    private StaffPlaceholders() {
    }

    public static void register(MinecraftServer server) {
        if (server != null) {
            activeServer = server;
        }
        registerPatboxPlaceholders();
        registerMiniPlaceholders();
    }

    public static Component resolveComponent(ServerPlayer player, String key) {
        if (player == null || key == null) {
            return Component.empty();
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        boolean onDuty = DutyManager.isOnDuty(uuid);
        String fakeAlias = DisguiseManager.getOutsideDutyAlias(uuid);
        String customDutyNick = DisguiseManager.getOnDutyCustomDisguise(uuid);
        String anyFakeNick = DisguiseManager.getActiveFakeNick(uuid);

        return switch (key) {
            case "prefix" -> {
                if (fakeAlias != null && !onDuty) {
                    yield Component.empty();
                }
                if (profile != null && onDuty) {
                    if (customDutyNick != null && DisguiseManager.shouldDisguiseOnDuty(profile)) {
                        yield Component.empty();
                    }
                    yield StaffStyle.resolvePrefixComponent(uuid, profile.group());
                }
                yield Component.empty();
            }
            case "display_name" -> {
                if (fakeAlias != null && !onDuty) {
                    yield StaffStyle.maskedAliasComponent(fakeAlias);
                }
                if (profile != null && onDuty && DisguiseManager.shouldDisguiseOnDuty(profile)) {
                    if (customDutyNick != null && !customDutyNick.isBlank()) {
                        yield StaffStyle.maskedAliasComponent(customDutyNick);
                    }
                    yield StaffStyle.disguiseNameComponent(profile.group());
                }
                yield Component.literal(StaffCompat.getPlayerName(player));
            }
            case "real_name" -> Component.literal(StaffCompat.getPlayerName(player));
            case "fake_name" -> anyFakeNick != null ? Component.literal(anyFakeNick) : Component.empty();
            case "rank" -> Component.literal(resolveRankString(player, profile));
            case "duty" -> Component.literal(resolveDutyString(player, profile, onDuty));
            case "vanished" -> Component.literal(DutyManager.isVanished(uuid) ? "true" : "false");
            default -> Component.empty();
        };
    }

    public static String resolveRaw(ServerPlayer player, String key) {
        if (player == null || key == null) {
            return "";
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        boolean onDuty = DutyManager.isOnDuty(uuid);
        String fakeAlias = DisguiseManager.getOutsideDutyAlias(uuid);
        String customDutyNick = DisguiseManager.getOnDutyCustomDisguise(uuid);
        String anyFakeNick = DisguiseManager.getActiveFakeNick(uuid);

        return switch (key) {
            case "prefix" -> {
                if (fakeAlias != null && !onDuty) {
                    yield "";
                }
                if (profile != null && onDuty) {
                    if (customDutyNick != null && DisguiseManager.shouldDisguiseOnDuty(profile)) {
                        yield "";
                    }
                    String raw = StaffStyle.resolvePrefixRaw(uuid, profile.group());
                    yield legacyAmpersandToMiniMessage(raw);
                }
                yield "";
            }
            case "display_name" -> {
                if (fakeAlias != null && !onDuty) {
                    yield fakeAlias;
                }
                if (profile != null && onDuty && DisguiseManager.shouldDisguiseOnDuty(profile)) {
                    if (customDutyNick != null && !customDutyNick.isBlank()) {
                        yield customDutyNick;
                    }
                    yield legacyAmpersandToMiniMessage(StaffStyle.roleDisguiseText(profile.group()));
                }
                yield StaffCompat.getPlayerName(player);
            }
            case "real_name" -> StaffCompat.getPlayerName(player);
            case "fake_name" -> anyFakeNick != null ? anyFakeNick : "";
            case "rank" -> resolveRankString(player, profile);
            case "duty" -> resolveDutyString(player, profile, onDuty);
            case "vanished" -> DutyManager.isVanished(uuid) ? "true" : "false";
            default -> "";
        };
    }

    private static String resolveRankString(ServerPlayer player, StaffProfile profile) {
        if (profile == null || StaffPermissions.isHiddenOp(player)) {
            return "PLAYER";
        }
        return profile.group().name();
    }

    private static String resolveDutyString(ServerPlayer player, StaffProfile profile, boolean onDuty) {
        if (profile == null || StaffPermissions.isHiddenOp(player)) {
            return "OFF";
        }
        return onDuty ? DutyManager.AdminStatus.ON_DUTY.name() : DutyManager.AdminStatus.NO_ADMIN.name();
    }

    private static void registerPatboxPlaceholders() {
        if (PATBOX_REGISTERED.get()) {
            return;
        }
        try {
            Class<?> placeholdersClass = Class.forName("eu.pb4.placeholders.api.Placeholders");
            Class<?> handlerInterface = Class.forName("eu.pb4.placeholders.api.PlaceholderHandler");
            Class<?> resultClass = Class.forName("eu.pb4.placeholders.api.PlaceholderResult");

            Method valueMethod = resultClass.getMethod("value", Component.class);
            Object probeId = StaffCompat.createResourceId(StaffCore.MOD_ID, "prefix");
            Method registerMethod = findPatboxRegisterMethod(placeholdersClass, probeId.getClass(), handlerInterface);
            if (registerMethod == null) {
                return;
            }

            if (!PATBOX_REGISTERED.compareAndSet(false, true)) {
                return;
            }

            ClassLoader loader = handlerInterface.getClassLoader();
            for (String key : KEYS) {
                Object id = StaffCompat.createResourceId(StaffCore.MOD_ID, key);
                Object proxy = Proxy.newProxyInstance(
                        loader,
                        new Class<?>[]{handlerInterface},
                        (p, method, args) -> {
                            String mName = method.getName();
                            if ("toString".equals(mName)) {
                                return "StaffCorePlaceholder[" + key + "]";
                            }
                            if ("hashCode".equals(mName)) {
                                return key.hashCode();
                            }
                            if ("equals".equals(mName)) {
                                return p == args[0];
                            }
                            ServerPlayer player = extractPatboxPlayer(args != null && args.length > 0 ? args[0] : null);
                            Component comp = resolveComponent(player, key);
                            return valueMethod.invoke(null, comp);
                        }
                );
                registerMethod.invoke(null, id, proxy);
            }
            StaffCore.LOGGER.info("Registered {} StaffCore placeholders with Patbox Text Placeholder API.", KEYS.size());
        } catch (ClassNotFoundException ignored) {
            // Patbox Text Placeholder API not installed
        } catch (Throwable t) {
            PATBOX_REGISTERED.set(false);
            StaffCore.LOGGER.debug("Patbox Text Placeholder API hook skipped: {}", t.toString());
        }
    }

    private static Method findPatboxRegisterMethod(Class<?> placeholdersClass, Class<?> idClass, Class<?> handlerClass) {
        for (Method m : placeholdersClass.getMethods()) {
            if (!"register".equals(m.getName()) || m.getParameterCount() != 2) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params[0].isAssignableFrom(idClass) && params[1].isAssignableFrom(handlerClass)) {
                return m;
            }
        }
        return null;
    }

    private static ServerPlayer extractPatboxPlayer(Object ctx) {
        if (ctx == null) {
            return null;
        }
        try {
            Method playerMethod = ctx.getClass().getMethod("player");
            Object result = playerMethod.invoke(ctx);
            if (result instanceof ServerPlayer sp) {
                return sp;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void registerMiniPlaceholders() {
        if (MINI_REGISTERED.get()) {
            return;
        }
        try {
            Class<?> expansionClass = Class.forName("io.github.miniplaceholders.api.Expansion");
            Class<?> tagClass = Class.forName("net.kyori.adventure.text.minimessage.tag.Tag");
            Method preProcessParsed = tagClass.getMethod("preProcessParsed", String.class);

            Method builderMethod = expansionClass.getMethod("builder", String.class);
            Object builder = builderMethod.invoke(null, StaffCore.MOD_ID);

            Method audiencePlaceholderMethod = null;
            boolean threeArgV3 = false;
            for (Method m : builder.getClass().getMethods()) {
                if (!"audiencePlaceholder".equals(m.getName())) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 2 && params[0] == String.class) {
                    audiencePlaceholderMethod = m;
                    threeArgV3 = false;
                    break;
                }
                if (params.length == 3 && params[0] == Class.class && params[1] == String.class) {
                    audiencePlaceholderMethod = m;
                    threeArgV3 = true;
                }
            }
            if (audiencePlaceholderMethod == null) {
                return;
            }

            if (!MINI_REGISTERED.compareAndSet(false, true)) {
                return;
            }

            Class<?> audienceClass = threeArgV3 ? Class.forName("net.kyori.adventure.audience.Audience") : null;
            Class<?> resolverParamType = audiencePlaceholderMethod.getParameterTypes()[threeArgV3 ? 2 : 1];
            ClassLoader loader = resolverParamType.getClassLoader();

            for (String key : KEYS) {
                Object handler;
                if (resolverParamType == BiFunction.class) {
                    handler = (BiFunction<Object, Object, Object>) (audience, queue) -> {
                        try {
                            ServerPlayer player = resolvePlayerFromAudience(audience);
                            return preProcessParsed.invoke(null, resolveRaw(player, key));
                        } catch (Throwable t) {
                            return null;
                        }
                    };
                } else if (resolverParamType.isInterface()) {
                    handler = Proxy.newProxyInstance(
                            loader,
                            new Class<?>[]{resolverParamType},
                            (proxy, method, args) -> {
                                String mName = method.getName();
                                if ("toString".equals(mName)) {
                                    return "StaffCoreMiniPlaceholder[" + key + "]";
                                }
                                if ("hashCode".equals(mName)) {
                                    return key.hashCode();
                                }
                                if ("equals".equals(mName)) {
                                    return proxy == args[0];
                                }
                                Object audience = args != null && args.length > 0 ? args[0] : null;
                                ServerPlayer player = resolvePlayerFromAudience(audience);
                                return preProcessParsed.invoke(null, resolveRaw(player, key));
                            }
                    );
                } else {
                    continue;
                }
                builder = threeArgV3
                        ? audiencePlaceholderMethod.invoke(builder, audienceClass, key, handler)
                        : audiencePlaceholderMethod.invoke(builder, key, handler);
            }

            Object expansion = builder.getClass().getMethod("build").invoke(builder);
            expansion.getClass().getMethod("register").invoke(expansion);
            StaffCore.LOGGER.info("Registered {} StaffCore placeholders with MiniPlaceholders.", KEYS.size());
        } catch (ClassNotFoundException ignored) {
            // MiniPlaceholders not installed
        } catch (Throwable t) {
            MINI_REGISTERED.set(false);
            StaffCore.LOGGER.debug("MiniPlaceholders hook skipped: {}", t.toString());
        }
    }

    private static ServerPlayer resolvePlayerFromAudience(Object audience) {
        if (audience instanceof ServerPlayer sp) {
            return sp;
        }
        if (audience == null) {
            return null;
        }
        try {
            Class<?> identityClass = Class.forName("net.kyori.adventure.identity.Identity");
            Object uuidPointer = identityClass.getField("UUID").get(null);
            Class<?> pointerClass = Class.forName("net.kyori.adventure.pointer.Pointer");
            Method getMethod = audience.getClass().getMethod("get", pointerClass);
            Object opt = getMethod.invoke(audience, uuidPointer);
            if (opt instanceof Optional<?> optional && optional.isPresent() && optional.get() instanceof UUID uuid) {
                MinecraftServer server = activeServer;
                if (server != null) {
                    return server.getPlayerList().getPlayer(uuid);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String legacyAmpersandToMiniMessage(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 16);
        int len = input.length();
        for (int i = 0; i < len; i++) {
            char c = input.charAt(i);
            if ((c == '&' || c == '\u00A7') && i + 1 < len) {
                char code = Character.toLowerCase(input.charAt(i + 1));
                if (code == '#' && i + 7 < len) {
                    String hex = input.substring(i + 2, i + 8);
                    if (hex.matches("[0-9a-fA-F]{6}")) {
                        sb.append("<#").append(hex).append('>');
                        i += 7;
                        continue;
                    }
                }
                String tag = switch (code) {
                    case '0' -> "<black>";
                    case '1' -> "<dark_blue>";
                    case '2' -> "<dark_green>";
                    case '3' -> "<dark_aqua>";
                    case '4' -> "<dark_red>";
                    case '5' -> "<dark_purple>";
                    case '6' -> "<gold>";
                    case '7' -> "<gray>";
                    case '8' -> "<dark_gray>";
                    case '9' -> "<blue>";
                    case 'a' -> "<green>";
                    case 'b' -> "<aqua>";
                    case 'c' -> "<red>";
                    case 'd' -> "<light_purple>";
                    case 'e' -> "<yellow>";
                    case 'f' -> "<white>";
                    case 'l' -> "<bold>";
                    case 'o' -> "<italic>";
                    case 'n' -> "<underlined>";
                    case 'm' -> "<strikethrough>";
                    case 'k' -> "<obfuscated>";
                    case 'r' -> "<reset>";
                    default -> null;
                };
                if (tag != null) {
                    sb.append(tag);
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
