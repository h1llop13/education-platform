package com.education.tasks.practice;

import com.education.common.exception.BusinessException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.HashSet;
import java.util.List;

public record Practice(
        @NotNull Language language,
        @NotBlank @Size(max = 8000) String starter,
        @NotNull @Size(min = 1, max = 4) List<@NotNull @Valid Example> examples,
        @NotNull @Size(min = 1, max = 6) List<@NotNull @Valid Example> hidden,
        boolean required
) {
    public enum Language { JAVA, PYTHON, JAVASCRIPT }
    public record Example(@NotNull Integer a, @NotNull Integer b, @NotNull Integer expected) {}
    public record PublicView(Language language, String starter, List<Example> examples, boolean required) {}

    public PublicView publicView() {
        return new PublicView(language, starter, examples, required);
    }

    public void validateCases() {
        var inputs = new HashSet<List<Integer>>();
        for (var group : List.of(examples, hidden)) {
            for (var example : group) {
                if (!inputs.add(List.of(example.a, example.b))) {
                    throw new BusinessException("DUPLICATE_INPUT", "Каждая пара аргументов должна встречаться только один раз");
                }
            }
        }
        if (starter.indexOf(0) >= 0) throw new BusinessException("INVALID_STARTER", "Недопустимый символ в заготовке");
    }
}
