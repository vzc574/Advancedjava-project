package et.epl.repository;

import et.epl.entity.AuditLog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * audit_log is INSERT ONLY. Use save() with a NEW entity only.
 * Never call delete...() here: the database refuses it (no DELETE permission for epl_app).
 * JpaSpecificationExecutor gives findAll(Specification, Pageable) for the filters of admin/audit-log.
 */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    Page<AuditLog> findAllByOrderByTimestampDesc(Pageable pageable);

    Page<AuditLog> findByTableNameOrderByTimestampDesc(String tableName, Pageable pageable);

    Page<AuditLog> findByUserIdOrderByTimestampDesc(Integer userId, Pageable pageable);

    // the "Table" filter
    @Query("SELECT DISTINCT a.tableName FROM AuditLog a WHERE a.tableName IS NOT NULL ORDER BY a.tableName")
    List<String> findTableNames();

    /** The filtered audit log page WITH the user of each row (one query instead of one per row; no lazy loading). */
    @Override
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "user")
    Page<AuditLog> findAll(org.springframework.data.jpa.domain.Specification<AuditLog> spec, org.springframework.data.domain.Pageable pageable);
}
