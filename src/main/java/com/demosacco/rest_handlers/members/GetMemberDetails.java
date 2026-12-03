package com.demosacco.rest_handlers.members;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

@EndpointProps (prefixPath = "/get-member-details", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetMemberDetails implements HttpHandler
{
    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, getMemberDetails(requestBody));
    }

    public static String getMemberDetails(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        int memberNo = Validators.requirePositiveInt(requestBody, "member_no");
        String sql = """
                SELECT member_no, national_id, email_address, phone_number, first_name, middle_name, surname, date_created AS date_joined
                FROM members
                WHERE member_no = ?
                """;
        List<Object> sqlParams = List.of(memberNo);
        Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        if (resultMap.isEmpty())
        {
            throw new ApiException(404, "Member " + memberNo + " not found");
        }
        response = DatabaseResultsProcessors.processResultsToJson(resultMap);
        return response;
    }
}

