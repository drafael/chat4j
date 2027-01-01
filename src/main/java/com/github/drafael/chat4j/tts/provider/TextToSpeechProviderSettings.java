package com.github.drafael.chat4j.tts.provider;

public interface TextToSpeechProviderSettings {

    String providerId();

    TextToSpeechCatalogItem selectedModel(TextToSpeechCatalogItem fallback);

    TextToSpeechCatalogItem selectedVoice(TextToSpeechCatalogItem fallback);

    default ModelAndVoice selectedModelAndVoice(TextToSpeechCatalogItem defaultModel, TextToSpeechCatalogItem defaultVoice) {
        return new ModelAndVoice(selectedModel(defaultModel), selectedVoice(defaultVoice));
    }

    record ModelAndVoice(TextToSpeechCatalogItem model, TextToSpeechCatalogItem voice) {
    }

    void saveModel(TextToSpeechCatalogItem model);

    void clearModel();

    void saveVoice(TextToSpeechCatalogItem voice);

    void clearVoice();
}
