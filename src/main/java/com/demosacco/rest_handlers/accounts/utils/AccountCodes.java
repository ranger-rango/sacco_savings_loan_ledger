package com.demosacco.rest_handlers.accounts.utils;

public enum AccountCodes
{
    SAVINGS("SA"),
    SHARES("SH"),
    FIXED_DEPOSIT("FD"),
    LOAN("LN"),
    INTEREST_ACCOUNT("IA");
    
    private String code;
    AccountCodes(String code)
    {
        this.code = code;
    }

    public String getCode()
    {
        return this.code;
    }
}
