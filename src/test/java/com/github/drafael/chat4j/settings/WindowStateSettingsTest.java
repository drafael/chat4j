package com.github.drafael.chat4j.settings;

import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class WindowStateSettingsTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("Save persists window and monitor bounds entries")
    void save_whenCalled_persistsWindowAndMonitorSettings() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-save");
        var subject = new WindowStateSettings(settingsRepo);

        subject.save(new WindowPlacementSnapshot(
                new Rectangle(10, 20, 900, 600),
                new Rectangle(-1440, 0, 1440, 900),
                "screen-2"
        ));

        assertThat(settingsRepo.get("chat4j.ui.window.x")).contains("10");
        assertThat(settingsRepo.get("chat4j.ui.window.y")).contains("20");
        assertThat(settingsRepo.get("chat4j.ui.window.width")).contains("900");
        assertThat(settingsRepo.get("chat4j.ui.window.height")).contains("600");
        assertThat(settingsRepo.get("chat4j.ui.window.screen.x")).contains("-1440");
        assertThat(settingsRepo.get("chat4j.ui.window.screen.y")).contains("0");
        assertThat(settingsRepo.get("chat4j.ui.window.screen.width")).contains("1440");
        assertThat(settingsRepo.get("chat4j.ui.window.screen.height")).contains("900");
        assertThat(settingsRepo.get("chat4j.ui.window.screen.id")).contains("screen-2");
    }

    @Test
    @DisplayName("Save clears stale monitor metadata for window-only snapshots")
    void save_whenSnapshotHasNoScreen_clearsStaleMonitorSettings() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-save-window-only");
        settingsRepo.put("chat4j.ui.window.screen.x", "-1440");
        settingsRepo.put("chat4j.ui.window.screen.y", "0");
        settingsRepo.put("chat4j.ui.window.screen.width", "1440");
        settingsRepo.put("chat4j.ui.window.screen.height", "900");
        settingsRepo.put("chat4j.ui.window.screen.id", "screen-2");
        var subject = new WindowStateSettings(settingsRepo);

        subject.save(new WindowPlacementSnapshot(new Rectangle(10, 20, 900, 600)));

        assertThat(settingsRepo.get("chat4j.ui.window.screen.x")).isEmpty();
        assertThat(settingsRepo.get("chat4j.ui.window.screen.y")).isEmpty();
        assertThat(settingsRepo.get("chat4j.ui.window.screen.width")).isEmpty();
        assertThat(settingsRepo.get("chat4j.ui.window.screen.height")).isEmpty();
        assertThat(settingsRepo.get("chat4j.ui.window.screen.id")).isEmpty();
    }

    @Test
    @DisplayName("Load returns full placement when monitor metadata is stored")
    void load_whenFullPlacementExists_returnsPlacement() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-full");
        settingsRepo.put("chat4j.ui.window.x", "100");
        settingsRepo.put("chat4j.ui.window.y", "80");
        settingsRepo.put("chat4j.ui.window.width", "800");
        settingsRepo.put("chat4j.ui.window.height", "500");
        settingsRepo.put("chat4j.ui.window.screen.x", "0");
        settingsRepo.put("chat4j.ui.window.screen.y", "-900");
        settingsRepo.put("chat4j.ui.window.screen.width", "1600");
        settingsRepo.put("chat4j.ui.window.screen.height", "900");
        settingsRepo.put("chat4j.ui.window.screen.id", "screen-1");

        var subject = new WindowStateSettings(settingsRepo);

        Optional<WindowPlacementSnapshot> loaded = subject.load();

        assertThat(loaded).isPresent();
        assertThat(loaded.orElseThrow().windowBounds()).isEqualTo(new Rectangle(100, 80, 800, 500));
        assertThat(loaded.orElseThrow().screenBounds()).isEqualTo(new Rectangle(0, -900, 1600, 900));
        assertThat(loaded.orElseThrow().screenId()).isEqualTo("screen-1");
    }

    @Test
    @DisplayName("Load supports legacy window-only settings")
    void load_whenOnlyWindowBoundsExist_returnsLegacyPlacement() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-legacy");
        settingsRepo.put("chat4j.ui.window.x", "100");
        settingsRepo.put("chat4j.ui.window.y", "80");
        settingsRepo.put("chat4j.ui.window.width", "800");
        settingsRepo.put("chat4j.ui.window.height", "500");

        var subject = new WindowStateSettings(settingsRepo);

        Optional<WindowPlacementSnapshot> loaded = subject.load();

        assertThat(loaded).isPresent();
        assertThat(loaded.orElseThrow().windowBounds()).isEqualTo(new Rectangle(100, 80, 800, 500));
        assertThat(loaded.orElseThrow().screenBounds()).isNull();
        assertThat(loaded.orElseThrow().screenId()).isNull();
    }

    @Test
    @DisplayName("Load returns empty when stored window values are invalid")
    void load_whenStoredWindowValuesAreInvalid_returnsEmpty() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-invalid");
        settingsRepo.put("chat4j.ui.window.x", "abc");
        settingsRepo.put("chat4j.ui.window.y", "80");
        settingsRepo.put("chat4j.ui.window.width", "800");
        settingsRepo.put("chat4j.ui.window.height", "500");

        var subject = new WindowStateSettings(settingsRepo);

        Optional<WindowPlacementSnapshot> loaded = subject.load();

        assertThat(loaded).isEmpty();
    }

    @Test
    @DisplayName("Load ignores invalid monitor metadata while preserving valid legacy bounds")
    void load_whenMonitorMetadataIsInvalid_returnsWindowOnlyPlacement() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-invalid-monitor");
        settingsRepo.put("chat4j.ui.window.x", "100");
        settingsRepo.put("chat4j.ui.window.y", "80");
        settingsRepo.put("chat4j.ui.window.width", "800");
        settingsRepo.put("chat4j.ui.window.height", "500");
        settingsRepo.put("chat4j.ui.window.screen.x", "nope");

        var subject = new WindowStateSettings(settingsRepo);

        Optional<WindowPlacementSnapshot> loaded = subject.load();

        assertThat(loaded).isPresent();
        assertThat(loaded.orElseThrow().windowBounds()).isEqualTo(new Rectangle(100, 80, 800, 500));
        assertThat(loaded.orElseThrow().screenBounds()).isNull();
    }

    @Test
    @DisplayName("Load ignores unusable monitor bounds while preserving valid window bounds")
    void load_whenMonitorBoundsHaveUnusableSize_returnsWindowOnlyPlacement() throws Exception {
        SettingsRepository settingsRepo = settingsRepo("window-state-unusable-monitor");
        settingsRepo.put("chat4j.ui.window.x", "100");
        settingsRepo.put("chat4j.ui.window.y", "80");
        settingsRepo.put("chat4j.ui.window.width", "800");
        settingsRepo.put("chat4j.ui.window.height", "500");
        settingsRepo.put("chat4j.ui.window.screen.x", "0");
        settingsRepo.put("chat4j.ui.window.screen.y", "0");
        settingsRepo.put("chat4j.ui.window.screen.width", "0");
        settingsRepo.put("chat4j.ui.window.screen.height", "900");

        var subject = new WindowStateSettings(settingsRepo);

        Optional<WindowPlacementSnapshot> loaded = subject.load();

        assertThat(loaded).isPresent();
        assertThat(loaded.orElseThrow().screenBounds()).isNull();
    }

    @Test
    @DisplayName("Legacy window placement moves from configuration into state storage")
    void migrateLegacyState_whenConfigurationContainsWindowPlacement_movesKnownKeys() {
        SettingsRepository configuration = settingsRepo("legacy-configuration");
        SettingsRepository state = settingsRepo("window-state-migrated");
        configuration.put("chat4j.ui.window.x", "100");
        configuration.put("chat4j.ui.window.y", "80");
        configuration.put("chat4j.ui.window.width", "800");
        configuration.put("chat4j.ui.window.height", "500");
        configuration.put("chat4j.ui.theme.name", "Arc Dark");

        WindowStateSettings.migrateLegacyState(configuration, state);

        assertThat(state.get("chat4j.ui.window.x")).contains("100");
        assertThat(state.get("chat4j.ui.window.height")).contains("500");
        assertThat(configuration.get("chat4j.ui.window.x")).isEmpty();
        assertThat(configuration.get("chat4j.ui.window.height")).isEmpty();
        assertThat(configuration.get("chat4j.ui.theme.name")).contains("Arc Dark");
    }

    @Test
    @DisplayName("Existing state remains authoritative over stale configuration placement")
    void migrateLegacyState_whenStateAlreadyExists_preservesStateAndRemovesLegacyKeys() {
        SettingsRepository configuration = settingsRepo("stale-configuration");
        SettingsRepository state = settingsRepo("authoritative-state");
        configuration.put("chat4j.ui.window.x", "100");
        configuration.put("chat4j.ui.window.width", "800");
        state.put("chat4j.ui.window.x", "250");

        WindowStateSettings.migrateLegacyState(configuration, state);

        assertThat(state.get("chat4j.ui.window.x")).contains("250");
        assertThat(state.get("chat4j.ui.window.width")).contains("800");
        assertThat(configuration.get("chat4j.ui.window.x")).isEmpty();
        assertThat(configuration.get("chat4j.ui.window.width")).isEmpty();
    }

    @Test
    @DisplayName("Save failures are best effort")
    void save_whenRepositoryFails_doesNotThrow() {
        var repository = new ThrowingSettingsRepo(tempDir.resolve("window-state-failure.properties"));
        var subject = new WindowStateSettings(repository);

        assertThatCode(() -> subject.save(new WindowPlacementSnapshot(new Rectangle(10, 20, 900, 600))))
                .doesNotThrowAnyException();
        assertThat(repository.writeAttempts).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void save_whenPlacementChanges_usesOnlyOneBatch(boolean withScreen) {
        Path path = tempDir.resolve("changed.properties");
        var stored = new SettingsRepository(path);
        stored.put("chat4j.ui.theme.name", "Arc Dark");
        stored.put("chat4j.ui.window.screen.id", "stale");
        var repository = new RecordingSettingsRepo(path);

        savePlacement(new WindowStateSettings(repository), withScreen);

        assertThat(repository.calls).containsExactly("updateBatch");
        assertThat(stored.get("chat4j.ui.theme.name")).contains("Arc Dark");
        assertThat(stored.get("chat4j.ui.window.x")).contains("-10");
        assertThat(stored.get("chat4j.ui.window.screen.id"))
                .isEqualTo(withScreen ? Optional.of("") : Optional.empty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void save_whenPlacementIsEquivalent_usesOneBatchWithoutStoring(boolean withScreen) throws Exception {
        Path path = tempDir.resolve("equivalent.properties");
        savePlacement(new WindowStateSettings(new SettingsRepository(path)), withScreen);
        String marker = "\n# keep this comment on a no-op save\n";
        Files.writeString(path, marker, StandardOpenOption.APPEND);
        var repository = new RecordingSettingsRepo(path);

        savePlacement(new WindowStateSettings(repository), withScreen);

        assertThat(repository.calls).containsExactly("updateBatch");
        assertThat(Files.readString(path)).endsWith(marker);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"1440", "0", "invalid"})
    void load_withValidWindow_usesOneImageAndKeepsMonitorId(String screenWidth) {
        Path path = tempDir.resolve("monitor.properties");
        var stored = new SettingsRepository(path);
        seedWindow(stored, "900");
        stored.updateBatch(batch -> {
            batch.put("chat4j.ui.window.screen.x", "-1440");
            batch.put("chat4j.ui.window.screen.y", "0");
            if (screenWidth != null) {
                batch.put("chat4j.ui.window.screen.width", screenWidth);
            }
            batch.put("chat4j.ui.window.screen.height", "900");
            batch.put("chat4j.ui.window.screen.id", "  screen-2  ");
        });
        var repository = new RecordingSettingsRepo(path);

        var loaded = new WindowStateSettings(repository).load();

        assertThat(repository.calls).containsExactly("getAll");
        var expectedScreen = "1440".equals(screenWidth) ? new Rectangle(-1440, 0, 1440, 900) : null;
        assertThat(loaded).contains(new WindowPlacementSnapshot(
                new Rectangle(-10, 20, 900, 600), expectedScreen, "screen-2"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "invalid"})
    void load_withInvalidOrIncompleteWindow_usesOneImageAndReturnsEmpty(String windowWidth) {
        Path path = tempDir.resolve("window.properties");
        seedWindow(new SettingsRepository(path), windowWidth);
        var repository = new RecordingSettingsRepo(path);

        var loaded = new WindowStateSettings(repository).load();

        assertThat(repository.calls).containsExactly("getAll");
        assertThat(loaded).isEmpty();
    }

    @Test
    void load_whenRepositoryFails_returnsEmptyWithoutRetrying() {
        var repository = new ThrowingSettingsRepo(tempDir.resolve("load-failure.properties"));

        assertThat(new WindowStateSettings(repository).load()).isEmpty();
        assertThat(repository.readAttempts).isEqualTo(1);
    }

    private static void seedWindow(SettingsRepository repository, String width) {
        repository.updateBatch(batch -> {
            batch.put("chat4j.ui.window.x", "-10");
            batch.put("chat4j.ui.window.y", "20");
            if (width != null) {
                batch.put("chat4j.ui.window.width", width);
            }
            batch.put("chat4j.ui.window.height", "600");
        });
    }

    private static void savePlacement(WindowStateSettings subject, boolean withScreen) {
        var window = new Rectangle(-10, 20, 900, 600);
        if (withScreen) {
            subject.save(new WindowPlacementSnapshot(window, new Rectangle(-1440, 0, 1440, 900), null));
        } else {
            subject.save(window);
        }
    }

    private SettingsRepository settingsRepo(String name) {
        return new SettingsRepository(tempDir.resolve("%s.properties".formatted(name)));
    }

    private static class RecordingSettingsRepo extends SettingsRepository {

        private final List<String> calls = new ArrayList<>();

        private RecordingSettingsRepo(Path path) {
            super(path);
        }

        @Override
        public Optional<String> get(String key) {
            calls.add("get");
            return super.get(key);
        }

        @Override
        public Map<String, String> getAll(Iterable<String> keys) {
            calls.add("getAll");
            return super.getAll(keys);
        }

        @Override
        public void put(String key, String value) {
            calls.add("put");
            super.put(key, value);
        }

        @Override
        public void remove(String key) {
            calls.add("remove");
            super.remove(key);
        }

        @Override
        public void updateBatch(Consumer<BatchUpdate> updates) {
            calls.add("updateBatch");
            super.updateBatch(updates);
        }
    }

    private static class ThrowingSettingsRepo extends SettingsRepository {

        private int writeAttempts;
        private int readAttempts;

        private ThrowingSettingsRepo(Path path) {
            super(path);
        }

        @Override
        public Map<String, String> getAll(Iterable<String> keys) {
            readAttempts++;
            throw new IllegalStateException("forced failure");
        }

        @Override
        public void put(String key, String value) {
            writeAttempts++;
            throw new IllegalStateException("forced failure");
        }

        @Override
        public void updateBatch(Consumer<BatchUpdate> updates) {
            writeAttempts++;
            throw new IllegalStateException("forced failure");
        }
    }
}
