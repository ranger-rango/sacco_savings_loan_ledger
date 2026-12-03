package com.demosacco.rest_handlers.user_access_mgmt.auth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.utils.GetRequestBody;
import com.demosacco.utils.RequestBody;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

public class ValidateRequestSenderHandler implements HttpHandler
{
    public final HttpHandler next;
    public final String[] userRoles;
    public ValidateRequestSenderHandler(HttpHandler next, String[] userRoles)
    {
        this.next = next;
        this.userRoles = userRoles;
    }

    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> reqBody = GetRequestBody.getRequestBody(httpServerExchange);
        String employeeDetails = reqBody.get("employee_details");
        int memberNumber = Integer.parseInt(reqBody.get("member_no"));
        String response = "";
        Boolean isForbidden = true;
        if (employeeDetails != null && !employeeDetails.isBlank())
        {
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(employeeDetails);
            Integer employeeNumber = jsonNode.get("employee_no").asInt();
            String employeeRole = jsonNode.get("employee_role").asText();
            if (Arrays.asList(userRoles).contains(employeeRole) && reqBody != null && !reqBody.isEmpty())
            {
                if (isValidUser(employeeNumber, employeeRole))
                {
                    isForbidden = false;
                }
            }
        }
        else if (isValidMember(memberNumber))
        {
            isForbidden = false;
        }

        if (isForbidden)
        {
            response = "{\"status\": \"Forbidden\"}";
            httpServerExchange.setStatusCode(403);
            httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
            httpServerExchange.getResponseSender().send(response);
        }
        else
        {
            RequestBody requestBody = new RequestBody(reqBody);
            httpServerExchange.putAttachment(Attachments.REQUEST_BODY, requestBody);
            next.handleRequest(httpServerExchange);
        }
    }

    public static boolean isValidMember(int identifier)
    {
        String sql = """
                SELECT EXISTS (
                SELECT 1
                FROM members
                WHERE member_no = ?) AS exists_flag;
                """;
        List<Object> sqlParams = List.of(identifier);
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            return (boolean) resultMap.get("exists_flag").equals(1) || String.valueOf(resultMap.get("exists_flag")).equalsIgnoreCase("TRUE");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return false;
    }

    public static boolean isValidUser(Integer identifier, String userRole)
    {
        String sql = """
                SELECT EXISTS (
                SELECT 1
                FROM users
                WHERE employee_no = ? AND role_id = (SELECT role_id FROM roles WHERE role_title = ?)) AS exists_flag;
                """;

        List<Object> sqlParams = List.of(identifier, userRole);
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            return (boolean) resultMap.get("exists_flag").equals(1) || String.valueOf(resultMap.get("exists_flag")).equalsIgnoreCase("TRUE");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return false;
    }
}
