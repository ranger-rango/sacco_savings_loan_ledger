package com.demosacco.jobs;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.GetAccounts;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ProcessLoans
{
    public static void processLoan()
    {
        Map<Integer, Map<String, Object>> pendingLoans = getPendingLoans();
        pendingLoans.entrySet().stream().forEach(entry -> 
            {
                Map<String, Object> loan = entry.getValue();
                String loanAccountNumber = String.valueOf(loan.get("loan_account_no"));
                HashMap<String, Object> qualificationResult = qualifyingAmount(loan);
                if (qualificationResult != null && !qualificationResult.isEmpty())
                {
                    if ((Boolean) qualificationResult.get("is_qualified"))
                    {
                        Double qualifiedAmount = Double.parseDouble(String.valueOf(qualificationResult.get("qualified_amount")));
                        if (disburseLoan(loan, qualifiedAmount))
                        {
                            if (createLoanInterestAccount(String.valueOf(loan.get("member_no")), loanAccountNumber))
                            {
                                createLoanSchedule(qualifiedAmount, loan);
                            }
                        }
                    }
                    else
                    {
                        rejectLoan(loanAccountNumber);
                    }
                }
            }
        );
    }

    public static Map<Integer, Map<String, Object>> getPendingLoans()
    {
        String sql = """
                SELECT ln.member_no, ln.loan_account_no, lp.product_id, ln.loan_amount, ln.loan_term_in_months, lp.repayment_method, lp.interest_rate, lp.term_in_months, lp.minimum_amount, lp.maximum_amount, lp.loan_multiplier_value, lp.loan_multiplier_variable
                FROM loans ln
                JOIN loan_products lp ON ln.product_id = lp.product_id
                WHERE ln.loan_status = 'PENDING';
                """;
        List<Object> sqlParams = List.of();
        try
        {
            return DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return new HashMap<>();
    }

    public static boolean hasRunningLoans(String memberNumber)
    {
        boolean hasRunninLoans = true;
        String sql = """
                SELECT COUNT(loan_account_no)
                FROM loans
                WHERE member_no = ? AND loan_status = 'ACTIVE';
                """;
        List<Object> sqlParams = List.of(memberNumber);
        try
        {
            Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> result = resultMap.get(1);
            hasRunninLoans = Integer.parseInt(String.valueOf(result.get("count"))) > 0 ? true : false;
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return hasRunninLoans;
    }

    public static HashMap<String, Object> qualifyingAmount(Map<String, Object> loan)
    {
        HashMap<String, Object> qualificationMap = new HashMap<>();
        double qualifiedAmount = 0.00;
        if (hasRunningLoans(String.valueOf(loan.get("member_no"))))
        {
            qualificationMap.put("is_qualified", false);
            qualificationMap.put("qualified_amount", 0.00);
        }
        else
        {
            Double loanAmount = Double.parseDouble(String.valueOf(loan.get("loan_amount")));
            Double minimumAmount = Double.parseDouble(String.valueOf(loan.get("minimum_amount")));
            Double maximumAmount = Double.parseDouble(String.valueOf(loan.get("maximum_amount")));
            Double loanMultiplierValue = Double.parseDouble(String.valueOf(loan.get("loan_multiplier_value")));
            Double shareCapital = 0.00;
            try
            {
                shareCapital = GetAccounts.getShareCapital(String.valueOf(loan.get("member_no")));
            }
            catch (Exception e)
            {
                e.printStackTrace();
            }
            Double multipliedAmount = loanMultiplierValue * shareCapital;

            if (loanAmount < 0.00)
            {
                qualifiedAmount = 0.00;
            }
            else if (loanAmount > multipliedAmount)
            {
                qualifiedAmount = multipliedAmount;
            }
            else if (loanAmount < minimumAmount)
            {
                qualifiedAmount = 0.00;
            }
            else if (loanAmount > maximumAmount)
            {
                qualifiedAmount = maximumAmount;
            }
            qualificationMap.put("is_qualified", qualifiedAmount > 0 ? true : false);
            qualificationMap.put("qualified_amount", qualifiedAmount);

        }
        return qualificationMap;
    }

    public static boolean disburseLoan(Map<String, Object> loan, Double qualifyingAmount)
    {
        try
        {
            String debittransactionReference = String.valueOf(UUID.randomUUID());
            String debitaccountNumber = String.valueOf(loan.get("loan_account_no"));
            String debittransactionCategory = "DISBURSEMENT";
            String debitdebitAmount = String.valueOf(qualifyingAmount);
            String debitcreditAmount = String.valueOf(0.00);
            HashMap<String, String> debitTransaction = new HashMap<>() {{
                put("transaction_reference", debittransactionReference);
                put("account_number", debitaccountNumber);
                put("transaction_category", debittransactionCategory);
                put("debit_amount", debitdebitAmount);
                put("credit_amount", debitcreditAmount);
            }};

            String credittransactionReference = debittransactionReference;
            String creditaccountNumber = GetAccounts.getAccountNumber(String.valueOf(loan.get("member_no")), "SAVINGS");
            String credittransactionCategory = "DISBURSEMENT";
            String creditdebitAmount = String.valueOf(0.00);
            String creditcreditAmount = String.valueOf(qualifyingAmount);
            HashMap<String, String> creditTransaction = new HashMap<>() {{
                put("transaction_reference", credittransactionReference);
                put("account_number", creditaccountNumber);
                put("transaction_category", credittransactionCategory);
                put("debit_amount", creditdebitAmount);
                put("credit_amount", creditcreditAmount);
            }};
            
            String writeTransaction = WriteLedger.writeTransaction(debitTransaction, creditTransaction);
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(writeTransaction);
            String writeStatus = jsonNode.get("status").asText();
            Integer transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));

            return (transactionCount > 0) && tryUpdateLoanAccount(loan, qualifyingAmount);
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean tryUpdateLoanAccount(Map<String, Object> loan, Double qualifyingAmount)
    {
        Integer updateCount = 0;
        String sql = """
                UPDATE loans
                SET 
                    loan_amount = ?,
                    loan_balance = ?,
                    loan_status = 'ACTIVE',
                    loan_classification = 'PERFORMING',
                    locked_collateral_share_capital = ?,
                    disbursement_date = ?,
                    date_modified = NOW()
                WHERE loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(qualifyingAmount, qualifyingAmount, (qualifyingAmount / 3), LocalDate.now(), String.valueOf(loan.get("loan_account_no")));
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> resultMap = resultsMap.get(1);
            String updateStatus = String.valueOf(resultMap.get("status"));
            updateCount = Integer.parseInt(updateStatus.substring(updateStatus.indexOf(":") + 1));
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (updateCount > 0);
    }

    public static boolean rejectLoan(String loanAccountNumber)
    {
        Integer updateCount = 0;
        String sql = """
                UPDATE loans
                SET 
                    loan_status = 'REJECTED',
                    date_modified = NOW()
                WHERE loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> resultMap = resultsMap.get(1);
            String updateStatus = String.valueOf(resultMap.get("status"));
            updateCount = Integer.parseInt(updateStatus.substring(updateStatus.indexOf(":") + 1));
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (updateCount > 0);
    }

    public static boolean createLoanInterestAccount(String memberNumber, String loanAccountNumber)
    {
        String interestAccCode = AccountCodes.INTEREST_ACCOUNT.getCode();
        String interestAccountNumber = interestAccCode + ":" + loanAccountNumber;
        int transactionCount = 0;
        String sql = """
                INSERT INTO accounts (member_no, account_id, account_no, account_name, available_balance, actual_balance, date_created, date_modified)
                VALUES (?, 
                (SELECT account_id FROM account_types WHERE account_code = ?), 
                ?, 
                (SELECT CONCAT(first_name, ' ', middle_name, ' ', surname) FROM members WHERE member_no = ?), 
                0.00,
                0.00, NOW(), NOW());
                """;
        List<Object> sqlParams = List.of(memberNumber, interestAccCode, interestAccountNumber, memberNumber);
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> resultMap = resultsMap.get(1);
            String queryStatus = String.valueOf(resultMap.get("status"));
            transactionCount = Integer.parseInt(queryStatus.substring(queryStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static void createLoanSchedule(Double qualifiedAmount, Map<String, Object> loan)
    {
        Double annualInterestRate = Double.parseDouble(String.valueOf(loan.get("interest_rate")));
        Integer repaymentPeriod = Integer.parseInt(String.valueOf(loan.get("loan_term_in_months")));
        String loanAccountNumber = String.valueOf(loan.get("loan_account_no"));
        HashMap<String, Object> loanScheduleMap = calculateScheduleAmountsReducingBalance(qualifiedAmount, annualInterestRate, repaymentPeriod, loanAccountNumber, LocalDate.now());
        String sql = (String) loanScheduleMap.get("sql");
        @SuppressWarnings("unchecked")
        List<Object> sqlParams = (List<Object>) loanScheduleMap.get("sql_params");

        try
        {
            DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    public static HashMap<String, Object> calculateScheduleAmountsReducingBalance(Double qualifiedAmount, Double annualInterestRate, Integer repaymentPeriod, String loanAccountNumber, LocalDate disbursementDate)
    {
        Double principalMonthlyPayment = 0.00;
        Double periodicInterestRate = annualInterestRate / 12 / 100;
        Double runningLoanPrincipal = qualifiedAmount;
        Double monthlyInterest = 0.00;
        Double monthlyPrincipal = 0.00;
        LocalDate dueDate = disbursementDate;

        StringBuilder sql = new StringBuilder();
        sql.append("INSERT INTO loans_schedule (installment_id, loan_account_no, due_date, principal_amount, interest_amount, total_installment, status, date_created, date_modified) VALUES ");
        List<Object> sqlParams = new ArrayList<>();
        for (int i = 0; i < repaymentPeriod; i++)
        {
            String installmentId = String.valueOf(UUID.randomUUID());
            dueDate = dueDate.plusMonths(1);
            principalMonthlyPayment = runningLoanPrincipal * ( (Math.pow((periodicInterestRate * (1 + periodicInterestRate)), repaymentPeriod) ) / (Math.pow((1 + periodicInterestRate), repaymentPeriod) - 1) );
            monthlyInterest = runningLoanPrincipal * periodicInterestRate;
            monthlyPrincipal = principalMonthlyPayment - monthlyInterest;
            sql.append("(?, ?, ?, ?, ?, ?, ?, NOW(), NOW()),");
            sqlParams.add(installmentId);
            sqlParams.add(loanAccountNumber);
            sqlParams.add(dueDate);
            sqlParams.add(monthlyPrincipal);
            sqlParams.add(monthlyInterest);
            sqlParams.add(principalMonthlyPayment);
            sqlParams.add("PENDING");
            runningLoanPrincipal -= principalMonthlyPayment;
        }
        String strSql = sql.toString().substring(0, sql.length() - 1).concat(";");

        return new HashMap<>(){{
            put("sql", strSql);
            put("sql_params", sqlParams);
        }};
    }
}
