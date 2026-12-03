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
    @FunctionalInterface
    public interface TransactionWork<T>
    {
        T run(Connection connection) throws Exception;
    }

    /**
     * Runs a single statement in its own transaction. Any SQL error is rolled back and re-thrown,
     * so callers can tell a failed write from an empty result.
     */
    public static Map<Integer, Map<String, Object>> runDbQuery(String sql, List<Object> sqlParams) throws Exception
    {
        return inTransaction(connection -> runDbQuery(connection, sql, sqlParams));
    }

    /**
     * Runs a statement on a caller-supplied connection without committing, so several statements
     * can share one transaction (see {@link #inTransaction}).
     */
    public static Map<Integer, Map<String, Object>> runDbQuery(Connection connection, String sql, List<Object> sqlParams) throws SQLException
    {
        try (PreparedStatement pstmt = connection.prepareStatement(sql))
        {
            for (int i = 0; i < sqlParams.size(); i++)
            {
                pstmt.setObject(i + 1, sqlParams.get(i));
            }
            boolean hasResultSet = pstmt.execute();
            if (hasResultSet)
            {
                try (ResultSet resultSet = pstmt.getResultSet())
                {
                    return DatabaseResultsProcessors.resultSetMapper(resultSet, connection);
                }
            }
            int updateCount = pstmt.getUpdateCount();
            Map<Integer, Map<String, Object>> result = new HashMap<>();
            Map<String, Object> resultDescription = new HashMap<>();
            resultDescription.put("status", "insert query successful. " + "INSERT:" + updateCount);
            resultDescription.put("update_count", updateCount);
            result.put(1, resultDescription);
            return result;
        }
        catch (com.fasterxml.jackson.core.JsonProcessingException e)
        {
            throw new SQLException(e);
        }
    }

    /**
     * Runs the work in one database transaction: commits if it returns, rolls back and re-throws if it throws.
     */
    public static <T> T inTransaction(TransactionWork<T> work) throws Exception
    {
        try (Connection connection = DatabaseConnectionsHikari.getDbDataSource().getConnection())
        {
            connection.setAutoCommit(false);
            try
            {
                T result = work.run(connection);
                connection.commit();
                return result;
            }
            catch (Exception e)
            {
                connection.rollback();
                throw e;
            }
        }
    }

    public static int updateCount(Map<Integer, Map<String, Object>> result)
    {
        if (result == null || result.get(1) == null || result.get(1).get("update_count") == null)
        {
            return 0;
        }
        return (Integer) result.get(1).get("update_count");
    }
}
