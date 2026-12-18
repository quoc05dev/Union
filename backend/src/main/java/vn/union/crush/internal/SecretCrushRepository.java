package vn.union.crush.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SecretCrushRepository extends JpaRepository<SecretCrush, UUID> {

    Optional<SecretCrush> findByFromUserIdAndTargetUserIdAndStatus(UUID from, UUID target, String status);

    long countByFromUserIdAndStatusAndExpiresAtAfter(UUID from, String status, Instant now);

    List<SecretCrush> findByFromUserIdAndStatusInOrderByCreatedAtDesc(UUID from, List<String> statuses);

    @Query("select c from SecretCrush c where c.fromUserId = :from and c.createdAt >= :startOfDay")
    List<SecretCrush> createdToday(UUID from, Instant startOfDay);
}
