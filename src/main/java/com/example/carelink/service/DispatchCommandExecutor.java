package com.example.carelink.service;

import com.example.carelink.model.Account;

import java.sql.SQLException;

public class DispatchCommandExecutor {
    public Object execute(Account account, DispatchCommand command) throws SQLException {
        if (command == null) {
            throw new IllegalArgumentException("Dispatch command is required.");
        }
        return command.execute(account);
    }

    public Object execute(DispatchCommand command) throws SQLException {
        return execute(null, command);
    }
}
