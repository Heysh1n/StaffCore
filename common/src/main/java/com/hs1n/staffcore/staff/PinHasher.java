package com.hs1n.staffcore.staff;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

public final class PinHasher {
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RNG = new SecureRandom();
    private static final String V2_PREFIX = "v2$";
    private static final int V2_ITERATIONS = 10_000;
    private static final int SALT_BYTES = 16;

    private PinHasher() {
    }

    public static boolean isValidPin(String raw) {
        if (raw == null) {
            return false;
        }
        int len = raw.length();
        if (len < 4 || len > 6) {
            return false;
        }
        for (int i = 0; i < len; i++) {
            char ch = raw.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    public static String generateSalt() {
        byte[] bytes = new byte[SALT_BYTES];
        RNG.nextBytes(bytes);
        return HEX.formatHex(bytes);
    }

    public static String hashPin(UUID uuid, String pin) {
        if (uuid == null || pin == null) {
            throw new IllegalArgumentException("UUID and PIN must not be null");
        }
        return sha256Hex(uuid.toString().toLowerCase(Locale.ROOT) + ":" + pin);
    }

    public static String hashPin(UUID uuid, String pin, String salt) {
        if (uuid == null || pin == null) {
            throw new IllegalArgumentException("UUID and PIN must not be null");
        }
        if (salt == null || salt.isBlank()) {
            return hashPin(uuid, pin);
        }
        return V2_PREFIX + iteratedSha256Hex(salt + ":" + uuid.toString().toLowerCase(Locale.ROOT) + ":" + pin, V2_ITERATIONS);
    }

    public static boolean verifyPin(UUID uuid, String rawPin, String expectedHash) {
        return verifyPin(uuid, rawPin, expectedHash, null);
    }

    public static boolean verifyPin(UUID uuid, String rawPin, String expectedHash, String pinSalt) {
        if (uuid == null || rawPin == null || expectedHash == null || expectedHash.isBlank()) {
            return false;
        }
        if (expectedHash.startsWith(V2_PREFIX)) {
            if (pinSalt == null || pinSalt.isBlank()) {
                return false;
            }
            return constantTimeEquals(hashPin(uuid, rawPin, pinSalt), expectedHash);
        }
        // Backwards compatibility with legacy UUID-salted and unsalted SHA-256 hashes
        if (constantTimeEquals(hashPin(uuid, rawPin), expectedHash)) {
            return true;
        }
        return constantTimeEquals(sha256Hex(rawPin), expectedHash);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String iteratedSha256Hex(String input, int iterations) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] current = input.getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < iterations; i++) {
                digest.reset();
                current = digest.digest(current);
            }
            return HEX.formatHex(current);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        byte[] ba = a.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] bb = b.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(ba, bb);
    }
}
