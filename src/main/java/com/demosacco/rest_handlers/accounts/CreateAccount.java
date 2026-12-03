package com.demosacco.rest_handlers.accounts;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

@EndpointProps (prefixPath = "/create-member-account", templatePath = "", httpMethod = "POST", allowedRoles = {"USER"})
public class CreateAccount implements HttpHandler
{
    /** Account types a member can open directly; loan and interest accounts are opened by the loan process. */
    private static final Set<String> MEMBER_OPENABLE_CODES = Set.of(
        AccountCodes.SAVINGS.getCode(), AccountCodes.SHARES.getCode(), AccountCodes.FIXED_DEPOSIT.getCode());

    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, createAccount(requestBody));
    }

    public static Map<String, Object> createAccount(HashMap<String, String> requestBody) throws Exception
    {
        int memberNo = Validators.requirePositiveInt(requestBody, "member_no");
        String accountCode = Validators.requireText(requestBody, "account_code").toUpperCase();
        if (!MEMBER_OPENABLE_CODES.contains(accountCode))
        {
            throw new ApiException(400, "account_code must be one of " + MEMBER_OPENABLE_CODES);
        }
        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            String accountNumber = insertMemberAccount(connection, memberNo, accountCode);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("member_no", memberNo);
            response.put("account_no", accountNumber);
            return response;
        });
    }

    /**
     * Opens a zero-balance account "CODE-MEMBERNO-NNNN" for the member and returns its number.
     * The account number can be given (e.g. for loan accounts) or is generated.
     */
    public static String insertMemberAccount(Connection connection, int memberNo, String accountCode, String accountNumber) throws SQLException
    {
        String sql = """
                INSERT INTO accounts (member_no, account_id, account_no, account_name, available_balance, actual_balance, date_created, date_modified)
                SELECT m.member_no, at.account_id, ?, CONCAT_WS(' ', m.first_name, NULLIF(m.middle_name, ''), m.surname), 0.00, 0.00, NOW(), NOW()
                FROM members m
                JOIN account_types at ON at.account_code = ?
                WHERE m.member_no = ?
                """;
        int inserted = DatabaseOperationsHikari.updateCount(
            DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(accountNumber, accountCode, memberNo)));
        if (inserted != 1)
        {
            throw new ApiException(404, "Member " + memberNo + " not found");
        }
        return accountNumber;
    }

    public static String insertMemberAccount(Connection connection, int memberNo, String accountCode) throws SQLException
    {
        return insertMemberAccount(connection, memberNo, accountCode, newAccountNumber(connection, accountCode, memberNo));
    }

    /** Generates an unused account number of the form CODE-MEMBERNO-NNNN. */
    public static String newAccountNumber(Connection connection, String accountCode, int memberNo) throws SQLException
    {
        for (int attempt = 0; attempt < 20; attempt++)
        {
            String candidate = String.format("%s-%s-%s", accountCode, memberNo, ThreadLocalRandom.current().nextInt(1000, 10000));
            Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection,
                "SELECT EXISTS (SELECT 1 FROM accounts WHERE account_no = ?) OR EXISTS (SELECT 1 FROM loans WHERE loan_account_no = ?) AS taken",
                List.of(candidate, candidate)).get(1);
            if (!Boolean.TRUE.equals(row.get("taken")))
            {
                return candidate;
            }
        }
        throw new ApiException(500, "Could not generate a unique account number");
    }

    /** Opens the default savings and shares accounts for a new member. */
    public static Map<String, String> createDefaultAccounts(Connection connection, int memberNo) throws SQLException
    {
        Map<String, String> accounts = new LinkedHashMap<>();
        accounts.put("savings_account_no", insertMemberAccount(connection, memberNo, AccountCodes.SAVINGS.getCode()));
        accounts.put("shares_account_no", insertMemberAccount(connection, memberNo, AccountCodes.SHARES.getCode()));
        return accounts;
    }
}
