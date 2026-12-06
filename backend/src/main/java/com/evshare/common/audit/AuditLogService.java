package com.evshare.common.audit;

import com.evshare.common.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes {@code admin_audit_logs} rows (BR-ADM-01) in the caller's transaction, so an admin
 * action and its audit entry commit or roll back together. Append-only.
 */
@Service
public class AuditLogService {

    private final JdbcTemplate jdbc;

    AuditLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param actorUserId null for system actions (e.g. admin bootstrap)
     * @param action      upper-case code such as {@code USER_SUSPENDED}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long actorUserId, String action, String targetType, Long targetId, String reason,
                       String ipAddress) {
        jdbc.update("""
                INSERT INTO admin_audit_logs (actor_user_id, action, target_type, target_id, reason, request_id, ip_address)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                actorUserId, action, targetType, targetId, reason, MDC.get(RequestIdFilter.MDC_KEY), ipAddress);
    }
}
