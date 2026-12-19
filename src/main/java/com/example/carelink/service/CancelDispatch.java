package com.example.carelink.service;

import com.example.carelink.model.Account;

import java.sql.SQLException;

public class CancelDispatch implements DispatchCommand {
    private final DispatchService dispatchService;
    private final int deliveryId;
    private final String reason;

    public CancelDispatch(DispatchService dispatchService, int deliveryId) {
        this(dispatchService, deliveryId, null);
    }

    public CancelDispatch(DispatchService dispatchService, int deliveryId, String reason) {
        this.dispatchService = dispatchService;
        this.deliveryId = deliveryId;
        this.reason = reason;
    }

    @Override
    public Object execute(Account account) throws SQLException {
        return dispatchService.cancel(account, deliveryId, reason);
    }

    @Override
    public String commandName() {
        return "CANCEL_DISPATCH";
    }
}
