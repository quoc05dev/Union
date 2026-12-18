package vn.union.profile.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "profile_photos")
public class ProfilePhoto {

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "original_key")
    private String originalKey;

    @Column(name = "blurred_key")
    private String blurredKey;

    private Short position;

    private String status;
}
