package com.education.tasks.practice;

import com.education.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.util.List;

import static com.education.tasks.practice.PracticeRunner.*;
import static org.assertj.core.api.Assertions.*;

class PracticeRunnerTest {
    private final List<Practice.Example> cases = List.of(new Practice.Example(1, 2, 3),
            new Practice.Example(-99, 1, -98));

    @Test
    void absoluteSumPassesExamplesButFailsNegativeHiddenSum() {
        var examples = List.of(new Practice.Example(2, 3, 5), new Practice.Example(10, 5, 15));
        var all = new java.util.ArrayList<>(examples);
        all.add(new Practice.Example(-10, -20, -30));
        var outputs = all.stream()
                .map(c -> new Outcome("OK", Math.abs(c.a() + c.b()), null))
                .toArray(Outcome[]::new);
        var sample = grade(examples, examples.size(), java.util.Arrays.copyOf(outputs, examples.size()));
        var full = grade(all, examples.size(), outputs);
        assertThat(sample.verdict()).isEqualTo("ACCEPTED");
        assertThat(full.verdict()).isEqualTo("HIDDEN_FAILED");
        assertThat(full.examples()).isEqualTo(sample.examples()).hasSize(2);
    }

    @Test
    void hiddenOutputAndErrorsStayPrivate() {
        var result = grade(cases, 1, new Outcome[]{
                new Outcome("OK", 3, null), new Outcome("RUNTIME_ERROR", -99, "sensitive")});
        assertThat(result.verdict()).isEqualTo("HIDDEN_FAILED");
        assertThat(result.examples()).containsExactly(new Feedback("ACCEPTED", 3, null));
        assertThat(result.toString()).doesNotContain("sensitive", "-99", "-98");
    }

    @Test
    void comparesValuesOutsideTheRunnerAndRejectsBadReplies() {
        var ok = new Outcome("OK", 3, null);
        assertThat(grade(cases, 1, new Outcome[]{ok, new Outcome("OK", -98, null)}).verdict()).isEqualTo("ACCEPTED");
        assertThat(grade(cases, 1, new Outcome[]{ok, ok}).verdict()).isEqualTo("HIDDEN_FAILED");
        assertThatThrownBy(() -> grade(cases, 1, new Outcome[]{ok})).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> grade(cases, 1, new Outcome[]{ok, new Outcome("ACCEPTED", null, null)}))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void doesNotAllowHiddenInputsToBeRepeatedAsExamples() {
        var task = new Practice(Practice.Language.JAVA, "solve", cases, List.of(cases.getFirst()), false);
        assertThatThrownBy(task::validateCases).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new PracticeRunner("").run(task, "source", true)).isInstanceOf(BusinessException.class);
    }
}
