package com.github.drafael.chat4j.chat.agent.external;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Disposable Java child, driven by a workspace-local script. Each '?' consumes one client frame. */
public final class AcpScript {
    public static AgentInstallation installation(Path workspace, String script) throws Exception {
        Files.writeString(workspace.resolve("script"), script);
        String classes = classPath(AcpScript.class) + File.pathSeparator + classPath(AgentInstallation.class);
        Path java = Path.of(ProcessHandle.current().info().command().orElseThrow());
        return new AgentInstallation("opencode", "Fixture", java, List.of("-cp", classes, AcpScript.class.getName()));
    }

    private static Path classPath(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    public static void main(String[] args) throws Exception {
        CompletableFuture.delayedExecutor(15, TimeUnit.SECONDS).execute(() -> System.exit(1));
        if (args.length > 0) {
            System.out.println("{\"pid\":" + ProcessHandle.current().pid() + "}");
            new CountDownLatch(1).await();
            return;
        }
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line : Files.readAllLines(Path.of("script"))) {
            switch (line) {
                case "?" -> {
                    String frame = input.readLine();
                    if (frame == null) {
                        return;
                    }
                    Files.writeString(Path.of("requests"), frame + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
                case "environment" -> {
                    System.err.println("synthetic private diagnostics");
                    boolean filtered = "present".equals(System.getenv("TEST_MARKER")) && System.getenv("PATH") == null;
                    System.out.println("{\"filtered\":" + filtered + "}");
                }
                case "spawn" -> new ProcessBuilder(
                        ProcessHandle.current().info().command().orElseThrow(),
                        "-cp", System.getProperty("java.class.path"), AcpScript.class.getName(), "child"
                ).inheritIO().start();
                case "hold" -> {
                    Files.createFile(Path.of("holding"));
                    new CountDownLatch(1).await();
                }
                case "disconnect" -> {
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (Files.notExists(Path.of("disconnect")) && System.nanoTime() < deadline) {
                        Thread.sleep(10);
                    }
                    return;
                }
                default -> System.out.println(line);
            }
        }
    }
}
