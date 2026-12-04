package et.epl.service;

import et.epl.entity.AuditLog;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.AuditLogRepository;
import et.epl.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the audit trail. INSERT ONLY: there is no update or delete method here,
 * and the epl_app database user has no UPDATE/DELETE permission on audit_log.
 *
 * Example (inside another @Transactional service method):
 * <pre>
 * auditService.log(currentUser.getId(), AuditAction.APPROVE, "expenses", expense.getId(),
 *                  "PENDING", "APPROVED", request.getRemoteAddr());
 * </pre>
 * Because it joins the caller's transaction, the audit row is saved together with
 * the change, or rolled back together with it.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    /**
     * Inserts one audit_log row.
     *
     * @param userId    the logged-in user, or null (for example a failed login)
     * @param action    CREATE, UPDATE, DELETE, APPROVE, REJECT, LOGIN or LOGOUT
     * @param tableName the table that was changed, e.g. "expenses"
     * @param recordId  id of the changed row, or null
     * @param oldValue  value before the change, or null
     * @param newValue  value after the change, or null
     * @param ipAddress request.getRemoteAddr()
     * @return the saved row (with its new id and the time set by MySQL)
     */
    @Transactional
    public AuditLog log(Integer userId, AuditAction action, String tableName, Integer recordId,
                        String oldValue, String newValue, String ipAddress) {
        if (action == null) {
            throw new IllegalArgumentException("action is required");
        }
        AuditLog entry = new AuditLog();
        // getReferenceById does not run a SELECT: it only sets user_id
        entry.setUser(userId == null ? null : userRepository.getReferenceById(userId));
        entry.setAction(action);
        entry.setTableName(tableName);
        entry.setRecordId(recordId);
        entry.setOldValue(oldValue);
        entry.setNewValue(newValue);
        entry.setIpAddress(ipAddress);
        return auditLogRepository.save(entry);
    }

    /** Same as above with the action as text, e.g. "APPROVE". */
    @Transactional
    public AuditLog log(Integer userId, String action, String tableName, Integer recordId,
                        String oldValue, String newValue, String ipAddress) {
        if (action == null) {
            throw new IllegalArgumentException("action is required");
        }
        return log(userId, AuditAction.valueOf(action.trim().toUpperCase()), tableName, recordId,
                oldValue, newValue, ipAddress);
    }
}
