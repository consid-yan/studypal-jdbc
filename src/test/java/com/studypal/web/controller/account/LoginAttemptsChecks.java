package com.studypal.web.controller.account;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public final class LoginAttemptsChecks {
    public static void main(String[] args) throws Exception {
        var time = new AtomicLong();
        var attempts = new LoginAttempts(time::get);
        for (int i = 0; i < 10; i++) {
            check(attempts.tryStart("source"), "Source allowance");
            attempts.finished();
        }
        check(!attempts.tryStart("source"), "Per-source fixed-window cap");
        time.addAndGet(Duration.ofSeconds(60).toNanos());
        check(attempts.tryStart("source"), "Source allowance recovers");
        attempts.finished();
        for (int i = 1; i < 120; i++) {
            check(attempts.tryStart("source-" + i), "Global allowance for separate sources");
            attempts.finished();
        }
        check(!attempts.tryStart("other"), "Global cap holds with fresh sources");
        time.addAndGet(Duration.ofSeconds(60).toNanos());

        var start = new CountDownLatch(1);
        List<Callable<Boolean>> work = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String source = "concurrent-" + i;
            work.add(() -> {
                start.await();
                return attempts.tryStart(source);
            });
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = work.stream().map(executor::submit).toList();
            start.countDown();
            int admitted = 0;
            for (var result : results) {
                if (result.get()) {
                    admitted++;
                }
            }
            check(admitted == 4, "Concurrent Argon2 admission limit");
            for (int i = 0; i < admitted; i++) {
                attempts.finished();
            }
        }
        check(attempts.tryStart("released"), "Completed requests release capacity");
        attempts.finished();
        System.out.println("LoginAttemptsChecks passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
