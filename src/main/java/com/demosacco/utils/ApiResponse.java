package com.demosacco.utils;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

public class ApiResponse
{
    public static final ObjectMapper MAPPER = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public static void sendJson(HttpServerExchange httpServerExchange, int statusCode, Object body)
    {
        String json;
        try
        {
            json = (body instanceof String s) ? s : MAPPER.writeValueAsString(body);
        }
        catch (JsonProcessingException e)
        {
            e.printStackTrace();
            statusCode = 500;
            json = "{\"status\": \"ERROR\", \"err_msg\": \"Could not serialise response\"}";
        }
        httpServerExchange.setStatusCode(statusCode);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(json);
    }

    public static void sendError(HttpServerExchange httpServerExchange, int statusCode, String message)
    {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ERROR");
        body.put("err_msg", message);
        sendJson(httpServerExchange, statusCode, body);
    }

    public static Map<String, Object> success(Object data)
    {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "SUCCESS");
        body.put("data", data);
        return body;
    }
}
