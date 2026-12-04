package et.epl.service;

import et.epl.dto.AuditFilter;
import et.epl.entity.AuditLog;
import et.epl.entity.User;
import et.epl.repository.AuditLogRepository;
import et.epl.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * READ-ONLY access to audit_log for admin/audit-log: filters, paging and CSV export.
 * There is deliberately no method that changes the audit log.
 */
@Service
public class AuditQueryService {

    public static final int PAGE_SIZE = 50;
    public static final int MAX_EXPORT_ROWS = 50_000;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "timestamp").and(Sort.by(Sort.Direction.DESC, "id"));
    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditQueryService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(AuditFilter filter, int page) {
        return auditLogRepository.findAll(spec(filter), PageRequest.of(Math.max(page, 0), PAGE_SIZE, NEWEST_FIRST));
    }

    @Transactional(readOnly = true)
    public List<User> users() {
        return userRepository.findAllByOrderByFullNameAsc();
    }

    @Transactional(readOnly = true)
    public List<String> tableNames() {
        return auditLogRepository.findTableNames();
    }

    /** Writes the filtered rows (newest first, at most 50,000) as CSV for Excel. */
    @Transactional(readOnly = true)
    public void writeCsv(AuditFilter filter, PrintWriter out) {
        List<AuditLog> rows = auditLogRepository.findAll(spec(filter), PageRequest.of(0, MAX_EXPORT_ROWS, NEWEST_FIRST))
                .getContent();
        out.print('﻿');   // BOM: Excel then reads the file as UTF-8 (Amharic names)
        out.print("id,time,user_id,user,action,table,record_id,old_value,new_value,ip_address\r\n");
        for (AuditLog a : rows) {
            User u = a.getUser();
            out.print(String.join(",",
                    csv(a.getId()), csv(a.getTimestamp() == null ? "" : CSV_TIME.format(a.getTimestamp())),
                    csv(u == null ? "" : u.getId()), csv(u == null ? "(unknown / system)" : u.getFullName()),
                    csv(a.getAction()), csv(a.getTableName()), csv(a.getRecordId()),
                    csv(a.getOldValue()), csv(a.getNewValue()), csv(a.getIpAddress())));
            out.print("\r\n");
        }
        out.flush();
    }

    /**
     * One CSV field: always quoted, quotes doubled. A value starting with = + - @ gets a ' in front,
     * so Excel does not run it as a formula (CSV injection).
     */
    static String csv(Object value) {
        String s = value == null ? "" : value.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static Specification<AuditLog> spec(AuditFilter f) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (f.getUserId() != null) {
                where.add(cb.equal(root.get("user").get("id"), f.getUserId()));
            }
            if (f.getAction() != null) {
                where.add(cb.equal(root.get("action"), f.getAction()));
            }
            if (f.getTableName() != null && !f.getTableName().isBlank()) {
                where.add(cb.equal(root.get("tableName"), f.getTableName().trim()));
            }
            if (f.getFrom() != null) {
                where.add(cb.greaterThanOrEqualTo(root.get("timestamp"), f.getFrom().atStartOfDay()));
            }
            if (f.getTo() != null) {
                where.add(cb.lessThan(root.get("timestamp"), f.getTo().plusDays(1).atStartOfDay()));
            }
            return cb.and(where.toArray(new Predicate[0]));
        };
    }
}
