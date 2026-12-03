package com.demosacco.rest_handlers.accounts;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;
import com.itextpdf.html2pdf.HtmlConverter;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/get-account-statement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetAccountStatement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            String statementHtmlContent = generateStatementHtmlContent(fetchAccountStatement(requestBody));
            // generate pdf 
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            HtmlConverter.convertToPdf(statementHtmlContent, baos);
            byte[] pdfBytes = baos.toByteArray();
            httpServerExchange.setStatusCode(200);
            httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/pdf");
            httpServerExchange.getResponseHeaders().put(Headers.CONTENT_DISPOSITION, "inline; filename=\"account_statement.pdf\"");
            httpServerExchange.getResponseSender().send(ByteBuffer.wrap(pdfBytes));
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
            httpServerExchange.setStatusCode(200);
            httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
            httpServerExchange.getResponseSender().send(response);
        }
    }

    public static Map<Integer, Map<String, Object>> fetchAccountStatement(HashMap<String, String> requestBody)
    {
        String accountNumber = requestBody.get("account_no");
        String memberNumber = requestBody.get("member_no");
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy/mm/dd");
        String strDateAsof = requestBody.get("as_of_date");
        LocalDate dateAsOf = LocalDate.parse(strDateAsof, dateFormatter);
        String sql = """
                SELECT CONCAT(m.first_name, ' ', m.middle_name, ' ', m.surname) AS member_name, a.member_no gl.transaction_reference, gl.account_no, gl.transaction_category, gl.debit_amount AS pesa_out, gl.credit AS pesa_in, a.available_balance, a.account_name, gl.date_created, 
                SUM(
                        CASE 
                            WHEN at.account_category IN ('LIABILITY', 'EQUITY', 'REVENUE') THEN gl.credit_amount - gl.debit_amount
                            ELSE gl.debit_amount - gl.credit_amount
                        END
                    ) AS gl_available_balance
                FROM general_ledger gl
                JOIN accounts a ON gl.account_no = a.account_no
                JOIN account_types at ON at.account_id = a.account_id
                WHERE a.account_no = ? AND a.member_no = ? AND gl.date_created <= ?
                """;
        List<Object> sqlParams = List.of(accountNumber, memberNumber, dateAsOf);
        try
        {
            return DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return new HashMap<>();
    }

    public static String generateStatementHtmlContent(Map<Integer, Map<String, Object>> accountStatementRecords)
    {
        Path filePath = Path.of("pdf_templates/account-statement.html");
        String accStmtHtmlString = "";
        StringBuilder htmlTableData = new StringBuilder();
        try
        {
            accStmtHtmlString = Files.readString(filePath);
            String[] headerDetails = new String[3];
            boolean[] isInitialised = { false };
            accountStatementRecords.forEach((key, value) -> 
            {
                if (!isInitialised[0])
                {
                    headerDetails[0] = String.valueOf(value.get("member_name"));
                    headerDetails[1] = String.valueOf(value.get("member_no"));
                    Double accountsAccountBalance = (Double) value.get("available_balance");
                    Double glAccountBalance = (Double) value.get("gl_available_balance");
                    headerDetails[2] = (accountsAccountBalance.equals(glAccountBalance)) ? String.valueOf(glAccountBalance) : "ERROR";
                    isInitialised[0] = true;
                }
                htmlTableData.append("<tr>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("transaction_reference"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("account_no"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("account_name"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("transaction_category"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("pesa_out"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("pesa_in"))).append("</td>");
                htmlTableData.append("<td>").append(String.valueOf(value.get("date_created"))).append("</td>");
                htmlTableData.append("</tr>");

            });
            return String.format(accStmtHtmlString, headerDetails[0], headerDetails[1], headerDetails[2], htmlTableData.toString());
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return accStmtHtmlString;
    }
}
