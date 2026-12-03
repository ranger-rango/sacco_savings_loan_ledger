package com.demosacco.rest_handlers.user_access_mgmt.auth;

import java.sql.Connection;
import java.util.List;
// import java.util.Map;
import java.util.Map;

// import com.fasterxml.jackson.databind.ObjectMapper;
import com.demosacco.db_handlers.DatabaseConnectionsHikari;
import com.demosacco.db_handlers.DatabaseOperationsHikari;
// import com.monitoringsystem.db_handlers.DatabaseResultsProcessors;

public class UserRepository
{
    public static String[] lookupUserAttrByApiKey(String authToken)
    {
        String[] userAttr = new String[2];
        // ObjectMapper objectMapper = new ObjectMapper();
        try (Connection connection = DatabaseConnectionsHikari.getDbDataSource().getConnection())
        {
            String sqlQuery = """
                    SELECT su.user_id, rl.role_title
                    FROM user_auth_tokens uat
                    JOIN system_users su ON su.email_address = uat.email_address
                    JOIN roles rl ON rl.role_id = su.role_id
                    WHERE auth_token = ?
                    """;
            List<Object> sqlParams = List.of(authToken);
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sqlQuery, sqlParams).get(1);
            if (resultMap != null && !resultMap.isEmpty())
            {
                userAttr[0] = String.valueOf(resultMap.get("user_id"));
                userAttr[1] = String.valueOf(resultMap.get("role_title"));

                // String jsonString = DatabaseResultsProcessors.processResultsToJson(resultSet);
                // Map<String, Map<String, Object>> resultMap = objectMapper.readValue(jsonString, Map.class);
                // userId = String.valueOf(resultMap.get("1").get("auth_token"));
            }
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return userAttr;
    }
}
