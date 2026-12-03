package com.demosacco.rest_handlers.user_access_mgmt.auth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.GetRequestBody;
import com.demosacco.utils.RequestBody;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Identifies the caller from the request body and checks it against the endpoint's allowed roles.
 * <ul>
 *   <li>Staff send "employee_details": {"employee_no": 1001, "employee_role": "TELLER"}.</li>
 *   <li>Members send "member_no" only, and may only call endpoints that allow "MEMBER".</li>
 * </ul>
 * In {@code allowedRoles}, "USER" means any staff role (ADMINISTRATOR, TREASURER, TELLER).
 * Also turns {@link ApiException}s and unexpected errors from the wrapped handler into JSON error responses.
 */
public class ValidateRequestSenderHandler implements HttpHandler
{
    public static final Set<String> STAFF_ROLES = Set.of("ADMINISTRATOR", "TREASURER", "TELLER");

    public final HttpHandler next;
    public final String[] userRoles;

    public ValidateRequestSenderHandler(HttpHandler next, String[] userRoles)
    {
        this.next = next;
        this.userRoles = userRoles;
    }

    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        try
        {
            HashMap<String, String> reqBody = GetRequestBody.getRequestBody(httpServerExchange);
            UserSession session = identifyCaller(reqBody);
            if (session == null)
            {
                ApiResponse.sendError(httpServerExchange, 403, "Forbidden");
                return;
            }
            httpServerExchange.putAttachment(Attachments.USER_SESSION, session);
            httpServerExchange.putAttachment(Attachments.REQUEST_BODY, new RequestBody(reqBody));
            next.handleRequest(httpServerExchange);
        }
        catch (ApiException e)
        {
            ApiResponse.sendError(httpServerExchange, e.getStatusCode(), e.getMessage());
        }
        catch (Exception e)
        {
            e.printStackTrace();
            ApiResponse.sendError(httpServerExchange, 500, "An error occurred. Please try again");
        }
    }

    private UserSession identifyCaller(HashMap<String, String> reqBody) throws Exception
    {
        String employeeDetails = reqBody.get("employee_details");
        if (employeeDetails != null && !employeeDetails.isBlank())
        {
            JsonNode jsonNode = new ObjectMapper().readTree(employeeDetails);
            if (jsonNode == null || !jsonNode.hasNonNull("employee_no") || !jsonNode.hasNonNull("employee_role")
                || !jsonNode.get("employee_no").canConvertToInt())
            {
                throw new ApiException(400, "employee_details must contain employee_no and employee_role");
            }
            int employeeNumber = jsonNode.get("employee_no").asInt();
            String employeeRole = jsonNode.get("employee_role").asText().toUpperCase();
            if (isRoleAllowed(employeeRole) && isValidUser(employeeNumber, employeeRole))
            {
                return new UserSession(String.valueOf(employeeNumber), employeeRole, "STAFF");
            }
            return null;
        }

        String strMemberNo = reqBody.get("member_no");
        if (strMemberNo == null || strMemberNo.isBlank())
        {
            throw new ApiException(400, "Missing required field: member_no (or employee_details for staff)");
        }
        int memberNumber;
        try
        {
            memberNumber = Integer.parseInt(strMemberNo.trim());
        }
        catch (NumberFormatException e)
        {
            throw new ApiException(400, "member_no must be a whole number");
        }
        if (Arrays.asList(userRoles).contains("MEMBER") && isValidMember(memberNumber))
        {
            return new UserSession(String.valueOf(memberNumber), "MEMBER", "MEMBER");
        }
        return null;
    }

    private boolean isRoleAllowed(String employeeRole)
    {
        List<String> allowed = Arrays.asList(userRoles);
        return allowed.contains(employeeRole) || (allowed.contains("USER") && STAFF_ROLES.contains(employeeRole));
    }

    public static boolean isValidMember(int identifier) throws Exception
    {
        String sql = """
                SELECT EXISTS (
                SELECT 1
                FROM members
                WHERE member_no = ?) AS exists_flag;
                """;
        Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, List.of(identifier)).get(1);
        return Boolean.TRUE.equals(resultMap.get("exists_flag"));
    }

    public static boolean isValidUser(Integer identifier, String userRole) throws Exception
    {
        // users.role_id is VARCHAR while roles.role_id is INT, so compare as text.
        String sql = """
                SELECT EXISTS (
                SELECT 1
                FROM users
                WHERE employee_no = ? AND role_id = (SELECT role_id::text FROM roles WHERE role_title = ?)) AS exists_flag;
                """;
        Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, List.of(identifier, userRole)).get(1);
        return Boolean.TRUE.equals(resultMap.get("exists_flag"));
    }
}
