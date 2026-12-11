package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

//Reads the fictional sample feed records loaded from seed.sql.
public class MockFeedDAO {

    public Map<String, String> getSamples(String sourceName) throws SQLException {
        Map<String, String> samples = new LinkedHashMap<>();
        String sql = "SELECT label, payload FROM mock_partner_feeds WHERE source_name = ? ORDER BY feed_id";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sourceName);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    samples.put(result.getString("label"), result.getString("payload"));
                }
            }
        }
        return samples;
    }

    public List<String> getLabels(String sourceName) throws SQLException {
        return new ArrayList<>(getSamples(sourceName).keySet());
    }
}
