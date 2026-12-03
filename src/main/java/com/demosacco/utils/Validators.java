package com.demosacco.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

public class Validators
{
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999.99");

    public static String requireText(Map<String, String> body, String field)
    {
        String value = body.get(field);
        if (value == null || value.isBlank())
        {
            throw new ApiException(400, "Missing required field: " + field);
        }
        value = value.trim();
        if (value.length() > 255)
        {
            throw new ApiException(400, "Field too long: " + field);
        }
        return value;
    }

    public static int requirePositiveInt(Map<String, String> body, String field)
    {
        String value = requireText(body, field);
        try
        {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0)
            {
                throw new ApiException(400, field + " must be greater than zero");
            }
            return parsed;
        }
        catch (NumberFormatException e)
        {
            throw new ApiException(400, field + " must be a whole number");
        }
    }

    /** A money amount: positive, at most 2 decimal places. */
    public static BigDecimal requireAmount(Map<String, String> body, String field)
    {
        String value = requireText(body, field);
        BigDecimal amount;
        try
        {
            amount = new BigDecimal(value);
        }
        catch (NumberFormatException e)
        {
            throw new ApiException(400, field + " must be a number");
        }
        if (amount.signum() <= 0)
        {
            throw new ApiException(400, field + " must be greater than zero");
        }
        if (amount.stripTrailingZeros().scale() > 2)
        {
            throw new ApiException(400, field + " can have at most 2 decimal places");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0)
        {
            throw new ApiException(400, field + " is too large");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal toMoney(Object dbValue)
    {
        if (dbValue == null)
        {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal value = (dbValue instanceof BigDecimal bd) ? bd : new BigDecimal(String.valueOf(dbValue));
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
