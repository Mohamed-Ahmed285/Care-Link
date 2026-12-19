package com.example.carelink.service;

import com.example.carelink.model.Account;

import java.sql.SQLException;

public interface DispatchCommand {
    Object execute(Account account) throws SQLException;
    String commandName();
}
