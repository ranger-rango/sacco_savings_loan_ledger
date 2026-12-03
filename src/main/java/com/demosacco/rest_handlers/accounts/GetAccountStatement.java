package com.demosacco.rest_handlers.accounts;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;
import com.itextpdf.html2pdf.HtmlConverter;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

/**
 * PDF statement of one member account up to and including "as_of_date" (yyyy/MM/dd or yyyy-MM-dd; default today),
 * with a running balance per ledger entry.
 */
@EndpointProps (prefixPath = "/get-account-statement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetAccountStatement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        LocalDate dateAsOf = parseAsOfDate(requestBody.get("as_of_date"));
        Map<Integer, Map<String, Object>> records = fetchAccountStatement(requestBody, dateAsOf);
        String statementHtmlContent = generateStatementHtmlContent(records, dateAsOf);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        HtmlConverter.convertToPdf(statementHtmlContent, baos);
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/pdf");
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_DISPOSITION, "inline; filename=\"account_statement.pdf\"");
        httpServerExchange.getResponseSender().send(ByteBuffer.wrap(baos.toByteArray()));
    }

    static LocalDate parseAsOfDate(String strDateAsOf)
    {
        if (strDateAsOf == null || strDateAsOf.isBlank())
        {
            return LocalDate.now();
        }
        for (String pattern : List.of("yyyy/MM/dd", "yyyy-MM-dd"))
        {
            try
            {
                return LocalDate.parse(strDateAsOf.trim(), DateTimeFormatter.ofPattern(pattern));
            }
            catch (DateTimeParseException ignored)
            {
                // try the next pattern
            }
        }
        throw new ApiException(400, "as_of_date must be yyyy/MM/dd or yyyy-MM-dd");
    }

    public static Map<Integer, Map<String, Object>> fetchAccountStatement(HashMap<String, String> requestBody, LocalDate dateAsOf) throws Exception
    {
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String accountNumber = Validators.requireText(requestBody, "account_no");
        String sql = """
                SELECT CONCAT_WS(' ', m.first_name, NULLIF(m.middle_name, ''), m.surname) AS member_name, a.member_no, a.account_name,
                    a.available_balance, gl.transaction_reference, a.account_no, gl.transaction_category,
                    gl.debit_amount AS pesa_out, gl.credit_amount AS pesa_in, gl.date_created,
                    SUM(
                        CASE
                            WHEN at.account_category IN ('ASSET', 'EXPENSE') THEN gl.debit_amount - gl.credit_amount
                            ELSE gl.credit_amount - gl.debit_amount
                        END
                    ) OVER (ORDER BY gl.date_created, gl.id) AS running_balance
                FROM accounts a
                JOIN account_types at ON at.account_id = a.account_id
                JOIN members m ON m.member_no = a.member_no
                LEFT JOIN general_ledger gl ON gl.account_no = a.account_no AND gl.date_created < (?::date + 1)
                WHERE a.account_no = ? AND a.member_no = ?
                ORDER BY gl.date_created, gl.id
                """;
        Map<Integer, Map<String, Object>> records = DatabaseOperationsHikari.runDbQuery(sql, List.of(dateAsOf, accountNumber, memberNumber));
        if (records.isEmpty())
        {
            throw new ApiException(404, "Account " + accountNumber + " not found for member " + memberNumber);
        }
        return records;
    }

    private static String escape(Object value)
    {
        return String.valueOf(value == null ? "" : value)
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String generateStatementHtmlContent(Map<Integer, Map<String, Object>> accountStatementRecords, LocalDate dateAsOf) throws Exception
    {
        String accStmtHtmlString = Files.readString(Path.of("pdf_templates/account-statement.html"));
        StringBuilder htmlTableData = new StringBuilder();
        Map<String, Object> first = accountStatementRecords.get(1);
        BigDecimal ledgerBalance = BigDecimal.ZERO.setScale(2);
        for (int i = 1; i <= accountStatementRecords.size(); i++)
        {
            Map<String, Object> value = accountStatementRecords.get(i);
            if (value.get("transaction_reference") == null)
            {
                continue; // account with no ledger entries yet
            }
            ledgerBalance = Validators.toMoney(value.get("running_balance"));
            htmlTableData.append("<tr>");
            htmlTableData.append("<td>").append(escape(value.get("transaction_reference"))).append("</td>");
            htmlTableData.append("<td>").append(escape(value.get("account_no"))).append("</td>");
            htmlTableData.append("<td>").append(escape(value.get("account_name"))).append("</td>");
            htmlTableData.append("<td>").append(escape(value.get("transaction_category"))).append("</td>");
            htmlTableData.append("<td>").append(escape(Validators.toMoney(value.get("pesa_out")))).append("</td>");
            htmlTableData.append("<td>").append(escape(Validators.toMoney(value.get("pesa_in")))).append("</td>");
            htmlTableData.append("<td>").append(escape(value.get("date_created"))).append("</td>");
            htmlTableData.append("</tr>");
        }
        String balance = ledgerBalance.toPlainString();
        if (!dateAsOf.isBefore(LocalDate.now()))
        {
            // the statement runs to today, so the account's stored balance must agree with the ledger
            BigDecimal accountBalance = Validators.toMoney(first.get("available_balance"));
            if (accountBalance.compareTo(ledgerBalance) != 0)
            {
                balance = "MISMATCH (account: " + accountBalance.toPlainString() + ", ledger: " + ledgerBalance.toPlainString() + ")";
            }
        }
        return String.format(accStmtHtmlString, escape(first.get("member_name")), escape(first.get("member_no")), escape(balance), htmlTableData);
    }
}
