package com.studypal.web.controller.account;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Fixed-window admission and an in-flight limit for a single Tomcat process. */
final class LoginAttempts {
    private static final int PER_SOURCE = 10;
    private static final int PER_WINDOW = 120;
    private static final int MAX_IN_FLIGHT = 4;
    static final int RETRY_SECONDS = 60;
    private static final long WINDOW = Duration.ofSeconds(RETRY_SECONDS).toNanos();

    private final Map<String, Integer> sources = new HashMap<>();
    private final LongSupplier nanoTime;
    private long windowStart;
    private int attempts;
    private int inFlight;

    LoginAttempts(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
        this.windowStart = nanoTime.getAsLong();
    }

    synchronized boolean tryStart(String source) {
        long now = nanoTime.getAsLong();
        if (now - windowStart >= WINDOW) {
            windowStart = now;
            sources.clear();
            attempts = 0;
        }
        if (inFlight >= MAX_IN_FLIGHT || attempts >= PER_WINDOW) {
            return false;
        }

        int count = sources.getOrDefault(source, 0);
        if (count >= PER_SOURCE) {
            return false;
        }
        sources.put(source, count + 1);
        inFlight++;
        attempts++;
        return true;
    }

    synchronized void finished() {
        inFlight--;
    }
}
