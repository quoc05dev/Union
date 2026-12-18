package vn.union.crush.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "secret_crushes")
public class SecretCrush {

    @Id
    private UUID id;

    @Column(name = "from_user_id")
    private UUID fromUserId;

    @Column(name = "target_user_id")
    private UUID targetUserId;

    private String status;

    @Column(name = "match_id")
    private UUID matchId;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "matched_at")
    private Instant matchedAt;
}
