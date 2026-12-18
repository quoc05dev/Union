package vn.union.admin.internal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {

    List<AdminAuditLog> findTop200ByOrderByIdDesc();

    List<AdminAuditLog> findTop50ByTargetIdOrderByIdDesc(String targetId);

    List<AdminAuditLog> findByAdminIdOrderByIdDesc(UUID adminId);

    List<AdminAuditLog> findByActionOrderByIdDesc(String action);

    List<AdminAuditLog> findByAdminIdAndActionOrderByIdDesc(UUID adminId, String action);
}
