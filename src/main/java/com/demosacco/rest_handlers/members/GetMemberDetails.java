package com.demosacco.rest_handlers.members;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/get-member-details", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER", "ADMIN_USER"})
public class GetMemberDetails implements HttpHandler
{
    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = getMemberDetails(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String getMemberDetails(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        Integer memberNo = Integer.valueOf(requestBody.get("member_no"));
        String sql = """
                SELECT member_no, national_id, email_address, phone_number, first_name, middle_name, surname, date_created AS date_joined
                FROM members
                WHERE member_no = ?
                """;
        List<Object> sqlParams = List.of(memberNo);
        Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = DatabaseResultsProcessors.processResultsToJson(resultMap);
        return response;
    }
}

