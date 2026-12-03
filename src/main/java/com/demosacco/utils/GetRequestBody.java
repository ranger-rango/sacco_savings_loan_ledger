package com.demosacco.utils;

import java.io.InputStream;
import java.util.HashMap;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpServerExchange;

public class GetRequestBody
{
    private static final ObjectMapper MAPPER = new ObjectMapper()
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public static Object getRequestBody(HttpServerExchange httpServerExchange, Class<?> clazz)
    {
        try (InputStream inputStream = httpServerExchange.getInputStream())
        {
            return MAPPER.readValue(inputStream, clazz);
        }
        catch (Exception e)
        {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Reads the JSON object body into a flat String map. Scalar values (strings, numbers, booleans) are kept as
     * text; nested objects/arrays (e.g. "employee_details") are kept as their JSON text. An empty body gives an
     * empty map; anything that isn't a JSON object is a 400.
     */
    public static HashMap<String, String> getRequestBody(HttpServerExchange httpServerExchange)
    {
        HashMap<String, String> body = new HashMap<>();
        byte[] bytes;
        try (InputStream inputStream = httpServerExchange.getInputStream())
        {
            bytes = inputStream.readAllBytes();
        }
        catch (Exception e)
        {
            throw new ApiException(400, "Could not read request body");
        }
        if (bytes.length == 0)
        {
            return body;
        }
        JsonNode root;
        try
        {
            root = MAPPER.readTree(bytes);
        }
        catch (Exception e)
        {
            throw new ApiException(400, "Malformed JSON body");
        }
        if (root == null || !root.isObject())
        {
            throw new ApiException(400, "Request body must be a JSON object");
        }
        root.fields().forEachRemaining(entry ->
        {
            JsonNode value = entry.getValue();
            if (value == null || value.isNull())
            {
                return;
            }
            String text = value.isValueNode()
                ? (value.isBigDecimal() ? value.decimalValue().toPlainString() : value.asText())
                : value.toString();
            body.put(entry.getKey(), text);
        });
        return body;
    }
}
