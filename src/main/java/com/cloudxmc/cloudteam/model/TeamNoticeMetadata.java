package com.cloudxmc.cloudteam.model;

/** 公告独立元数据；不随改队名、转让队长、签到或日志清理而变化。 */
public record TeamNoticeMetadata(String author, long updatedAt) {
    public static TeamNoticeMetadata empty() { return new TeamNoticeMetadata("", 0L); }
}
