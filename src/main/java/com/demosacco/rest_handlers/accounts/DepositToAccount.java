package com.demosacco.rest_handlers.accounts;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Deposits cash into a member's savings, shares or fixed-deposit account:
 * debit the incoming bank clearing account, credit the member account, and update both balances, in one transaction.
 */
@EndpointProps (prefixPath = "/deposit", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class DepositToAccount implements HttpHandler
{
    private static final Set<String> DEPOSITABLE_ACCOUNT_TYPES = Set.of("SAVINGS", "SHARES", "DEPOSIT");

    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, processDeposit(requestBody));
    }

    public static Map<String, Object> processDeposit(HashMap<String, String> requestBody) throws Exception
    {
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String transactionReference = Validators.requireText(requestBody, "transaction_reference");
        String accountNumber = Validators.requireText(requestBody, "account_no");
        BigDecimal amount = Validators.requireAmount(requestBody, "amount");

        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            Map<String, Object> account = GetAccounts.requireMemberAccount(connection, memberNumber, accountNumber);
            String accountType = String.valueOf(account.get("account_type"));
            if (!DEPOSITABLE_ACCOUNT_TYPES.contains(accountType))
            {
                throw new ApiException(400, "Deposits are not allowed into a " + accountType + " account");
            }
            WriteLedger.claimTransactionReference(connection, transactionReference);
            String clearingAccountNumber = GetAccounts.getBankClearingAccountIncoming(connection);
            String transactionId = WriteLedger.writeTransaction(connection, transactionReference, "DEPOSIT",
                clearingAccountNumber, accountNumber, amount);

            Map<String, Object> updated = GetAccounts.requireMemberAccount(connection, memberNumber, accountNumber);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("transaction_id", transactionId);
            response.put("transaction_reference", transactionReference);
            response.put("account_no", accountNumber);
            response.put("amount", amount);
            response.put("available_balance", updated.get("available_balance"));
            return response;
        });
    }
}
