package com.demosacco.rest_handlers.loans;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.GetAccounts;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/loan-repayment", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER"})
public class RepayLoan implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = repayLoan(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String repayLoan(HashMap<String, String> requestBody) throws Exception
    {
        String loanAccountNumber = requestBody.get("account_no");
        Double transactionAmount = Double.parseDouble(requestBody.get("amount"));
        HashMap<String, String> responseMap = new HashMap<>();
        String transactionReference = requestBody.get("transaction_reference");
        String transactionCategory = requestBody.get("transaction_category");
        String memberNumber = requestBody.get("member_no");
        String srcAccount = requestBody.get("source_account");
        String sourceAccount = (srcAccount != null && !srcAccount.isEmpty()) ? srcAccount : null;
        String debittingAccountNumber = (sourceAccount != null) ? sourceAccount : GetAccounts.getBankClearingAccountIncoming();
        if (isLoanStatusActive(loanAccountNumber))
        {
            transactionAmount = payPenalties(loanAccountNumber, transactionAmount, debittingAccountNumber, transactionReference, transactionCategory);
            while (transactionAmount > 0)
            {
                transactionAmount = payLoanInstallment(memberNumber, loanAccountNumber, transactionAmount, debittingAccountNumber, transactionReference, transactionCategory);
            }
            responseMap.put("status", "SUCCESS");
        }
        else
        {
            responseMap.put("status", "ERROR");
            responseMap.put("err_msg", "LOAN IS NOT ACTIVE");
        }
        ObjectMapper mapper = new ObjectMapper();
        return mapper.writeValueAsString(responseMap);
    }

    public static Double payPenalties(String loanAccountNumber, Double transactionAmount, String debittingAccountNumber, String transactionReference, String transactionCategory)
    {
        String sql = """
                SELECT p.penalty_id, p.installment_id, p.amount, p.status
                FROM penalties p
                JOIN loans_schedule ls ON ls.installment_id = p.installment_id
                WHERE (status = 'PENDING' OR status = 'PARTIAL') AND ls.loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        Double[] amountAfterPenaltyWrapper = { transactionAmount };
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            resultsMap.forEach((key, value) -> 
                {
                    Map<String, Object> penalty = value;
                    String status = "PENDING";
                    Double penaltyAmount = (Double) penalty.get("amount");
                    Double availablePenaltyAmount;
                    if (amountAfterPenaltyWrapper[0] > penaltyAmount && amountAfterPenaltyWrapper[0] > 0)
                    {
                        availablePenaltyAmount = penaltyAmount;
                        status = "PAID";
                    }
                    else if (amountAfterPenaltyWrapper[0] < penaltyAmount && amountAfterPenaltyWrapper[0] > 0)
                    {
                        availablePenaltyAmount = amountAfterPenaltyWrapper[0];
                        status = "PARTIAL";
                    }
                    else
                    {
                        availablePenaltyAmount = 0.00;
                    }
                    // pay the penalty 
                    HashMap<String, String> debitBankTransaction = new HashMap<>()
                    {{
                        put("transaction_reference", transactionReference);
                        put("account_number", debittingAccountNumber);
                        put("transaction_category", "PENALTY");
                        put("debit_amount", String.valueOf(availablePenaltyAmount));
                        put("credit_amount", String.valueOf(0.00));
                    }};

                    HashMap<String, String> creditLoanTransaction = new HashMap<>()
                    {{
                        put("transaction_reference", transactionReference);
                        put("account_number", GetAccounts.getExpenseBankAccount());
                        put("transaction_category", "PENALTY");
                        put("debit_amount", String.valueOf(0.00));
                        put("credit_amount", String.valueOf(availablePenaltyAmount));
                    }};
                    Integer transactionCount = 0;
                    if (availablePenaltyAmount > 0)
                    {
                        try
                        {
                            String strWriteTransaction = WriteLedger.writeTransaction(debitBankTransaction, creditLoanTransaction);
                            ObjectMapper objectMapper = new ObjectMapper();
                            JsonNode jsonNode = objectMapper.readTree(strWriteTransaction);
                            String writeStatus = jsonNode.get("status").asText();
                            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
                        }
                        catch (Exception e)
                        {
                            e.printStackTrace();
                        }
                    }
                    if (transactionCount > 0)
                    {
                        amountAfterPenaltyWrapper[0] -= availablePenaltyAmount;
                        String updatePenaltiesSql = """
                                UPDATE penalties
                                SET
                                    status = ?,
                                    date_modified = NOW()
                                WHERE penalty_id = ?
                                """;
                        List<Object> updatePenaltiesSqlParams = List.of(status, String.valueOf(penalty.get("penalty_id")));
                        tryUpdatePenalty(updatePenaltiesSql, updatePenaltiesSqlParams);
                    }

                }
            );
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return amountAfterPenaltyWrapper[0];
    }
    
    public static boolean tryUpdatePenalty(String sql, List<Object> sqlParams)
    {
        Integer updateCount = 0;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> resultMap = resultsMap.get(1);
            String updateStatus = String.valueOf(resultMap.get("status"));
            updateCount = Integer.parseInt(updateStatus.substring(updateStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (updateCount > 1);
    }

    public static Double payLoanInstallment(String memberNumber, String loanAccountNumber, Double transactionAmount, String debittingAccountNumber, String transactionReference, String transactionCategory)
    {
        Double[] availableAmount = { transactionAmount };
        String interestAccountCode = AccountCodes.INTEREST_ACCOUNT.getCode();
        String interestAccount = interestAccountCode + ":" + loanAccountNumber;
        String sql = """
                SELECT installment_id, loan_account_no, principal_amount, interest_amount, total_installment, status
                FROM loans_schedule
                WHERE loan_account_no = ? AND (status = 'PENDING' OR status = 'PARTIAL' OR status = 'OVERDUE')
                ORDER BY due_date ASC
                LIMIT 1;
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        Double interestAmount = 0.00;
        Double principalAmount = 0.00;
        // Double totalInstallment = 0.00;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            if (resultsMap != null && !resultsMap.isEmpty())
            {
                Map<String, Object> installmentMap = resultsMap.get(1);
                interestAmount = (Double) installmentMap.get("interest_amount");
                principalAmount = (Double) installmentMap.get("principal_amount");
                // totalInstallment = (Double) installmentMap.get("total_installment");
                if (availableAmount[0] > 0.00)
                {
                    Double utilInstallmentAmount = (availableAmount[0] < interestAmount) ? availableAmount[0] : interestAmount;
                    if (payInterest(interestAccount, utilInstallmentAmount, debittingAccountNumber, transactionReference, transactionCategory))
                    {
                        availableAmount[0] -= utilInstallmentAmount;
                        tryUpdateInterest(String.valueOf(installmentMap.get("installment_id")), utilInstallmentAmount);
                    }
                }

                if (availableAmount[0] > 0.00)
                {
                    Double utilPrincipalAmount = (availableAmount[0] < principalAmount) ? availableAmount[0] : principalAmount;
                    if (payPrinciple(loanAccountNumber, utilPrincipalAmount, debittingAccountNumber, transactionReference, transactionCategory))
                    {
                        availableAmount[0] -= utilPrincipalAmount;
                        tryUpdatePrincipal(String.valueOf(installmentMap.get("installment_id")), utilPrincipalAmount);
                        tryUpdateLoans(loanAccountNumber, utilPrincipalAmount);
                    } 
                }
            }
            else
            {
                if (availableAmount[0] > 0)
                {
                    depositToSavings(memberNumber, availableAmount[0], debittingAccountNumber, transactionReference, transactionCategory);
                }
            }
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        return availableAmount[0];
    }

    public static boolean payInterest(String interestAccountNumber, Double interestAmount, String debittingAccountNumber, String transactionReference, String transactionCategory)
    {
        HashMap<String, String> debitBankTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", debittingAccountNumber);
            put("transaction_category", "LOAN_INTEREST");
            put("debit_amount", String.valueOf(interestAmount));
            put("credit_amount", String.valueOf(0.00));
        }};
        // credit the penaltyaccount
        HashMap<String, String> creditLoanTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", interestAccountNumber);
            put("transaction_category", "LOAN_INTEREST");
            put("debit_amount", String.valueOf(0.00));
            put("credit_amount", String.valueOf(interestAmount));
        }};
        Integer transactionCount = 0;
        try
        {
            String strWriteTransaction = WriteLedger.writeTransaction(debitBankTransaction, creditLoanTransaction);
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(strWriteTransaction);
            String writeStatus = jsonNode.get("status").asText();
            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean tryUpdateInterest(String installmentId, Double interestPaid)
    {
        // String status = (interestBalance > 0) ? "PARTIAL" : "PAID";
        String status = "PARTIAL";
        String sql = """
                UPDATE loans_schedule
                SET
                    interest_amount = CASE 
                            WHEN interest_amount > ? THEN interest_amount - ?
                            ELSE 0.00
                        END,
                    status = ?,
                    date_modified = NOW()
                WHERE installment_id = ?
                """;
        List<Object> sqlParams = List.of(interestPaid, interestPaid, status, installmentId);
        Integer transactionCount = 0;
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            String queryStatus = String.valueOf(resultMap.get("status"));
            transactionCount = Integer.parseInt(queryStatus.substring(queryStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean payPrinciple(String loanAccountNumber, Double principalAmount, String debittingAccountNumber, String transactionReference, String transactionCategory)
    {
        HashMap<String, String> debitBankTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", debittingAccountNumber);
            put("transaction_category", "LOAN_REPAYMENT");
            put("debit_amount", String.valueOf(principalAmount));
            put("credit_amount", String.valueOf(0.00));
        }};
        HashMap<String, String> creditLoanTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", loanAccountNumber);
            put("transaction_category", "LOAN_REPAYMENT");
            put("debit_amount", String.valueOf(0.00));
            put("credit_amount", String.valueOf(principalAmount));
        }};
        Integer transactionCount = 0;
        try
        {
            String strWriteTransaction = WriteLedger.writeTransaction(debitBankTransaction, creditLoanTransaction);
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(strWriteTransaction);
            String writeStatus = jsonNode.get("status").asText();
            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean tryUpdatePrincipal(String installmentId, Double principalPaid)
    {
        String sql = """
                UPDATE loans_schedule
                SET
                    principal_amount = CASE
                            WHEN principal_amount > ? THEN principal_amount - ?
                            ELSE 0.00
                        END,
                    status = CASE
                            WHEN principal_amount > ? THEN 'PARTIAL'
                            ELSE 'PAID'
                        END,
                    date_modified = NOW()
                WHERE installment_id = ?;
                """;
        List<Object> sqlParams = List.of(principalPaid, principalPaid, principalPaid, installmentId);
        Integer transactionCount = 0;
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            String queryStatus = String.valueOf(resultMap.get("status"));
            transactionCount = Integer.parseInt(queryStatus.substring(queryStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean tryUpdateLoans(String loanAccountNumber, Double utilPrincipalAmount)
    {
        String sql = """
                UPDATE loans
                SET
                    loan_balance = CASE
                        WHEN loan_balance > ? THEN loan_balance - ?
                        ELSE 0.00
                    END,
                    loan_status = CASE 
                        WHEN loan_balance > ? THEN loan_status 
                        ELSE 'CLOSED' 
                    END,
                    date_modified = NOW()
                WHERE loan_account_no = ?;
                """;
        List<Object> sqlParams = List.of(utilPrincipalAmount, utilPrincipalAmount, loanAccountNumber);
        Integer transactionCount = 0;
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            String queryStatus = String.valueOf(resultMap.get("status"));
            transactionCount = Integer.parseInt(queryStatus.substring(queryStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean depositToSavings(String memberNumber, Double extraAmount, String debittingAccountNumber, String transactionReference, String transactionCategory)
    {
        String savingsAccountNumber = "";
        try
        {
            savingsAccountNumber = GetAccounts.getAccountNumber(memberNumber, "SAVINGS");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        HashMap<String, String> debitBankTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", debittingAccountNumber);
            put("transaction_category", transactionCategory);
            put("debit_amount", String.valueOf(extraAmount));
            put("credit_amount", String.valueOf(0.00));
        }};
        HashMap<String, String> creditLoanTransaction = new HashMap<>();
        creditLoanTransaction.put("transaction_reference", transactionReference);
        creditLoanTransaction.put("account_number", savingsAccountNumber);
        creditLoanTransaction.put("transaction_category", transactionCategory);
        creditLoanTransaction.put("debit_amount", String.valueOf(0.00));
        creditLoanTransaction.put("credit_amount", String.valueOf(extraAmount));
        Integer transactionCount = 0;
        try
        {
            String strWriteTransaction = WriteLedger.writeTransaction(debitBankTransaction, creditLoanTransaction);
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(strWriteTransaction);
            String writeStatus = jsonNode.get("status").asText();
            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean isLoanStatusActive(String loanAccountNumber)
    {
        String sql = """
                SELECT loan_status
                FROM loans
                WHERE loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        boolean status = false;
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            String strStatus = String.valueOf(resultMap.get("status"));
            status = (strStatus.equalsIgnoreCase("ACTIVE")) ? true : false;
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return status;
    }

}
