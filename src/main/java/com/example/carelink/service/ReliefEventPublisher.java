package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.ReliefEvent;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CopyOnWriteArrayList;

public class ReliefEventPublisher {
    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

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
        int eventId = dispatchDAO.insertReliefEvent(eventType, aggregateType, aggregateId, payload);
        String now = LocalDateTime.now().format(TIMESTAMP_FORMAT);
        ReliefEvent event = new ReliefEvent(eventId, eventType, aggregateType, aggregateId, payload, now);
        for (ReliefEventListener listener : listeners) {
            listener.onReliefEvent(event);
        }
    }
}
