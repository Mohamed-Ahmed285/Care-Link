package com.example.carelink;

import com.example.carelink.database.DatabaseInitializer;
import com.example.carelink.model.Account;
import com.example.carelink.service.AccountService;

import java.nio.file.Path;
import java.sql.SQLException;

final class TestDatabase {

    private TestDatabase() {
    }

    static AppContext init(Path tempDir) {
        Path dbFile = tempDir.resolve("carelink-test.db");
        System.setProperty("carelink.db.url", "jdbc:sqlite:" + dbFile.toAbsolutePath());
        System.setProperty("carelink.seed.script", DatabaseInitializer.FULL_SEED);
        DatabaseInitializer.initialize();
        return new AppContext();
    }

    static Account loginSeeded(AccountService accountService, String email, String password) throws SQLException {
        Account account = accountService.login(email, password);
        if (account == null) {
            throw new IllegalStateException("Expected seeded account not found: " + email);
        }
        return account;
    }
}
