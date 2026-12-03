package com.demosacco.rest_handlers.loans;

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

@EndpointProps (prefixPath = "/get-loan-schedule", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetLoanSchedule implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, fetchLoanSchedule(requestBody));
    }

    /**
     * principal_amount / interest_amount are what is still owed on each installment; total_installment is the
     * originally scheduled installment.
     */
    public static String fetchLoanSchedule(HashMap<String, String> requestBody) throws Exception
    {
        int memberNo = Validators.requirePositiveInt(requestBody, "member_no");
        String loanAccountNumber = Validators.requireText(requestBody, "loan_account_no");
        Map<Integer, Map<String, Object>> owner = DatabaseOperationsHikari.runDbQuery(
            "SELECT 1 AS found FROM loans WHERE loan_account_no = ? AND member_no = ?", List.of(loanAccountNumber, memberNo));
        if (owner.isEmpty())
        {
            throw new ApiException(404, "Loan " + loanAccountNumber + " not found for member " + memberNo);
        }
        String sql = """
                SELECT installment_id, loan_account_no, due_date, interest_amount, principal_amount, total_installment, status
                FROM loans_schedule
                WHERE loan_account_no = ?
                ORDER BY due_date, id
                """;
        Map<Integer, Map<String, Object>> results = DatabaseOperationsHikari.runDbQuery(sql, List.of(loanAccountNumber));
        return DatabaseResultsProcessors.processResultsToJson(results);
    }
}
