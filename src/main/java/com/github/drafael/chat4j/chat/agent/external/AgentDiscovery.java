package com.github.drafael.chat4j.chat.agent.external;

import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import com.github.drafael.chat4j.provider.support.ProcessCommandSupport;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import lombok.NonNull;
import org.apache.commons.lang3.StringUtils;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static java.util.stream.Collectors.joining;

/** Resolves direct launchers from local settings and the bootstrapped login PATH, without starting any processes. */
public final class AgentDiscovery {

    private static final String EXECUTABLE_PREFIX = "chat4j.agent.executable.";
    private static final List<Agent> CATALOG = List.of(
            new Agent("opencode", "OpenCode", List.of("acp")),
            new Agent("copilot", "GitHub Copilot CLI", List.of("--acp", "--stdio")),
            new Agent("gemini", "Gemini CLI", List.of("--acp")),
            new Agent("pi", "Pi", List.of("--mode", "rpc")),
            new Agent("codex", "Codex", List.of("app-server", "--listen", "stdio://")),
            new Agent("claude", "Claude Code", emptyList())
    );
    private static final Set<String> ENVIRONMENT_NAMES = Set.of(
            "PATH", "HOME", "USER", "LOGNAME", "LANG", "LC_ALL", "LC_CTYPE", "TMPDIR", "TMP", "TEMP",
            "XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME", "XDG_STATE_HOME", "XDG_RUNTIME_DIR",
            "USERPROFILE", "APPDATA", "LOCALAPPDATA", "SYSTEMROOT", "WINDIR", "COMSPEC", "PATHEXT"
    );
    private static volatile AgentDiscovery current = new AgentDiscovery(null, System.getenv());

    private final SettingsRepository settings;
    private final Map<String, String> environment;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private AgentDiscovery(SettingsRepository settings, Map<String, String> subprocessEnvironment) {
        this.settings = settings;
        this.environment = safeEnvironment(subprocessEnvironment);
    }

    public static void configure(@NonNull SettingsRepository settings, @NonNull Map<String, String> subprocessEnvironment) {
        current = new AgentDiscovery(settings, subprocessEnvironment);
    }

    public static Map<String, String> environment() {
        return current.environment;
    }

    public static AutoCloseable onChange(@NonNull Runnable listener) {
        List<Runnable> listeners = current.listeners;
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    public static void refresh() {
        current.listeners.forEach(Runnable::run);
    }

    /** Blocking filesystem lookup. A missing explicit override must never fall back to another installation. */
    public static List<AgentInstallation> discover() {
        AgentDiscovery discovery = current;
        return discover(discovery.settings, discovery.environment);
    }

    static List<AgentInstallation> discover(SettingsRepository settings, Map<String, String> environment) {
        return scan(settings, environment).stream()
                .map(Candidate::installation)
                .filter(Objects::nonNull)
                .toList();
    }

    public static List<Candidate> candidates(@NonNull SettingsRepository settings) {
        return scan(settings, current.environment);
    }

    private static List<Candidate> scan(SettingsRepository settings, Map<String, String> environment) {
        Map<String, String> overrides = settings == null ? emptyMap() : settings.findByPrefix(EXECUTABLE_PREFIX);
        return CATALOG.stream()
                .map(agent -> agent.resolve(overrides.get(EXECUTABLE_PREFIX + agent.id()), environment))
                .toList();
    }

    public static void setOverride(@NonNull SettingsRepository settings, @NonNull String id, Path executable) {
        Agent agent = CATALOG.stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
        if (executable == null) {
            settings.remove(EXECUTABLE_PREFIX + id);
        } else if (agent.accepts(executable)) {
            settings.put(EXECUTABLE_PREFIX + id, executable.toString());
        } else {
            throw new IllegalArgumentException("Select a directly executable agent launcher.");
        }
    }

    /** Check again on the launch worker, once the conversation's actual workspace is known. */
    public static boolean isWorkspaceLocal(@NonNull AgentInstallation installation, @NonNull Path workspace) {
        Path executable = installation.executable();
        try {
            Path realWorkspace = workspace.toRealPath();
            return executable.normalize().startsWith(workspace.toAbsolutePath().normalize())
                    || executable.getParent().toRealPath().startsWith(realWorkspace)
                    || executable.toRealPath().startsWith(realWorkspace);
        } catch (IOException e) {
            // A missing launcher or workspace cannot safely be used for a new session.
            return true;
        }
    }

    static Map<String, String> safeEnvironment(Map<String, String> source) {
        Map<String, String> safe = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            String name = SystemInfo.isWindows ? key.toUpperCase(Locale.ROOT) : key;
            if (ENVIRONMENT_NAMES.contains(name)) {
                safe.put(name, value);
            }
        });
        safe.put("PATH", Arrays.stream(safe.getOrDefault("PATH", "").split(File.pathSeparator))
                .map(String::trim)
                .map(entry -> SystemInfo.isWindows ? StringUtils.unwrap(entry, '"') : entry)
                .map(AgentDiscovery::absolutePath)
                .filter(Objects::nonNull)
                .map(Path::normalize)
                .filter(AgentDiscovery::isSearchDirectory)
                .distinct()
                .map(Path::toString)
                .collect(joining(File.pathSeparator)));
        return Map.copyOf(safe);
    }

    private static boolean isSearchDirectory(Path directory) {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        // Packaged applications may start in / or the user's home, both ancestors of legitimate installs.
        boolean project = cwd.getParent() != null && !cwd.equals(Path.of(System.getProperty("user.home")));
        if (directory.equals(cwd) || (project && directory.startsWith(cwd))) {
            return false;
        }
        return !directory.endsWith("node_modules/.bin") && !directory.endsWith(".venv/bin")
                && !directory.endsWith(".venv/Scripts");
    }

    private static Path absolutePath(String value) {
        try {
            Path path = Path.of(value);
            return path.isAbsolute() ? path : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    public record Candidate(String id, String displayName, String path, boolean overridden, AgentInstallation installation) {
    }

    private record Agent(String id, String displayName, List<String> arguments) {
        private String launcher() {
            String name = id.equals("claude") ? "claude-agent-acp" : id;
            // An extensionless npm shim can precede a native executable in the very same directory.
            return SystemInfo.isWindows ? name + ".exe" : name;
        }

        private Candidate resolve(String override, Map<String, String> environment) {
            boolean overridden = override != null;
            String path = overridden ? override
                    : ProcessCommandSupport.findDirectExecutable(launcher(), environment).orElse("");
            Path executable = absolutePath(path);
            AgentInstallation installation = executable != null && accepts(executable)
                    ? new AgentInstallation(id, displayName, executable, arguments)
                    : null;
            return new Candidate(id, displayName, path, overridden, installation);
        }

        private boolean accepts(Path executable) {
            if (!executable.isAbsolute() || !Files.isRegularFile(executable) || !Files.isExecutable(executable)
                    || !ProcessCommandSupport.isDirectExecutable(executable)) {
                return false;
            }
            String name = executable.getFileName().toString();
            return (!SystemInfo.isWindows || name.toLowerCase(Locale.ROOT).endsWith(".exe"))
                    && (!id.equals("claude") || name.equalsIgnoreCase(launcher()));
        }
    }
}
