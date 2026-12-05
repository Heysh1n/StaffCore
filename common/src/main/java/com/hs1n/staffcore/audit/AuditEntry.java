package com.hs1n.staffcore.audit;

import java.util.UUID;

public record AuditEntry(
        long epochMs,
        String timeText,
        UUID actorUuid,
        String actorName,
        String groupId,
        AuditCategory category,
        String dimension,
        int x,
        int y,
        int z,
        String details
) {
    public String toLogLine() {
        return "[" + timeText + "] [" + category.name() + "] [" + groupId + "] "
                + actorName + " (" + actorUuid + ") @ " + dimension
                + "(" + x + ", " + y + ", " + z + "): " + details;
    }
}
