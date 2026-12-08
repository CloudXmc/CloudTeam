import com.cloudxmc.cloudbank.model.BankAccount;
import com.cloudxmc.cloudbank.model.TransactionType;
import com.cloudxmc.cloudbank.storage.CardDatabaseStorage;

import java.io.File;
import java.nio.file.Files;
import java.util.UUID;

public final class SqliteVerification {

    public static void main(String[] args) throws Exception {
        File directory = Files.createTempDirectory("cloudbank-sqlite-test").toFile();
        File database = new File(directory, "card.db");
        UUID uniqueId = UUID.randomUUID();
        BankAccount original = new BankAccount(uniqueId, "SqliteTester");
        original.deposit(1_234_567L, 5_000_000L);
        original.createCard(123L, "CB-TEST-123456");
        original.freezeCard("duplicate-card-number", 456L);
        original.recordTransaction(TransactionType.DEPOSIT, 1_234_567L, 1_234_567L);

        CardDatabaseStorage storage = new CardDatabaseStorage();
        storage.save(database, original.snapshot());
        BankAccount loaded = storage.load(database);
        if (loaded == null
                || loaded.balance() != 1_234_567L
                || !"CB-TEST-123456".equals(loaded.cardNumber())
                || !loaded.cardFrozen()
                || !loaded.creditBlacklisted()
                || loaded.transactions().size() != 1) {
            throw new AssertionError("SQLite 银行卡数据往返失败");
        }
        System.out.println("SQLite OK");
    }
}
