package com.example.blackscreen6;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

public class WebApp implements StreamStatusListener {
    private static final int DEFAULT_PORT = 8080;

    private volatile StreamProcessor streamProcessor;
    private volatile boolean streamActive = false;
    private volatile String lastStatusMessage = "Idle";

    public static void main(String[] args) throws IOException {
        new WebApp().start();
    }

    private void start() throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", String.valueOf(DEFAULT_PORT)).trim());
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", this::handleStatic);
        server.createContext("/api/status", this::handleStatus);
        server.createContext("/api/start", this::handleStart);
        server.createContext("/api/stop", this::handleStop);
        server.createContext("/api/email", this::handleEmail);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        System.out.println("Black Screen Detector web app listening on http://0.0.0.0:" + port);
    }

    @Override
    public void onStreamStatusChanged(boolean isActive) {
        streamActive = isActive;
        lastStatusMessage = isActive ? "Stream is active" : "Stream is inactive";
    }

    private void handleStatus(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            send(exchange, 405, jsonError("Method not allowed"));
            return;
        }
        send(exchange, 200, statusJson());
    }

    private void handleStart(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            send(exchange, 405, jsonError("Method not allowed"));
            return;
        }

        Map<String, String> body = parseJson(readBody(exchange));
        String udpAddress = body.getOrDefault("udpAddress", "udp://@224.2.2.2:1234").trim();
        int blackIntensity = parseInt(body.get("blackIntensity"), 30);

        if (udpAddress.isEmpty()) {
            send(exchange, 400, jsonError("udpAddress is required"));
            return;
        }

        stopCurrentProcessor();
        streamProcessor = new StreamProcessor(udpAddress, this, blackIntensity);
        streamProcessor.startStreamProcessing();
        lastStatusMessage = "Started stream processing";
        send(exchange, 202, statusJson());
    }

    private void handleStop(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            send(exchange, 405, jsonError("Method not allowed"));
            return;
        }

        stopCurrentProcessor();
        streamActive = false;
        lastStatusMessage = "Stopped stream processing";
        send(exchange, 200, statusJson());
    }

    private void handleEmail(HttpExchange exchange) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            send(exchange, 405, jsonError("Method not allowed"));
            return;
        }

        Map<String, String> body = parseJson(readBody(exchange));
        EmailUtil.sendEmail(
                body.getOrDefault("toAddress", ""),
                body.getOrDefault("subject", "Black Screen Detector"),
                body.getOrDefault("message", ""),
                body.getOrDefault("fromEmail", ""),
                body.getOrDefault("password", "")
        );
        send(exchange, 202, "{\"message\":\"Email send requested\"}");
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            send(exchange, 405, jsonError("Method not allowed"));
            return;
        }

        String path = exchange.getRequestURI().getPath();
        if ("/".equals(path)) {
            path = "/index.html";
        }

        if (path.contains("..")) {
            send(exchange, 400, jsonError("Invalid path"));
            return;
        }

        try (InputStream resource = WebApp.class.getResourceAsStream("/web" + path)) {
            if (resource == null) {
                send(exchange, 404, jsonError("Not found"));
                return;
            }
            byte[] bytes = resource.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", contentType(path));
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream response = exchange.getResponseBody()) {
                response.write(bytes);
            }
        }
    }

    private void stopCurrentProcessor() {
        StreamProcessor processor = streamProcessor;
        if (processor != null) {
            processor.shutdown();
        }
        streamProcessor = null;
    }

    private String statusJson() {
        StreamProcessor processor = streamProcessor;
        boolean running = processor != null && processor.isWorking();
        boolean active = processor != null ? processor.isActive() : streamActive;
        String message = processor != null ? processor.getLastMessage() : lastStatusMessage;

        return "{"
                + "\"running\":" + running + ","
                + "\"active\":" + active + ","
                + "\"udpAddress\":\"" + escape(processor != null ? processor.getUdpAddress() : "") + "\","
                + "\"blackIntensity\":" + (processor != null ? processor.getBlackIntensity() : 30) + ","
                + "\"streamStartAttempt\":" + (processor != null ? processor.getStreamStartAttempt() : 0) + ","
                + "\"blackFrameCounter\":" + (processor != null ? processor.getBlackFrameCounter() : 0) + ","
                + "\"frozenFrameCounter\":" + (processor != null ? processor.getFrozenFrameCounter() : 0) + ","
                + "\"message\":\"" + escape(message) + "\""
                + "}";
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream requestBody = exchange.getRequestBody()) {
            return new String(requestBody.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> parseJson(String json) {
        Map<String, String> values = new HashMap<>();
        String trimmed = json == null ? "" : json.trim();
        if (trimmed.startsWith("{")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.endsWith("}")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }

        for (String part : trimmed.split(",")) {
            String[] keyValue = part.split(":", 2);
            if (keyValue.length == 2) {
                values.put(unquote(keyValue[0].trim()), unquote(keyValue[1].trim()));
            }
        }
        return values;
    }

    private static String unquote(String value) {
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
            value = value.substring(1, value.length() - 1);
        }
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static int parseInt(String value, int defaultValue) {
        try {
            return value == null ? defaultValue : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static void send(HttpExchange exchange, int statusCode, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream response = exchange.getResponseBody()) {
            response.write(bytes);
        }
    }

    private static String jsonError(String message) {
        return "{\"error\":\"" + escape(message) + "\"}";
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String contentType(String path) {
        if (path.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (path.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        return "text/html; charset=utf-8";
    }
}
