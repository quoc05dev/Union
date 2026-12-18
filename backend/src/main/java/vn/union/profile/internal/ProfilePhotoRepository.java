package vn.union.profile.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProfilePhotoRepository extends JpaRepository<ProfilePhoto, UUID> {

    List<ProfilePhoto> findByUserIdAndStatusOrderByPosition(UUID userId, String status);

    long countByUserIdAndStatus(UUID userId, String status);
}
