package com.demosacco.jobs;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.utils.Validators;

/**
 * Scheduled job: an unpaid installment more than 5 days past its due date gets one penalty
 * (the product's penalty_percentage_on_installment of the installment) and is marked OVERDUE.
 */
public class InstallmentChecker
{
    public static final int GRACE_PERIOD_DAYS = 5;

    public static void findLateInstallments()
    {
        String sql = """
                SELECT ls.installment_id, ls.total_installment, lp.penalty_percentage_on_installment
                FROM loans_schedule ls
                JOIN loans l ON l.loan_account_no = ls.loan_account_no
                JOIN loan_products lp ON lp.product_id = l.product_id
                WHERE (ls.due_date + ?::int < ?)
                  AND ls.status IN ('PENDING', 'PARTIAL')
                  AND l.loan_status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM penalties p WHERE p.installment_id = ls.installment_id)
                """;
        Map<Integer, Map<String, Object>> resultsMap;
        try
        {
            resultsMap = DatabaseOperationsHikari.runDbQuery(sql, List.of(GRACE_PERIOD_DAYS, LocalDate.now()));
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return;
        }
        for (Map<String, Object> installment : resultsMap.values())
        {
            String installmentId = String.valueOf(installment.get("installment_id"));
            BigDecimal penaltyAmount = Validators.toMoney(installment.get("total_installment"))
                .multiply(Validators.toMoney(installment.get("penalty_percentage_on_installment")))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            try
            {
                DatabaseOperationsHikari.inTransaction(connection ->
                {
                    DatabaseOperationsHikari.runDbQuery(connection, """
                            INSERT INTO penalties (penalty_id, installment_id, amount, status, date_created, date_modified)
                            VALUES (?, ?, ?, 'PENDING', NOW(), NOW())
                            """, List.of(String.valueOf(UUID.randomUUID()), installmentId, penaltyAmount));
                    DatabaseOperationsHikari.runDbQuery(connection, """
                            UPDATE loans_schedule
                            SET status = 'OVERDUE', date_modified = NOW()
                            WHERE installment_id = ?
                            """, List.of(installmentId));
                    return null;
                });
            }
            catch (Exception e)
            {
                System.out.println("Could not apply penalty to installment " + installmentId + ": " + e.getMessage());
            }
        }
    }
}
