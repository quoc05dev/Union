package vn.union.safety;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface SafetyApi {

    boolean blockedBetween(UUID a, UUID b);

    void block(UUID me, UUID target);

    void unblock(UUID me, UUID target);

    UUID report(UUID reporter, String targetType, String targetId, String reason, String detail);

    boolean hasOpenReportsAgainst(UUID userId);

    void deleteAccount(UUID userId);

    void hardDelete(UUID userId);

    List<Map<String, Object>> listReports(String status);

    Map<String, Object> getReport(UUID reportId);

    void resolveReport(UUID reportId, boolean dismissed, String actionTaken, UUID adminId);

    void suspend(UUID userId, Instant until);

    void unsuspend(UUID userId);

    void ban(UUID userId, String reason, UUID adminId);

    void unban(String googleSub, UUID adminId);

    void hideContent(String targetType, String targetId);
}
