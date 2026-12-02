package com.studypal.application.account.query;

/** System overview for authorized administrators. */
public interface AdministrativeDashboardQueries {
    /** Counts all accounts, courses and assignments, and counts only active enrollment pairs. */
    AdministrativeDashboardStatistics getStatistics();
}
