package com.github.drafael.chat4j.chat.agent.external;

import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static java.util.Collections.emptyList;
import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.tuple;

class AgentDiscoveryTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Discovery finds each supported launcher once in PATH order without executing it")
    void discover_duplicatePaths_returnsFixedLaunchArgumentsWithoutStartingAgents() throws Exception {
        var settings = new SettingsRepository(tempDir.resolve("settings.properties"));
        var first = Files.createDirectory(tempDir.resolve("first bin"));
        var launcher = executable(first, "opencode");
        for (String name : List.of("opencode", "copilot", "gemini", "pi", "codex", "claude-agent-acp")) {
            executable(tempDir, name);
        }

        var installations = installations(settings, first, tempDir, first);

        assertThat(installations).extracting(AgentInstallation::id, AgentInstallation::arguments).containsExactly(
                tuple("opencode", List.of("acp")),
                tuple("copilot", List.of("--acp", "--stdio")),
                tuple("gemini", List.of("--acp")),
                tuple("pi", List.of("--mode", "rpc")),
                tuple("codex", List.of("app-server", "--listen", "stdio://")),
                tuple("claude", emptyList())
        );
        assertThat(installations.getFirst().executable()).isEqualTo(launcher);
        assertThat(tempDir.resolve("started")).doesNotExist();
    }

    @Test
    @DisplayName("An explicit path stays pinned even when missing, replaced or reset")
    void discover_overrideDisappears_doesNotSilentlyUsePath() throws Exception {
        var settings = new SettingsRepository(tempDir.resolve("settings.properties"));
        var fallback = executable(tempDir, "opencode");
        var manual = executable(tempDir, "my agent");
        AgentDiscovery.setOverride(settings, "opencode", manual);
        assertThat(installations(settings, tempDir)).extracting(AgentInstallation::executable).containsExactly(manual);

        Files.delete(manual);
        assertThat(installations(settings, tempDir)).isEmpty();
        Files.createDirectory(manual);
        assertThat(installations(settings, tempDir)).isEmpty();
        Files.delete(manual);
        executable(tempDir, "my agent");
        assertThat(installations(settings, tempDir)).extracting(AgentInstallation::executable).containsExactly(manual);

        AgentDiscovery.setOverride(settings, "opencode", null);
        assertThat(installations(settings, tempDir)).extracting(AgentInstallation::executable).containsExactly(fallback);
    }

    @Test
    @DisplayName("The raw Claude CLI, copilot-cli and command shims are not supported launch routes")
    void discover_unsupportedLaunchers_rejectsAutomaticAndManualSelection() throws Exception {
        var settings = new SettingsRepository(tempDir.resolve("settings.properties"));
        var claude = executable(tempDir, "claude");
        executable(tempDir, "copilot-cli");
        var shim = Files.writeString(tempDir.resolve("copilot.cmd"), "@echo off");
        shim.toFile().setExecutable(true);

        assertThat(installations(settings, tempDir)).isEmpty();
        assertThatIllegalArgumentException().isThrownBy(() -> AgentDiscovery.setOverride(settings, "claude", claude));
        assertThatIllegalArgumentException().isThrownBy(() -> AgentDiscovery.setOverride(settings, "copilot", shim));
        assertThatIllegalArgumentException().isThrownBy(() -> AgentDiscovery.setOverride(settings, "pi", Path.of("pi")));
    }

    @Test
    @DisplayName("Launchers get the bootstrap PATH, not relative or project paths, credentials or injection variables")
    void safeEnvironment_mixedBootstrapValues_keepsOnlyAllowedEntries() {
        String path = String.join(
                File.pathSeparator,
                "", ".", "relative", Path.of("").toAbsolutePath().toString(),
                tempDir.resolve("node_modules/.bin").toString(), tempDir.toString(), tempDir.toString()
        );
        var source = Map.of(
                "PATH", path,
                "HOME", tempDir.toString(),
                "LANG", "en_US.UTF-8",
                "OPENAI_API_KEY", "synthetic",
                "GH_TOKEN", "synthetic",
                "NODE_OPTIONS", "synthetic",
                "LD_PRELOAD", "synthetic"
        );

        assertThat(AgentDiscovery.safeEnvironment(source)).containsExactlyInAnyOrderEntriesOf(
                Map.of("PATH", tempDir.toString(), "HOME", tempDir.toString(), "LANG", "en_US.UTF-8")
        );
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("A launcher symlink retains its name, but neither its path nor target may be inside the workspace")
    void isWorkspaceLocal_launcherSymlink_checksBothPathsWithoutRewritingTheCommand() throws Exception {
        var settings = new SettingsRepository(tempDir.resolve("settings.properties"));
        var workspace = Files.createDirectory(tempDir.resolve("workspace"));
        var actual = executable(workspace, "binary");
        var symlink = Files.createSymbolicLink(tempDir.resolve("opencode"), actual);
        var launcher = installations(settings, tempDir).getFirst();

        assertThat(launcher.executable()).isEqualTo(symlink);
        assertThat(AgentDiscovery.isWorkspaceLocal(launcher, workspace)).isTrue();
        assertThat(AgentDiscovery.isWorkspaceLocal(launcher, Files.createDirectory(tempDir.resolve("other")))).isFalse();
        Files.createSymbolicLink(workspace.resolve("pi"), executable(tempDir, "other-binary"));
        assertThat(AgentDiscovery.isWorkspaceLocal(installations(settings, workspace).getFirst(), workspace)).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @DisplayName("A Windows native launcher wins over npm shell scripts and extensionless shims")
    void discover_windowsShimsAndNativeExecutable_usesExeOnly() throws Exception {
        var settings = new SettingsRepository(tempDir.resolve("settings.properties"));
        Files.writeString(tempDir.resolve("copilot"), "shell script");
        Files.writeString(tempDir.resolve("copilot.bat"), "@echo off");
        var nativeLauncher = executable(tempDir, "copilot");
        var environment = AgentDiscovery.safeEnvironment(Map.of("Path", "\"" + tempDir + "\"", "PathExt", ".BAT;.EXE"));

        assertThat(AgentDiscovery.discover(settings, environment))
                .extracting(AgentInstallation::executable)
                .containsExactly(nativeLauncher);
    }

    private List<AgentInstallation> installations(SettingsRepository settings, Path... directories) {
        String path = Arrays.stream(directories).map(Path::toString).collect(joining(File.pathSeparator));
        var environment = AgentDiscovery.safeEnvironment(Map.of("PATH", path));
        return AgentDiscovery.discover(settings, environment);
    }

    private Path executable(Path directory, String name) throws IOException {
        var file = directory.resolve(SystemInfo.isWindows ? name + ".exe" : name);
        Files.writeString(file, "#!/bin/sh\n: > '" + tempDir.resolve("started") + "'\n");
        file.toFile().setExecutable(true);
        return file;
    }
}
