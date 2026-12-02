package com.studypal.application.transaction;

/** The row lock requested by the application for the duration of a transaction. */
public enum LockMode {
    SHARED,
    EXCLUSIVE
}
