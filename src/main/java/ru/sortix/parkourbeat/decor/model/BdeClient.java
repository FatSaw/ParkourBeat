package ru.sortix.parkourbeat.decor.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.NonNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Загрузка экспорта с block-display.com по шестизначному коду
 * ({@code GET https://www.block-display.com/server-api?id=123456&tag=pb}).
 * Код живёт 10 минут после «Экспорт на сервер», ключ не нужен.
 */
public final class BdeClient {
    public static final String MODELS_URL = "https://www.block-display.com/browse?type=models";
    private static final String API = "https://www.block-display.com/server-api";
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private BdeClient() {
    }

    /** Ошибка загрузки с понятной причиной. */
    public static final class Failure extends RuntimeException {
        public final int status;
        public final int retryAfter;

        Failure(int status, int retryAfter, String message) {
            super(message);
            this.status = status;
            this.retryAfter = retryAfter;
        }
    }

    @NonNull
    public static CompletableFuture<JsonObject> fetch(@NonNull String code) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(API + "?id=" + code + "&tag=pb"))
            .timeout(Duration.ofSeconds(20))
            .header("User-Agent", "ParkourBeat")
            .GET()
            .build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            int status = response.statusCode();
            if (status == 429) {
                int retry = (int) response.headers().firstValueAsLong("Retry-After").orElse(30);
                throw new Failure(status, retry, "rate limit");
            }
            if (status != 200) throw new Failure(status, 0, "HTTP " + status);
            JsonObject json = new JsonParser().parse(response.body()).getAsJsonObject();
            if (!json.has("content") || !json.get("content").isJsonObject()) throw new Failure(status, 0, "no content");
            return json;
        });
    }
}
