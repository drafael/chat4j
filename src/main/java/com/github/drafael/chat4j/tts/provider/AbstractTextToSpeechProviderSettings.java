package com.github.drafael.chat4j.tts.provider;

import com.github.drafael.chat4j.persistence.settings.SettingsKeySlugs;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import lombok.NonNull;

public abstract class AbstractTextToSpeechProviderSettings implements TextToSpeechProviderSettings {

    private static final String PREFIX = "chat4j.tts.";

    protected final SettingsRepository settingsRepo;
    private final String providerId;

    protected AbstractTextToSpeechProviderSettings(@NonNull SettingsRepository settingsRepo, String providerId) {
        this.settingsRepo = settingsRepo;
        this.providerId = providerId;
    }

    @Override
    public String providerId() {
        return providerId;
    }

    @Override
    public TextToSpeechCatalogItem selectedModel(TextToSpeechCatalogItem fallback) {
        return selectedItem(settingsRepo::get, modelIdKey(), modelLabelKey(), fallback);
    }

    @Override
    public TextToSpeechCatalogItem selectedVoice(TextToSpeechCatalogItem fallback) {
        return selectedItem(settingsRepo::get, voiceIdKey(), voiceLabelKey(), fallback);
    }

    @Override
    public ModelAndVoice selectedModelAndVoice(TextToSpeechCatalogItem defaultModel, TextToSpeechCatalogItem defaultVoice) {
        String modelIdKey = modelIdKey();
        String modelLabelKey = modelLabelKey();
        String voiceIdKey = voiceIdKey();
        String voiceLabelKey = voiceLabelKey();
        Map<String, String> values = settingsRepo.getAll(List.of(modelIdKey, modelLabelKey, voiceIdKey, voiceLabelKey));
        return new ModelAndVoice(
                selectedItem(values::getOrDefault, modelIdKey, modelLabelKey, defaultModel),
                selectedItem(values::getOrDefault, voiceIdKey, voiceLabelKey, defaultVoice)
        );
    }

    @Override
    public void saveModel(TextToSpeechCatalogItem model) {
        saveItem(modelIdKey(), modelLabelKey(), model);
    }

    @Override
    public void clearModel() {
        clearItem(modelIdKey(), modelLabelKey());
    }

    @Override
    public void saveVoice(TextToSpeechCatalogItem voice) {
        saveItem(voiceIdKey(), voiceLabelKey(), voice);
    }

    @Override
    public void clearVoice() {
        clearItem(voiceIdKey(), voiceLabelKey());
    }

    private static TextToSpeechCatalogItem selectedItem(
            BiFunction<String, String, String> readValue, String idKey, String labelKey, TextToSpeechCatalogItem fallback
    ) {
        String id = readValue.apply(idKey, fallback.id());
        String label = readValue.apply(labelKey, fallback.label());
        return new TextToSpeechCatalogItem(id, label, fallback.description());
    }

    private void saveItem(String idKey, String labelKey, TextToSpeechCatalogItem item) {
        settingsRepo.updateBatch(batch -> {
            batch.put(idKey, item.id());
            batch.put(labelKey, item.label());
        });
    }

    private void clearItem(String idKey, String labelKey) {
        settingsRepo.updateBatch(batch -> {
            batch.remove(idKey);
            batch.remove(labelKey);
        });
    }

    private String modelIdKey() {
        return "%s%s.model.id".formatted(PREFIX, providerSlug());
    }

    private String modelLabelKey() {
        return "%s%s.model.label".formatted(PREFIX, providerSlug());
    }

    private String voiceIdKey() {
        return "%s%s.voice.id".formatted(PREFIX, providerSlug());
    }

    private String voiceLabelKey() {
        return "%s%s.voice.label".formatted(PREFIX, providerSlug());
    }

    protected String providerSlug() {
        return SettingsKeySlugs.providerSlug(providerId);
    }
}
