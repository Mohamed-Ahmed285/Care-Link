package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.ReliefEvent;

import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ReliefEventPublisher {
    private final DispatchDAO dispatchDAO;
    private final CopyOnWriteArrayList<ReliefEventListener> listeners = new CopyOnWriteArrayList<>();

    public ReliefEventPublisher(DispatchDAO dispatchDAO) {
        this.dispatchDAO = dispatchDAO;
    }

    public void subscribe(ReliefEventListener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    public void unsubscribe(ReliefEventListener listener) {
        listeners.remove(listener);
    }

    public void publish(String eventType, String aggregateType, int aggregateId, String payload)
            throws SQLException {
        dispatchDAO.insertReliefEvent(eventType, aggregateType, aggregateId, payload);
        ReliefEvent event = new ReliefEvent(0, eventType, aggregateType, aggregateId, payload, null);
        for (ReliefEventListener listener : listeners) {
            listener.onReliefEvent(event);
        }
    }
}
