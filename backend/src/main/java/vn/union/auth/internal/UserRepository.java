package vn.union.auth.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByGoogleSub(String googleSub);

    @Modifying
    @Query("update User u set u.status = 'ACTIVE', u.suspendedUntil = null where u.id = :id")
    void reactivate(UUID id);
}
