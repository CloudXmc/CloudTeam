package com.cloudxmc.cloudteam.storage;

import java.sql.SQLException;

/** 可预期的领取拒绝，不作为数据库故障向玩家报告。 */
public final class TaskEligibilityException extends SQLException {
    public enum Reason { NOT_IN_TEAM, WRONG_PROFESSION, DAILY_COMPLETED }
    private final Reason reason;
    public TaskEligibilityException(Reason reason) { super(reason.name()); this.reason = reason; }
    public Reason reason() { return reason; }
}
