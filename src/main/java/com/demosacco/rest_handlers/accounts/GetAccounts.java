package com.demosacco.rest_handlers.accounts;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

@EndpointProps (prefixPath = "/get-accounts", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetAccounts implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, getAccounts(requestBody));
    }

    public static String getAccounts(HashMap<String, String> requestBody) throws Exception
    {
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String sql = """
                SELECT a.member_no, a.account_no, a.account_name, a.account_id, at.account_title, at.account_type, at.account_category, a.available_balance, a.actual_balance, a.date_created
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE member_no = ?
                ORDER BY a.id
                """;
        Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, List.of(memberNumber));
        return DatabaseResultsProcessors.processResultsToJson(responseMap);
    }

    /** The member's account with its type, or null if the account does not exist or belongs to someone else. */
    public static Map<String, Object> getAccountDetails(Connection connection, int memberNumber, String accountNumber) throws SQLException
    {
        String sql = """
                SELECT a.member_no, a.account_no, a.account_name, a.account_id, at.account_code, at.account_title, at.account_type, at.account_category, a.available_balance, a.actual_balance, a.date_created
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE a.account_no = ? AND a.member_no = ?
                """;
        return DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(accountNumber, memberNumber)).get(1);
    }

    public static Map<String, Object> requireMemberAccount(Connection connection, int memberNumber, String accountNumber) throws SQLException
    {
        Map<String, Object> account = getAccountDetails(connection, memberNumber, accountNumber);
        if (account == null)
        {
            throw new ApiException(404, "Account " + accountNumber + " not found for member " + memberNumber);
        }
        return account;
    }

    /** The member's first account of the given type (e.g. "SAVINGS"), or "" if none. */
    public static String getAccountNumber(Connection connection, String memberNumber, String accountType) throws SQLException
    {
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE a.member_no = ?::int AND at.account_type = ?::account_type_enum
                ORDER BY a.id ASC
                LIMIT 1;
                """;
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(memberNumber, accountType)).get(1);
        return (row == null) ? "" : String.valueOf(row.get("account_no"));
    }

    private static String getInternalAccount(Connection connection, String accountType) throws SQLException
    {
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE at.account_type = ?::account_type_enum AND a.member_no IS NULL
                ORDER BY a.id ASC
                LIMIT 1
                """;
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(accountType)).get(1);
        if (row == null)
        {
            throw new ApiException(500, "Internal account of type " + accountType + " is not set up");
        }
        return String.valueOf(row.get("account_no"));
    }

    public static String getBankClearingAccountIncoming(Connection connection) throws SQLException
    {
        return getInternalAccount(connection, "BANK_LIABILITY");
    }

    public static String getBankClearingAccountOutgoing(Connection connection) throws SQLException
    {
        return getInternalAccount(connection, "BANK_ASSET");
    }

    public static String getExpenseBankAccount(Connection connection) throws SQLException
    {
        return getInternalAccount(connection, "BANK_EXPENSE");
    }

    public static BigDecimal getShareCapital(Connection connection, String memberNumber) throws SQLException
    {
        String sql = """
                SELECT COALESCE(SUM(a.available_balance), 0) AS share_capital
                FROM accounts a
                JOIN account_types at ON at.account_id = a.account_id
                WHERE a.member_no = ?::int AND at.account_type = 'SHARES';
                """;
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(memberNumber)).get(1);
        return Validators.toMoney(row == null ? null : row.get("share_capital"));
    }

}
