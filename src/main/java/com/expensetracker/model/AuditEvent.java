package com.expensetracker.model;

import java.time.LocalDateTime;

/**
 * One row of the audit log. Used for security-sensitive events
 * (logins, registrations, password resets, admin toggles).
 *
 * userId is Integer (not int) because some events have no known user
 * - notably a failed login against a username that does not exist.
 */
public class AuditEvent {

    private long auditId;
    private Integer userId;     // nullable
    private String action;      // short code: LOGIN_OK, LOGIN_FAIL, REGISTER, ...
    private String detail;      // free-form context
    private LocalDateTime occurredAt;

    public AuditEvent() {}

    public AuditEvent(Integer userId, String action, String detail) {
        this.userId = userId;
        this.action = action;
        this.detail = detail;
    }

    public long getAuditId()            { return auditId; }
    public void setAuditId(long v)      { this.auditId = v; }
    public Integer getUserId()          { return userId; }
    public void setUserId(Integer v)    { this.userId = v; }
    public String getAction()           { return action; }
    public void setAction(String v)     { this.action = v; }
    public String getDetail()           { return detail; }
    public void setDetail(String v)     { this.detail = v; }
    public LocalDateTime getOccurredAt(){ return occurredAt; }
    public void setOccurredAt(LocalDateTime v) { this.occurredAt = v; }
}
