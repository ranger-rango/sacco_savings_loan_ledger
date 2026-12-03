package com.demosacco.rest_handlers.loans;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.CreateAccount;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Records a PENDING loan application; the ProcessLoans job approves (and disburses) or rejects it.
 * The loan account is also opened in the accounts table so ledger postings to it have an account row.
 */
@EndpointProps (prefixPath = "/loan-application", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER"})
public class ApplyLoan implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, createLoan(requestBody));
    }

    public static Map<String, Object> createLoan(HashMap<String, String> requestBody) throws Exception
    {
        int memberNo = Validators.requirePositiveInt(requestBody, "member_no");
        String productId = Validators.requireText(requestBody, "product_id").toUpperCase();
        BigDecimal loanAmount = Validators.requireAmount(requestBody, "loan_amount");
        int loanTermInMonths = Validators.requirePositiveInt(requestBody, "loan_term_in_months");

        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            Map<String, Object> product = DatabaseOperationsHikari.runDbQuery(connection,
                "SELECT term_in_months FROM loan_products WHERE product_id = ?", List.of(productId)).get(1);
            if (product == null)
            {
                throw new ApiException(404, "Loan product " + productId + " not found");
            }
            int maxTerm = ((Number) product.get("term_in_months")).intValue();
            if (loanTermInMonths > maxTerm)
            {
                throw new ApiException(400, "loan_term_in_months cannot exceed " + maxTerm + " for product " + productId);
            }
            Map<String, Object> pending = DatabaseOperationsHikari.runDbQuery(connection,
                "SELECT EXISTS (SELECT 1 FROM loans WHERE member_no = ? AND loan_status IN ('PENDING', 'ACTIVE')) AS has_open",
                List.of(memberNo)).get(1);
            if (Boolean.TRUE.equals(pending.get("has_open")))
            {
                throw new ApiException(409, "Member already has a pending or active loan");
            }

            String accountCode = AccountCodes.LOAN.getCode();
            String loanAccountNo = CreateAccount.newAccountNumber(connection, accountCode, memberNo);
            String sql = """
                    INSERT INTO loans (loan_id, product_id, member_no, loan_account_no, loan_amount, loan_balance, loan_status, loan_classification, locked_collateral_share_capital, loan_term_in_months, date_created, date_modified)
                    VALUES ((SELECT account_id FROM account_types WHERE account_code = ?),
                    ?, ?, ?, ?, 0.00, 'PENDING', 'UNCLASSIFIED', 0.00, ?, NOW(), NOW());
                    """;
            DatabaseOperationsHikari.runDbQuery(connection, sql,
                List.of(accountCode, productId, memberNo, loanAccountNo, loanAmount, loanTermInMonths));
            CreateAccount.insertMemberAccount(connection, memberNo, accountCode, loanAccountNo);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("loan_account_no", loanAccountNo);
            response.put("loan_status", "PENDING");
            response.put("loan_amount", loanAmount);
            response.put("loan_term_in_months", loanTermInMonths);
            return response;
        });
    }
}
