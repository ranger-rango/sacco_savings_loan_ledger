package com.demosacco.utils;

import java.io.InputStream;
import java.util.HashMap;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpServerExchange;

public class GetRequestBody
{
    public static Object getRequestBody(HttpServerExchange httpServerExchange, Class<?> clazz)
    {
        ObjectMapper mapper = new ObjectMapper();
        try (InputStream inputStream = httpServerExchange.getInputStream())
        {
            return mapper.readValue(inputStream, clazz);
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return null;
        }
    }

    public static HashMap<String, String> getRequestBody(HttpServerExchange httpServerExchange)
    {
        ObjectMapper mapper = new ObjectMapper();
        try (InputStream inputStream = httpServerExchange.getInputStream())
        {
            return mapper.readValue(inputStream, new TypeReference<HashMap<String, String>> () {});
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return new HashMap<>();
        }
    }
}
