package com.education.tasks.practice;

import com.education.common.exception.BusinessException;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class PracticeChecks {
    private final PracticeRunner runner;
    private final PracticeService service;
    private final java.util.concurrent.ThreadPoolExecutor workers = new java.util.concurrent.ThreadPoolExecutor(
            2, 2, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(2),
            Thread.ofPlatform().daemon().name("practice-", 0).factory());

    @jakarta.annotation.PreDestroy
    void shutdown() {
        workers.shutdownNow();
    }
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    public CompletableFuture<PracticeRunner.Result> check(Long id, CustomUserDetails user, String source, boolean full) {
        return schedule(user, () -> {
            var snapshot = service.read(id, user);
            var result = runner.run(snapshot.definition(), source, full);
            return service.finish(id, user, snapshot, source, full, result);
        });
    }

    public CompletableFuture<PracticeRunner.Outcome> trial(Long id, CustomUserDetails user, String source, int a, int b) {
        return schedule(user, () -> {
            var snapshot = service.read(id, user);
            var outcome = runner.trial(snapshot.definition().language(), source, a, b);
            service.verifyTrial(id, user, snapshot);
            return outcome;
        });
    }

    private <T> CompletableFuture<T> schedule(CustomUserDetails user, Supplier<T> work) {
        if (!running.add(user.getId())) throw busy();
        try {
            return CompletableFuture.supplyAsync(work, workers).whenComplete((result, error) -> running.remove(user.getId()));
        } catch (java.util.concurrent.RejectedExecutionException ex) {
            running.remove(user.getId());
            throw busy();
        }
    }

    private BusinessException busy() {
        return new BusinessException("RUNNER_BUSY", "Проверка уже выполняется. Дождитесь результата или повторите позже.");
    }
}
