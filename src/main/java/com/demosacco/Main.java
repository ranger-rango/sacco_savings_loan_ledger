package com.demosacco;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.demosacco.db_handlers.DatabaseWriteConfig;
import com.demosacco.jobs.InstallmentChecker;
import com.demosacco.jobs.ProcessLoans;
import com.demosacco.rest.RestApiServer;

public class Main
{
    public static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(5);
    static
    {
        DatabaseWriteConfig.writeDbProperties();
    }

    public static void runJobs()
    {
        Runnable tasks = () -> 
        {
            try
            {
                ProcessLoans.processLoan();
                InstallmentChecker.findLateInstallments();
            }
            catch (Throwable t)
            {
                System.out.println("Error occurred during scheduled job execution: " + t.getMessage());
                t.printStackTrace();
            }
        };
        scheduler.scheduleAtFixedRate(tasks, 0, 5, TimeUnit.SECONDS);
    }
    public static void main(String[] args)
    {
        RestApiServer.restApiServerStart();
        runJobs();
    }
    // member - create, read, *update.
    // accounts - create, read, *update, deposit (savings, shares), *statement
    // loan - repayment (penalty->interest->principal) / early repayment {threading}, statement, schedule
    // shares info - create, read
    // cbs - create, read

    // jobs - loan overdues penalties
}