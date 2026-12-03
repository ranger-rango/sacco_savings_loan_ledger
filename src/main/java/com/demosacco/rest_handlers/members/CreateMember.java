package com.demosacco.rest_handlers.members;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.accounts.CreateAccount;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/create-member", templatePath = "", httpMethod = "POST", allowedRoles = {"USER"})
public class CreateMember implements HttpHandler
{
    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = createMember(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String createMember(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        String defaultAccountsResponse = "";
        String nationalID = requestBody.get("national_id");
        String emailAddress = requestBody.get("email_address");
        String phoneNumber = requestBody.get("phone_number");
        String firstName = requestBody.get("first_name");
        String middleName = requestBody.get("middle_name");
        String surname = requestBody.get("surname");
        HashMap<String, String> responseMap = new HashMap<>();
        if (
            nationalID.matches("\\d{8}") &&
            emailAddress.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,6}$") &&
            phoneNumber.matches("^(?:254)[17]\\d{8}$") &&
            firstName.matches("^[a-zA-Z]*(?:\\s[A-Z][a-zA-Z]*)*$") &&
            middleName.matches("^[a-zA-Z]*(?:\\s[A-Z][a-zA-Z]*)*$") &&
            surname.matches("^[a-zA-Z]*(?:\\s[A-Z][a-zA-Z]*)*$")
        )
        {
            String sql = """
                    INSERT INTO members (national_id, email_address, phone_number, first_name, middle_name, surname, date_created, date_modified)
                    VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())
                    """;
            List<Object> sqlParams = List.of(nationalID, emailAddress, phoneNumber, firstName, middleName, surname);
            Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            response = DatabaseResultsProcessors.processResultsToJson(resultMap);

            defaultAccountsResponse = CreateAccount.createDefaultAccounts(phoneNumber);
            responseMap.put("create_member_response", response);
            responseMap.put("create_default_accounts_response", defaultAccountsResponse);
        }
        response = responseMap.toString();
        return response;
    }
}
