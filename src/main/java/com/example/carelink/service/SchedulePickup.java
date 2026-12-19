package com.example.carelink.service;

import com.example.carelink.model.Account;

import java.sql.SQLException;

public class SchedulePickup implements DispatchCommand {
    private final DispatchService dispatchService;
    private final int allocationId;
    private final Integer volunteerId;
    private final String from;
    private final String to;

    public SchedulePickup(DispatchService dispatchService, int allocationId) {
        this(dispatchService, allocationId, null, null, null);
    }

    public SchedulePickup(DispatchService dispatchService, int allocationId,
                          Integer volunteerId, String from, String to) {
        this.dispatchService = dispatchService;
        this.allocationId = allocationId;
        this.volunteerId = volunteerId;
        this.from = from;
        this.to = to;
    }

    @Override
    public Object execute(Account account) throws SQLException {
        if (volunteerId == null) {
            return dispatchService.schedule(account, allocationId);
        }
        return dispatchService.schedule(account, allocationId, volunteerId, from, to);
    }

    @Override
    public String commandName() {
        return "SCHEDULE_PICKUP";
    }
}
