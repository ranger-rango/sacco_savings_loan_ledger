package com.demosacco.db_handlers;

import com.demosacco.utils.Constants;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

public class DatabaseConnectionsHikari
{
    private static HikariDataSource dataSource;

    static
    {
        // Configure Hikari straight from conf.xml instead of writing the password to config/db.properties.
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDataSourceClassName("org.postgresql.ds.PGSimpleDataSource");
        hikariConfig.addDataSourceProperty("user", Constants.DB_USERNAME.trim());
        hikariConfig.addDataSourceProperty("password", Constants.DB_PASSWORD);
        hikariConfig.addDataSourceProperty("databaseName", Constants.DATABASE_NAME.trim());
        hikariConfig.addDataSourceProperty("serverName", Constants.DB_HOST.trim());
        hikariConfig.addDataSourceProperty("portNumber", Constants.DB_PORT.trim());
        // Send java Strings untyped so Postgres can coerce them into enum / numeric / int columns.
        hikariConfig.addDataSourceProperty("stringType", "unspecified");
        hikariConfig.setPoolName("SaccoLedgerPool");
        dataSource = new HikariDataSource(hikariConfig);
    }

    public static HikariDataSource getDbDataSource()
    {
        return dataSource;
    }

    public static void closeDbDataSource()
    {
        if (dataSource != null && !dataSource.isClosed())
        {
            dataSource.close();
        }
    }

}
