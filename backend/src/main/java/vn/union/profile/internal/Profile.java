package vn.union.profile.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "profiles")
public class Profile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    private String gender;

    @Column(name = "school_id")
    private Short schoolId;

    @Column(name = "campus_id")
    private Short campusId;

    @Column(name = "faculty_id")
    private Short facultyId;

    private String cohort;

    private String bio;

    @Column(name = "blind_mode")
    private boolean blindMode;

    @Column(name = "is_verified")
    private boolean verified;

    @Column(name = "crush_discoverable")
    private boolean crushDiscoverable;

    @Column(name = "trust_score")
    private Short trustScore;

    @Column(name = "last_active_at")
    private Instant lastActiveAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;
}
