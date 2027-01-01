package com.github.drafael.chat4j.settings;

import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.awt.Rectangle;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.NonNull;

public final class WindowStateSettings {

    private static final String WINDOW_X_KEY = "chat4j.ui.window.x";
    private static final String WINDOW_Y_KEY = "chat4j.ui.window.y";
    private static final String WINDOW_WIDTH_KEY = "chat4j.ui.window.width";
    private static final String WINDOW_HEIGHT_KEY = "chat4j.ui.window.height";
    private static final String WINDOW_SCREEN_X_KEY = "chat4j.ui.window.screen.x";
    private static final String WINDOW_SCREEN_Y_KEY = "chat4j.ui.window.screen.y";
    private static final String WINDOW_SCREEN_WIDTH_KEY = "chat4j.ui.window.screen.width";
    private static final String WINDOW_SCREEN_HEIGHT_KEY = "chat4j.ui.window.screen.height";
    private static final String WINDOW_SCREEN_ID_KEY = "chat4j.ui.window.screen.id";
    private static final List<String> WINDOW_KEYS = List.of(
            WINDOW_X_KEY,
            WINDOW_Y_KEY,
            WINDOW_WIDTH_KEY,
            WINDOW_HEIGHT_KEY,
            WINDOW_SCREEN_X_KEY,
            WINDOW_SCREEN_Y_KEY,
            WINDOW_SCREEN_WIDTH_KEY,
            WINDOW_SCREEN_HEIGHT_KEY,
            WINDOW_SCREEN_ID_KEY
    );

    private final SettingsRepository settingsRepo;

    public WindowStateSettings(@NonNull SettingsRepository settingsRepo) {
        this.settingsRepo = settingsRepo;
    }

    public static void migrateLegacyState(
            @NonNull SettingsRepository configuration,
            @NonNull SettingsRepository state
    ) {
        Map<String, String> legacy = configuration.getAll(WINDOW_KEYS);
        if (legacy.isEmpty()) {
            return;
        }

        Map<String, String> existing = state.getAll(WINDOW_KEYS);
        state.updateBatch(batch -> legacy.forEach((key, value) -> {
            if (!existing.containsKey(key)) {
                batch.put(key, value);
            }
        }));
        Map<String, String> migrated = state.getAll(WINDOW_KEYS);
        boolean complete = legacy.keySet().stream().allMatch(migrated::containsKey);
        if (complete) {
            configuration.updateBatch(batch -> WINDOW_KEYS.forEach(batch::remove));
        }
    }

    public void save(@NonNull WindowPlacementSnapshot snapshot) {
        try {
            Rectangle windowBounds = snapshot.windowBounds();
            Rectangle screenBounds = snapshot.screenBounds();
            settingsRepo.updateBatch(batch -> {
                batch.put(WINDOW_X_KEY, String.valueOf(windowBounds.x));
                batch.put(WINDOW_Y_KEY, String.valueOf(windowBounds.y));
                batch.put(WINDOW_WIDTH_KEY, String.valueOf(windowBounds.width));
                batch.put(WINDOW_HEIGHT_KEY, String.valueOf(windowBounds.height));

                if (screenBounds != null) {
                    batch.put(WINDOW_SCREEN_X_KEY, String.valueOf(screenBounds.x));
                    batch.put(WINDOW_SCREEN_Y_KEY, String.valueOf(screenBounds.y));
                    batch.put(WINDOW_SCREEN_WIDTH_KEY, String.valueOf(screenBounds.width));
                    batch.put(WINDOW_SCREEN_HEIGHT_KEY, String.valueOf(screenBounds.height));
                    batch.put(WINDOW_SCREEN_ID_KEY, snapshot.screenId());
                } else {
                    batch.remove(WINDOW_SCREEN_X_KEY);
                    batch.remove(WINDOW_SCREEN_Y_KEY);
                    batch.remove(WINDOW_SCREEN_WIDTH_KEY);
                    batch.remove(WINDOW_SCREEN_HEIGHT_KEY);
                    batch.remove(WINDOW_SCREEN_ID_KEY);
                }
            });
        } catch (Exception ignored) {
            // Window placement persistence is best-effort.
        }
    }

    public void save(@NonNull Rectangle bounds) {
        save(new WindowPlacementSnapshot(bounds));
    }

    public Optional<WindowPlacementSnapshot> load() {
        try {
            Map<String, String> image = settingsRepo.getAll(WINDOW_KEYS);
            Optional<Rectangle> windowBounds = readBounds(image,
                    WINDOW_X_KEY, WINDOW_Y_KEY, WINDOW_WIDTH_KEY, WINDOW_HEIGHT_KEY);
            if (windowBounds.isEmpty()) {
                return Optional.empty();
            }

            Rectangle screenBounds = readBounds(image,
                    WINDOW_SCREEN_X_KEY, WINDOW_SCREEN_Y_KEY, WINDOW_SCREEN_WIDTH_KEY, WINDOW_SCREEN_HEIGHT_KEY)
                    .orElse(null);
            return Optional.of(new WindowPlacementSnapshot(
                    windowBounds.get(), screenBounds, image.get(WINDOW_SCREEN_ID_KEY)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Optional<Rectangle> readBounds(
            Map<String, String> image, String xKey, String yKey, String widthKey, String heightKey
    ) {
        try {
            int x = Integer.parseInt(image.get(xKey));
            int y = Integer.parseInt(image.get(yKey));
            int width = Integer.parseInt(image.get(widthKey));
            int height = Integer.parseInt(image.get(heightKey));
            return width > 0 && height > 0
                    ? Optional.of(new Rectangle(x, y, width, height))
                    : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
