package com.cloudxmc.cloudteam.gui;

/** 异步按钮操作的会话/页面快照；不持有 Player、Inventory 或任务。 */
public record MenuOperationGuard(PlayerMenuState state, long requestTicket) {
    public static MenuOperationGuard capture(PlayerMenuState state) {
        // 提交期间旧 holder 失效，连点不会重复提交；关闭或新导航会再次改变代次。
        return new MenuOperationGuard(state, state.requests().begin());
    }

    public boolean sameSession(PlayerMenuState current) { return current == state; }

    /** 业务提交后的刷新仍执行，只有原页面能接收自动导航或临时选项清理。 */
    public boolean currentPage() { return state.requests().accepts(requestTicket); }
}
