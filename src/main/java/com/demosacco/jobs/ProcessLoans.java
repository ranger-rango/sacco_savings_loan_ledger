package com.demosacco.jobs;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.CreateAccount;
import com.demosacco.rest_handlers.accounts.GetAccounts;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.utils.Validators;

/**
 * Scheduled job: decides each PENDING loan. Approved loans are disbursed (debit loan account, credit member savings),
 * get an interest income account and a repayment schedule. Each loan is handled in its own transaction, so a
 * failure leaves that loan PENDING with nothing half-posted.
 */
public class ProcessLoans
{
    private static final MathContext MC = MathContext.DECIMAL128;

    public static void processLoan()
    {
        for (Map<String, Object> loan : getPendingLoans().values())
        {
            String loanAccountNumber = String.valueOf(loan.get("loan_account_no"));
            try
            {
                DatabaseOperationsHikari.inTransaction(connection ->
                {
                    processSingleLoan(connection, loanAccountNumber);
                    return null;
                });
            }
            catch (Exception e)
            {
                System.out.println("Could not process loan " + loanAccountNumber + ": " + e.getMessage());
                e.printStackTrace();
            }
        }
    }

    public static Map<Integer, Map<String, Object>> getPendingLoans()
    {
        try
        {
            return DatabaseOperationsHikari.runDbQuery(
                "SELECT loan_account_no FROM loans WHERE loan_status = 'PENDING' ORDER BY id", List.of());
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return new HashMap<>();
        }
    }

