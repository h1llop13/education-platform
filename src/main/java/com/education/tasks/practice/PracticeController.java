package com.education.tasks.practice;

import com.education.users.security.CustomUserDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/v1/tasks/{id}/practice")
@RequiredArgsConstructor
public class PracticeController {
    private final PracticeService service;
    private final PracticeChecks checks;

    public record Solution(@NotBlank @Size(max = 8000) @Pattern(regexp = "[^\\x00]+") String source,
                           @NotNull Boolean full) {}

    public record Trial(@NotBlank @Size(max = 8000) @Pattern(regexp = "[^\\x00]+") String source,
                        @NotNull @Digits(integer = 10, fraction = 0) @Min(Integer.MIN_VALUE) @Max(Integer.MAX_VALUE) BigDecimal a,
                        @NotNull @Digits(integer = 10, fraction = 0) @Min(Integer.MIN_VALUE) @Max(Integer.MAX_VALUE) BigDecimal b) {}

    @PostMapping("/run")
    public CompletableFuture<PracticeRunner.Outcome> run(@PathVariable Long id, @Valid @RequestBody Trial trial,
                                                         @AuthenticationPrincipal CustomUserDetails user) {
        return checks.trial(id, user, trial.source(), trial.a().intValueExact(), trial.b().intValueExact());
    }

    @PostMapping
    public CompletableFuture<PracticeRunner.Result> check(@PathVariable Long id, @Valid @RequestBody Solution solution,
                                       @AuthenticationPrincipal CustomUserDetails user) {
        return checks.check(id, user, solution.source(), solution.full());
    }

    @GetMapping("/history")
    public List<PracticeService.Entry> history(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails user) {
        return service.history(id, user);
    }
}
