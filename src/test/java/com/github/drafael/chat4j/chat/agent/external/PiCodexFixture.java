package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.json.JsonCodec;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Each > line waits for one client frame and checks fields by JSON pointer before responding. */
final class PiCodexFixture implements AgentEvents {
    final List<String> approvals = new ArrayList<>();
    final List<String> text = new ArrayList<>();
    final List<AgentActivity> updates = new ArrayList<>();
    final Map<String, AgentActivity> activities = new HashMap<>();
    Runnable onText = () -> {};
    boolean allow;

    static AgentInstallation script(Path workspace, String id, String script) throws IOException {
        Files.writeString(workspace.resolve("script"), script);
        var java = Path.of(System.getProperty("java.home"), "bin", SystemInfo.isWindows ? "java.exe" : "java");
        var args = List.of("--enable-preview", "-cp", System.getProperty("java.class.path"), PiCodexFixture.class.getName());
        return new AgentInstallation(id, id, java, args);
    }

    public static void main(String[] args) throws Exception {
        CompletableFuture.delayedExecutor(15, TimeUnit.SECONDS).execute(() -> System.exit(1));
        Files.write(Path.of("arguments"), List.of(args));
        var json = JsonCodec.standard();
        String id = "null";
        try (var reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            for (String line : Files.readAllLines(Path.of("script"))) {
                if (line.startsWith(">")) {
                    JsonNode request = json.read(reader.readLine(), JsonNode.class);
                    JsonNode expected = json.read(line.substring(1), JsonNode.class);
                    for (var field : expected.properties()) {
                        if (!field.getValue().equals(request.at(field.getKey()))) {
                            throw new AssertionError("Unexpected request: " + field.getKey());
                        }
                    }
                    id = json.writeString(request.path("id"));
                } else if (!line.isBlank()) {
                    System.out.println(line.replace("@id", id));
                }
            }
        }
    }

    @Override
    public void text(String delta) {
        text.add(delta);
        onText.run();
    }

    @Override
    public void activity(AgentActivity update) {
        updates.add(update);
        activities.put(update.id(), update);
    }

    @Override
    public boolean approve(String title, String action) {
        approvals.add(action);
        return allow;
    }

    @Override
    public boolean cancelled() {
        return false;
    }
}