    static void processSingleLoan(Connection connection, String loanAccountNumber) throws SQLException
    {
        String sql = """
                SELECT ln.member_no, ln.loan_account_no, lp.product_id, ln.loan_amount, ln.loan_term_in_months, lp.repayment_method, lp.interest_rate, lp.term_in_months, lp.minimum_amount, lp.maximum_amount, lp.loan_multiplier_value, lp.loan_multiplier_variable
                FROM loans ln
                JOIN loan_products lp ON ln.product_id = lp.product_id
                WHERE ln.loan_account_no = ? AND ln.loan_status = 'PENDING'
                FOR UPDATE OF ln SKIP LOCKED
                """;
        Map<String, Object> loan = DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(loanAccountNumber)).get(1);
        if (loan == null)
        {
            return; // already handled, or being handled by another run
        }
        BigDecimal qualifiedAmount = qualifyingAmount(connection, loan);
        if (qualifiedAmount.signum() <= 0)
        {
            rejectLoan(connection, loanAccountNumber);
            return;
        }
        disburseLoan(connection, loan, qualifiedAmount);
        createLoanInterestAccount(connection, ((Number) loan.get("member_no")).intValue(), loanAccountNumber);
        createLoanSchedule(connection, qualifiedAmount, loan);
    }

    public static boolean hasRunningLoans(Connection connection, String memberNumber) throws SQLException
    {
        String sql = """
                SELECT COUNT(loan_account_no) AS count
                FROM loans
                WHERE member_no = ?::int AND loan_status = 'ACTIVE';
                """;
        Map<String, Object> result = DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(memberNumber)).get(1);
        return ((Number) result.get("count")).longValue() > 0;
    }

    /**
     * The amount to disburse, or zero to reject: the requested amount capped at the product maximum and at
     * multiplier x share capital; rejected if that comes out below the product minimum or the member has an active loan.
     */
    public static BigDecimal qualifyingAmount(Connection connection, Map<String, Object> loan) throws SQLException
    {
        String memberNumber = String.valueOf(loan.get("member_no"));
        if (hasRunningLoans(connection, memberNumber))
        {
            return BigDecimal.ZERO;
        }
        BigDecimal loanAmount = Validators.toMoney(loan.get("loan_amount"));
        BigDecimal minimumAmount = Validators.toMoney(loan.get("minimum_amount"));
        BigDecimal maximumAmount = Validators.toMoney(loan.get("maximum_amount"));
        BigDecimal loanMultiplierValue = new BigDecimal(String.valueOf(loan.get("loan_multiplier_value")));
        BigDecimal shareCapital = GetAccounts.getShareCapital(connection, memberNumber);
        BigDecimal multipliedAmount = loanMultiplierValue.multiply(shareCapital);

        BigDecimal qualifiedAmount = loanAmount.min(maximumAmount).min(multipliedAmount);
        if (qualifiedAmount.compareTo(minimumAmount) < 0)
        {
            return BigDecimal.ZERO;
        }
        return qualifiedAmount.setScale(2, RoundingMode.DOWN);
    }

    public static void disburseLoan(Connection connection, Map<String, Object> loan, BigDecimal qualifiedAmount) throws SQLException
    {
        String loanAccountNumber = String.valueOf(loan.get("loan_account_no"));
        int memberNo = ((Number) loan.get("member_no")).intValue();
        ensureLoanAccountRow(connection, memberNo, loanAccountNumber);

        String savingsAccount = GetAccounts.getAccountNumber(connection, String.valueOf(memberNo), "SAVINGS");
        if (savingsAccount.isEmpty())
        {
            throw new IllegalStateException("Member " + memberNo + " has no savings account to disburse into");
        }
        WriteLedger.writeTransaction(connection, String.valueOf(UUID.randomUUID()), "DISBURSEMENT",
            loanAccountNumber, savingsAccount, qualifiedAmount);

        BigDecimal multiplier = new BigDecimal(String.valueOf(loan.get("loan_multiplier_value")));
        BigDecimal lockedCollateral = qualifiedAmount.divide(multiplier, 2, RoundingMode.HALF_UP);
        String sql = """
                UPDATE loans
                SET
                    loan_amount = ?,
                    loan_balance = ?,
                    loan_status = 'ACTIVE',
                    loan_classification = 'PERFORMING',
                    locked_collateral_share_capital = ?,
                    disbursement_date = NOW(),
                    date_modified = NOW()
                WHERE loan_account_no = ?
                """;
        DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(qualifiedAmount, qualifiedAmount, lockedCollateral, loanAccountNumber));
    }

    /** Loans applied for before loan accounts were opened in the accounts table need their row created first. */
    private static void ensureLoanAccountRow(Connection connection, int memberNo, String loanAccountNumber) throws SQLException
    {
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection,
            "SELECT EXISTS (SELECT 1 FROM accounts WHERE account_no = ?) AS exists_flag", List.of(loanAccountNumber)).get(1);
        if (!Boolean.TRUE.equals(row.get("exists_flag")))
        {
            CreateAccount.insertMemberAccount(connection, memberNo, AccountCodes.LOAN.getCode(), loanAccountNumber);
        }
    }

    public static void rejectLoan(Connection connection, String loanAccountNumber) throws SQLException
    {
        String sql = """
                UPDATE loans
                SET
                    loan_status = 'REJECTED',
                    date_modified = NOW()
                WHERE loan_account_no = ?
                """;
        DatabaseOperationsHikari.runDbQuery(connection, sql, List.of(loanAccountNumber));
    }

    public static String interestAccountNumber(String loanAccountNumber)
    {
        return AccountCodes.INTEREST_ACCOUNT.getCode() + ":" + loanAccountNumber;
    }

    public static void createLoanInterestAccount(Connection connection, int memberNumber, String loanAccountNumber) throws SQLException
    {
        CreateAccount.insertMemberAccount(connection, memberNumber, AccountCodes.INTEREST_ACCOUNT.getCode(),
            interestAccountNumber(loanAccountNumber));
    }

    public static void createLoanSchedule(Connection connection, BigDecimal qualifiedAmount, Map<String, Object> loan) throws SQLException
    {
        BigDecimal annualInterestRate = new BigDecimal(String.valueOf(loan.get("interest_rate")));
        int repaymentPeriod = ((Number) loan.get("loan_term_in_months")).intValue();
        String loanAccountNumber = String.valueOf(loan.get("loan_account_no"));
        HashMap<String, Object> loanScheduleMap = calculateScheduleAmountsReducingBalance(qualifiedAmount, annualInterestRate,
            repaymentPeriod, loanAccountNumber, LocalDate.now());
        @SuppressWarnings("unchecked")
        List<Object> sqlParams = (List<Object>) loanScheduleMap.get("sql_params");
        DatabaseOperationsHikari.runDbQuery(connection, (String) loanScheduleMap.get("sql"), sqlParams);
    }

    /**
     * Reducing-balance (amortised) schedule: a fixed monthly installment
     * EMI = P * r * (1 + r)^n / ((1 + r)^n - 1), r = annual rate / 12 / 100.
     * Each month's interest is r x outstanding principal; the rest of the installment repays principal.
     * Amounts are rounded to cents and the last installment absorbs the rounding difference.
     */
    public static HashMap<String, Object> calculateScheduleAmountsReducingBalance(BigDecimal qualifiedAmount, BigDecimal annualInterestRate,
        int repaymentPeriod, String loanAccountNumber, LocalDate disbursementDate)
    {
        BigDecimal periodicInterestRate = annualInterestRate.divide(BigDecimal.valueOf(1200), MC);
        BigDecimal installment;
        if (periodicInterestRate.signum() == 0)
        {
            installment = qualifiedAmount.divide(BigDecimal.valueOf(repaymentPeriod), 2, RoundingMode.HALF_UP);
        }
        else
        {
            BigDecimal growth = BigDecimal.ONE.add(periodicInterestRate).pow(repaymentPeriod, MC);
            installment = qualifiedAmount.multiply(periodicInterestRate, MC).multiply(growth, MC)
                .divide(growth.subtract(BigDecimal.ONE), MC).setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal runningLoanPrincipal = qualifiedAmount;
        StringBuilder sql = new StringBuilder();
        sql.append("INSERT INTO loans_schedule (installment_id, loan_account_no, due_date, principal_amount, interest_amount, total_installment, status, date_created, date_modified) VALUES ");
        List<Object> sqlParams = new ArrayList<>();
        for (int i = 0; i < repaymentPeriod; i++)
        {
            // offset from the disbursement date each time, so a loan disbursed on the 31st doesn't drift to the 28th
            LocalDate dueDate = disbursementDate.plusMonths(i + 1);
            BigDecimal monthlyInterest = runningLoanPrincipal.multiply(periodicInterestRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal monthlyPrincipal = (i == repaymentPeriod - 1)
                ? runningLoanPrincipal
                : installment.subtract(monthlyInterest).min(runningLoanPrincipal);
            BigDecimal totalInstallment = monthlyPrincipal.add(monthlyInterest);

            sql.append("(?, ?, ?, ?, ?, ?, 'PENDING', NOW(), NOW()),");
            sqlParams.add(String.valueOf(UUID.randomUUID()));
            sqlParams.add(loanAccountNumber);
            sqlParams.add(dueDate);
            sqlParams.add(monthlyPrincipal);
            sqlParams.add(monthlyInterest);
            sqlParams.add(totalInstallment);
            runningLoanPrincipal = runningLoanPrincipal.subtract(monthlyPrincipal);
        }
        String strSql = sql.substring(0, sql.length() - 1).concat(";");

        HashMap<String, Object> result = new HashMap<>();
        result.put("sql", strSql);
        result.put("sql_params", sqlParams);
        return result;
    }
}
