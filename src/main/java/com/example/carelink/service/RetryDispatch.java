package com.example.carelink.service;

import com.example.carelink.model.Account;

import java.sql.SQLException;

public class RetryDispatch implements DispatchCommand {
    private final DispatchService dispatchService;
    private final int deliveryId;

    public RetryDispatch(DispatchService dispatchService, int deliveryId) {
        this.dispatchService = dispatchService;
        this.deliveryId = deliveryId;
    }

    @Override
    public Object execute(Account account) throws SQLException {
        return dispatchService.retry(account, deliveryId);
    }

    @Override
    public String commandName() {
        return "RETRY_DISPATCH";
    }
}
