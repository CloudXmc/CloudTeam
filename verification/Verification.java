import com.cloudxmc.cloudbank.model.BankAccount;
import com.cloudxmc.cloudbank.model.TransactionType;
import com.cloudxmc.cloudbank.util.NumberUtil;
import com.cloudxmc.cloudbank.util.ProgressBarUtil;
import com.cloudxmc.cloudbank.service.TransactionLockService;
import com.cloudxmc.cloudbank.service.CardFraudAuditService;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class Verification {

    public static void main(String[] args) {
        amountParsing();
        accountLogic();
        transactionHistory();
        progressBars();
        concurrentWithdrawalLock();
        duplicateCardFreeze();
        System.out.println("Verification OK");
    }

    private static void amountParsing() {
        assertAmount("10万", 100_000L);
        assertAmount("1.5w", 15_000L);
        assertAmount("2k", 2_000L);
        if (NumberUtil.parseAmount("0").isPresent()
                || NumberUtil.parseAmount("-1").isPresent()
                || NumberUtil.parseAmount("abc").isPresent()) {
            throw new AssertionError("非法金额未被拒绝");
        }
    }

    private static void accountLogic() {
        BankAccount account = new BankAccount(UUID.randomUUID(), "Tester");
        if (account.deposit(6_000_000L, 5_000_000L) != 5_000_000L) {
            throw new AssertionError("存款上限失效");
        }
        if (account.withdraw(300_000L) != 300_000L || account.balance() != 4_700_000L) {
            throw new AssertionError("取款计算错误");
        }

        LocalDate dayOne = LocalDate.of(2026, 11, 10);
        long quota = account.ensureWithdrawalDay(dayOne, 500_000L, 500_000L);
        account.addWithdrawalUsed(200_000L);
        long sameQuota = account.ensureWithdrawalDay(dayOne, 1_000_000L, 1_000_000L);
        if (quota != 500_000L || sameQuota != quota || account.withdrawalRemaining() != 300_000L) {
            throw new AssertionError("同日取款额度被重抽");
        }

        long nextQuota = account.ensureWithdrawalDay(dayOne.plusDays(1), 700_000L, 700_000L);
        if (nextQuota != 700_000L || account.withdrawalUsed() != 0L) {
            throw new AssertionError("跨日取款额度未重置");
        }

        account.addAccruedInterest(12_345L);
        account.consumeAccruedInterest(10_000L);
        if (account.accruedInterest() != 2_345L) {
            throw new AssertionError("待领取利息计算错误");
        }

        for (int index = 0; index < 25; index++) {
            account.recordTransaction(TransactionType.DEPOSIT, index + 1L, account.balance());
        }
        if (account.transactions().size() != BankAccount.MAX_TRANSACTION_RECORDS) {
            throw new AssertionError("交易记录数量上限失效");
        }
        if (account.transactions().get(0).amount() != 25L) {
            throw new AssertionError("交易记录顺序错误");
        }
    }

    private static void transactionHistory() {
        BankAccount account = new BankAccount(UUID.randomUUID(), "History");
        account.recordTransaction(TransactionType.INTEREST, 500L, 100_000L);
        account.recordTransaction(TransactionType.WITHDRAW, 1_000L, 99_000L);
        if (account.snapshot().transactions().size() != 2) {
            throw new AssertionError("交易记录快照丢失");
        }
        if (account.cardCreated() || !account.createCard(123L, "CB-TEST-001")
                || !account.cardCreated() || account.createCard(456L, "CB-TEST-002")) {
            throw new AssertionError("银行卡创办状态错误");
        }
    }

    private static void progressBars() {
        if (ProgressBarUtil.percent(5_000_000L, 5_000_000L) != 100
                || ProgressBarUtil.percent(0L, 5_000_000L) != 0
                || ProgressBarUtil.percent(1L, 0L) != 0) {
            throw new AssertionError("进度百分比计算错误");
        }
    }

    private static void concurrentWithdrawalLock() {
        BankAccount account = new BankAccount(UUID.randomUUID(), "Concurrent");
        account.deposit(1_000L, 1_000L);
        TransactionLockService locks = new TransactionLockService();
        AtomicInteger accepted = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int index = 0; index < 24; index++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                }
                locks.withLock(account.uniqueId(), () -> {
                    if (account.withdraw(100L) == 100L) {
                        accepted.incrementAndGet();
                    }
                    return null;
                });
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        threads.forEach(thread -> {
            try {
                thread.join();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        if (accepted.get() != 10 || account.balance() != 0L) {
            throw new AssertionError("并发锁未能阻止超额取款");
        }
    }

    private static void duplicateCardFreeze() {
        BankAccount first = new BankAccount(UUID.randomUUID(), "First");
        BankAccount second = new BankAccount(UUID.randomUUID(), "Second");
        first.createCard(1L, "CB-DUPLICATE");
        second.createCard(2L, "CB-DUPLICATE");
        var changed = new CardFraudAuditService().audit(List.of(first, second));
        if (changed.size() != 2 || !first.cardFrozen() || !second.cardFrozen()
                || !first.creditBlacklisted() || !second.creditBlacklisted()) {
            throw new AssertionError("重复银行卡冻结/失信逻辑失败");
        }
    }

    private static void assertAmount(String input, long expected) {
        long actual = NumberUtil.parseAmount(input).orElseThrow(
                () -> new AssertionError("无法解析：" + input));
        if (actual != expected) {
            throw new AssertionError(input + " 预期 " + expected + "，实际 " + actual);
        }
    }
}
