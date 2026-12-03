package com.demosacco.db_handlers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DatabaseOperationsHikari
{
    public static void dbInsert()
    {}

    public static void dbFetch()
    {}

    public static Map<Integer, Map<String, Object>> runDbQuery(String sql, List<Object> sqlParams) throws SQLException, Exception
    {
        Connection connection = DatabaseConnectionsHikari.getDbDataSource().getConnection();
        ResultSet resultSet = null;
        Map<Integer, Map<String, Object>> result = new HashMap<>();
        Integer updateCount = 0;
        try
        {
            connection.setAutoCommit(false);
            PreparedStatement pstmt = connection.prepareStatement(sql, ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
            for (int i = 0; i < sqlParams.size(); i++)
            {
                pstmt.setObject(i + 1, sqlParams.get(i));
            }
            boolean hasResultSet = pstmt.execute();
            if (hasResultSet)
            {
                resultSet = pstmt.getResultSet();
                result = DatabaseResultsProcessors.resultSetMapper(resultSet, connection);
            }
            else
            {
                updateCount = pstmt.getUpdateCount();
                Map<String, Object> resultDescpription = new HashMap<>();
                resultDescpription.put("status", "insert query successful. " + "INSERT:" + updateCount);
                result.put(1, resultDescpription);
            }
            connection.commit();
        }
        catch (SQLException e)
        {
            connection.rollback();
            e.printStackTrace();
        }
        finally
        {
            if (resultSet != null)
            {
                resultSet.close();
            }
            connection.close();
        }

        return result;
    }
    
}
