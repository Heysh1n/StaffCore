package com.hs1n.staffcore.staff;

import com.hs1n.staffcore.config.StaffGroup;

import java.util.UUID;

public final class StaffProfile {
    public static final int STAGE_PENDING_PIN_SETUP = 0;
    public static final int STAGE_COOLDOWN_ACTIVE = 1;
    public static final int STAGE_READY = 2;

    public String uuid;
    public String realName;
    public String groupId;
    /**
     * Marked {@code transient} so default Gson/Java serialization can NEVER leak PIN credentials
     * to logs, client packets, or external APIs. Persisted exclusively via {@link StaffProfileManager}.
     */
    public transient String pinHash;
    public transient String pinSalt;
    public boolean active = true;
    public int onboardingStage;
    public long cooldownUntilEpochMs;
    public boolean cooldownBypassed;
    public long assignedAtEpochMs;
    public String assignedBy;

    public StaffProfile() {
    }

    public StaffProfile(UUID uuid, String realName, StaffGroup group, String assignedBy) {
        this.uuid = uuid.toString();
        this.realName = realName;
        this.groupId = group.name();
        this.pinHash = "";
        this.pinSalt = "";
        this.active = true;
        this.onboardingStage = STAGE_PENDING_PIN_SETUP;
        this.cooldownUntilEpochMs = 0L;
        this.cooldownBypassed = false;
        this.assignedAtEpochMs = System.currentTimeMillis();
        this.assignedBy = assignedBy;
    }

    public UUID uuidValue() {
        try {
            return uuid == null ? null : UUID.fromString(uuid);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public StaffGroup group() {
        StaffGroup parsed = StaffGroup.fromString(groupId);
        return parsed != null ? parsed : StaffGroup.MODER;
    }

    public boolean isPendingPinSetup() {
        return onboardingStage == STAGE_PENDING_PIN_SETUP;
    }

    public boolean isCooldownActive() {
        return onboardingStage == STAGE_COOLDOWN_ACTIVE;
    }

    public boolean isReady() {
        return onboardingStage == STAGE_READY;
    }

    public boolean isActiveStaff() {
        return active;
    }

    public boolean hasPin() {
        return pinHash != null && !pinHash.isBlank();
    }

    public long remainingCooldownMs(long nowMs) {
        if (!isCooldownActive() || cooldownBypassed) {
            return 0L;
        }
        return Math.max(0L, cooldownUntilEpochMs - nowMs);
    }

    public String stageName() {
        return switch (onboardingStage) {
            case STAGE_PENDING_PIN_SETUP -> "PENDING_PIN_SETUP";
            case STAGE_COOLDOWN_ACTIVE -> "COOLDOWN_ACTIVE";
            case STAGE_READY -> "READY";
            default -> "UNKNOWN(" + onboardingStage + ")";
        };
    }

    @Override
    public String toString() {
        // Never include pinHash or pinSalt in log/string output.
        return "StaffProfile{"
                + "uuid='" + uuid + '\''
                + ", realName='" + realName + '\''
                + ", groupId='" + groupId + '\''
                + ", active=" + active
                + ", stage=" + stageName()
                + ", hasPin=" + hasPin()
                + '}';
    }
}
