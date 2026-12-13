package com.education.tasks.practice;

import com.education.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;

@Component
public class PracticeRunner {
    private record Input(Practice.Language language, String source, List<List<Integer>> inputs, boolean trial) {}
    public record Outcome(String status, Integer value, String detail, String console) {
        public Outcome(String status, Integer value, String detail) { this(status, value, detail, null); }
    }
    public record Feedback(String status, Integer actual, String detail) {}
    public record Result(String verdict, List<Feedback> examples, boolean submitted) {}

    private final tools.jackson.databind.json.JsonMapper mapper = new tools.jackson.databind.json.JsonMapper();
    private final RestClient client;
    private final String key;

    public PracticeRunner(@Value("${PRACTICE_KEY:}") String key) {
        this.key = key;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(155000);
        this.client = RestClient.builder().requestFactory(factory).baseUrl("http://127.0.0.1:8091").build();
    }

    public Result run(Practice task, String source, boolean full) {
        var cases = new ArrayList<>(task.examples());
        if (full) cases.addAll(task.hidden());
        var pairs = cases.stream().map(c -> List.of(c.a(), c.b())).toList();
        return grade(cases, task.examples().size(), execute(new Input(task.language(), source, pairs, false)));
    }

    public Outcome trial(Practice.Language language, String source, int a, int b) {
        var results = execute(new Input(language, source, List.of(List.of(a, b)), true));
        if (results == null || results.length != 1) throw unavailable();
        validate(results[0]);
        return results[0];
    }

    private Outcome[] execute(Input input) {
        if (key.length() < 32) throw unavailable();
        try {
            return client.post().uri("/run").header("X-Runner-Key", key)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsBytes(input))
                    .retrieve().body(Outcome[].class);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private static void validate(Outcome result) {
        if (result == null || result.status() == null) throw unavailable();
        switch (result.status()) {
            case "OK" -> { if (result.value() == null) throw unavailable(); }
            case "TIME_LIMIT", "LIMIT", "INVALID_OUTPUT", "RUNTIME_ERROR", "COMPILATION_ERROR" -> {}
            default -> throw unavailable();
        }
    }

    static Result grade(List<Practice.Example> cases, int visible, Outcome[] results) {
        if (results == null || results.length != cases.size()) throw unavailable();
        var feedback = new ArrayList<Feedback>();
        String verdict = "ACCEPTED";
        for (int i = 0; i < results.length; i++) {
            var result = results[i];
            validate(result);
            String status = result.status();
            if ("OK".equals(status)) status = cases.get(i).expected().equals(result.value()) ? "ACCEPTED" : "WRONG_ANSWER";
            if (i < visible) feedback.add(new Feedback(status, result.value(), result.detail()));
            if ("ACCEPTED".equals(verdict) && !"ACCEPTED".equals(status)) {
                verdict = i < visible ? status : "HIDDEN_FAILED";
            }
        }
        return new Result(verdict, feedback, false);
    }

    static BusinessException unavailable() {
        return new BusinessException("RUNNER_UNAVAILABLE", "Проверка кода недоступна. Попытка не засчитана, повторите позже.");
    }
}
