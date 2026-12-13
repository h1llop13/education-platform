package com.education.tasks.practice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "TEST_PRACTICE_DOCKER", matches = "1")
class PracticeLiveTest {
    @Test
    void trialReturnsBothConsoleAndValue() {
        var runner = new PracticeRunner(System.getenv("PRACTICE_KEY"));
        var result = runner.trial(Practice.Language.JAVA,
                "static int solve(int a,int b) { System.out.println(a*b); return a*b+100; }", 2, 3);
        assertThat(result).isEqualTo(new PracticeRunner.Outcome("OK", 106, null, "6\n"));
    }

    @Test
    void sendsOnlyInputsToLocalRunnerAndChecksHiddenCasesOutsideContainers() {
        var runner = new PracticeRunner(System.getenv("PRACTICE_KEY"));
        var task = new Practice(Practice.Language.JAVA, "solve", List.of(new Practice.Example(2, 3, 5)),
                List.of(new Practice.Example(-2, 2, 0), new Practice.Example(-10, -20, -30)), true);
        String constant = "static int solve(int a,int b) { return 5; }";
        assertThat(runner.run(task, constant, false).verdict()).isEqualTo("ACCEPTED");
        assertThat(runner.run(task, constant, true).verdict()).isEqualTo("HIDDEN_FAILED");
        String absoluteSum = "static int solve(int a,int b) { return Math.abs(a+b); }";
        assertThat(runner.run(task, absoluteSum, false).verdict()).isEqualTo("ACCEPTED");
        assertThat(runner.run(task, absoluteSum, true).verdict()).isEqualTo("HIDDEN_FAILED");
        assertThat(runner.run(task, "static int solve(int a,int b) { return a+b; }", true).verdict())
                .isEqualTo("ACCEPTED");
    }
}
