package com.demosacco.jobs;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;

public class InstallmentChecker
{
    public static void findLateInstallments()
    {
        LocalDate dateToday = LocalDate.now();
        String sql = """
                SELECT installment_id, loan_account_no, due_date, total_installment, status
                FROM loans_schedule
                WHERE (due_date + 5 < ?) AND (status = 'PENDING' OR status = 'PARTIAL')
                """;
        List<Object> sqlParams = List.of(dateToday);
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            resultsMap.forEach((key, value) -> 
            {
                String installmentId = (String) value.get("installment_id");
                if (applyPenalty(installmentId, (Double) value.get("total_intallment")))
                {
                    int attempts = 0;
                    while (attempts < 5)
                    {
                        if (markOverdue(installmentId))
                        {
                            break;
                        }
                        attempts++;
                    }
                }
            });
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        
    }

    public static boolean applyPenalty(String installmentId, Double totalInstallment)
    {
        Double penaltyAmount = 0.05 * totalInstallment;
        Integer updateCount = 0;
        String penaltyId = String.valueOf(UUID.randomUUID());
        String sql = """
                INSERT INTO penalties (penalty_id, installment_id, amount, status, date_created, date_modified)
                VALUES (?, ?, ?, 'PENDING', NOW(), NOW())
                """;
        List<Object> sqlParams = List.of(penaltyId, installmentId, penaltyAmount);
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
        return (updateCount > 0);
    }

    public static boolean markOverdue(String installmentId)
    {
        Integer updateCount = 0;
        String sql = """
                UPDATE loans_schedule
                SET
                    status = 'OVERDUE',
                    date_modified = NOW()
                WHERE installment_id = ?;
                """;
        List<Object> sqlParams = List.of(installmentId);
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
        return (updateCount > 0);
    }
}
