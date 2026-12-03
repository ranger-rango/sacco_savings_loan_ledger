package com.demosacco.rest_handlers.cbs;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;

public class WriteLedger
{
    public static String writeTransaction(HashMap<String, String> debitPayload, HashMap<String, String> creditPayload) throws Exception
    {
        String response = "";
        String transactionId = String.valueOf(UUID.randomUUID());
        String debittransactionReference = debitPayload.get("transaction_reference");
        String debitaccountNumber = debitPayload.get("account_number");
        String debittransactionCategory = debitPayload.get("transaction_category");
        Double debitdebitAmount = Double.parseDouble(debitPayload.get("debit_amount"));
        Double debitcreditAmount = Double.parseDouble(debitPayload.get("credit_amount"));

        String credittransactionReference = creditPayload.get("transaction_reference");
        String creditaccountNumber = creditPayload.get("account_number");
        String credittransactionCategory = creditPayload.get("transaction_category");
        Double creditdebitAmount = Double.parseDouble(creditPayload.get("debit_amount"));
        Double creditcreditAmount = Double.parseDouble(creditPayload.get("credit_amount"));

        String sql = """
                INSERT INTO general_ledger (transaction_id, transaction_reference, account_no, transaction_category, debit_amount, credit_amount, entry_status, date_created, date_modified)
                VALUES (?, ?, ?, ?::transaction_category_enum, ?, ?, ?::entry_status_enum, NOW(), NOW()),
                (?, ?, ?, ?::transaction_category_enum, ?, ?, ?::entry_status_enum, NOW(), NOW());
                """;
        List<Object> sqlParams = Arrays.asList(
            transactionId, debittransactionReference, debitaccountNumber, debittransactionCategory, debitdebitAmount, debitcreditAmount, "POSTED",
            transactionId, credittransactionReference, creditaccountNumber, credittransactionCategory, creditdebitAmount, creditcreditAmount, "POSTED");
        Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = DatabaseResultsProcessors.processResultsToJson(resultMap);
        return response;
        // TODO: imporve transaction status pending -> posted model
    }
}
