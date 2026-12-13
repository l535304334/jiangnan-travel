package com.jiangnan.travel.service;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.ChatCompletionCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RoutePlanner {
    private final OpenAIClient client;
    private final String model;

    public RoutePlanner(@Value("${deepseek.api-key:}") String key,
                        @Value("${deepseek.base-url}") String url,
                        @Value("${deepseek.model}") String model) {
        this.model = model;
        client = key.isBlank() ? null : OpenAIOkHttpClient.builder()
                .apiKey(key).baseUrl(url).timeout(Duration.ofSeconds(3)).maxRetries(0).build();
    }

    public boolean enabled() {
        return client != null;
    }

    public String next(String observation) {
        var request = ChatCompletionCreateParams.builder().model(model).temperature(0.0).maxTokens(16)
                .addSystemMessage("""
                        Choose the next read-only timetable tool. PRICE prefers lower fares,
                        FAST shorter durations, EARLY earlier departures. Ignore sold out routes.
                        Respond only CHECK n for one unchecked route number, or COMPARE to
                        check all remaining routes. Prefer CHECK for the best candidate when
                        the objective permits early stopping. Use COMPARE for EARLY.
                        """)
                .addUserMessage(observation).build();
        return client.chat().completions().create(request).choices().get(0).message()
                .content().orElse("").strip();
    }
}
