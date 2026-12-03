package com.demosacco.rest_handlers.members;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.CreateAccount;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

@EndpointProps (prefixPath = "/create-member", templatePath = "", httpMethod = "POST", allowedRoles = {"USER"})
public class CreateMember implements HttpHandler
{
    private static final String NAME_PATTERN = "^[A-Za-z][A-Za-z'-]*(?:\\s[A-Za-z][A-Za-z'-]*)*$";

    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, createMember(requestBody));
    }

    public static Map<String, Object> createMember(HashMap<String, String> requestBody) throws Exception
    {
        String nationalID = Validators.requireText(requestBody, "national_id");
        String emailAddress = Validators.requireText(requestBody, "email_address").toLowerCase();
        String phoneNumber = Validators.requireText(requestBody, "phone_number");
        String firstName = Validators.requireText(requestBody, "first_name");
        String middleName = requestBody.getOrDefault("middle_name", "").trim();
        String surname = Validators.requireText(requestBody, "surname");

        if (!nationalID.matches("\\d{8}"))
        {
            throw new ApiException(400, "national_id must be 8 digits");
        }
        if (!emailAddress.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,6}$"))
        {
            throw new ApiException(400, "email_address is not valid");
        }
        if (!phoneNumber.matches("^(?:254)[17]\\d{8}$"))
        {
            throw new ApiException(400, "phone_number must look like 2547XXXXXXXX or 2541XXXXXXXX");
        }
        if (!firstName.matches(NAME_PATTERN) || !surname.matches(NAME_PATTERN)
            || (!middleName.isEmpty() && !middleName.matches(NAME_PATTERN)))
        {
            throw new ApiException(400, "Names may only contain letters, spaces, apostrophes and hyphens");
        }

        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            String sql = """
                    INSERT INTO members (national_id, email_address, phone_number, first_name, middle_name, surname, date_created, date_modified)
                    VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())
                    RETURNING member_no
                    """;
            Map<String, Object> row;
            try
            {
                row = DatabaseOperationsHikari.runDbQuery(connection, sql,
                    List.of(nationalID, emailAddress, phoneNumber, firstName, middleName, surname)).get(1);
            }
            catch (SQLException e)
            {
                if ("23505".equals(e.getSQLState()))
                {
                    throw new ApiException(409, "A member with this national ID, email or phone number already exists");
                }
                throw e;
            }
            int memberNo = ((Number) row.get("member_no")).intValue();

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("member_no", memberNo);
            response.putAll(CreateAccount.createDefaultAccounts(connection, memberNo));
            return response;
        });
    }
}
