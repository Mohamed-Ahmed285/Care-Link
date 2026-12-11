
package com.example.carelink.service;

import com.example.carelink.model.PartnerIntakeRecord;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Hand-off from partner intake to the request management system.
 *
 * Converts a normalized partner record into a PENDING assistance request.
 */
public interface RequestIntakeGateway {

    /**
     * Saves a request using its own transaction.
     *
     * Kept for compatibility with existing callers.
     */
    int submit(
            PartnerIntakeRecord record,
            int partnerId
    ) throws SQLException;

    /**
     * Saves a request using an existing transaction connection.
     *
     * Implementations can override this method to participate
     * in a larger transaction.
     */
    default int submit(
            Connection connection,
            PartnerIntakeRecord record,
            int partnerId
    ) throws SQLException {

        return submit(record, partnerId);
    }
}
