package vn.union.auth.internal;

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
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(columnDefinition = "citext")
    private String email;

    @Column(name = "google_sub")
    private String googleSub;

    private String role;

    private String status;

    @Column(name = "suspended_until")
    private Instant suspendedUntil;

    @Column(name = "consented_at")
    private Instant consentedAt;

    @Column(name = "privacy_version")
    private String privacyVersion;

    @Column(name = "deletion_requested_at")
    private Instant deletionRequestedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;
}
