package com.github.drafael.chat4j.tts;

import com.github.drafael.chat4j.provider.support.CredentialResolver;
import com.github.drafael.chat4j.tts.audio.TextToSpeechAudio;
import com.github.drafael.chat4j.tts.provider.TextToSpeechCatalogItem;
import com.github.drafael.chat4j.tts.provider.TextToSpeechProvider;
import com.github.drafael.chat4j.tts.provider.TextToSpeechRequest;
import com.github.drafael.chat4j.tts.provider.TtsHttpClient;
import com.github.drafael.chat4j.http.HttpExchangeResponse;
import com.github.drafael.chat4j.tts.provider.elevenlabs.ElevenLabsTextToSpeechProvider;
import com.github.drafael.chat4j.tts.provider.groq.GroqTextToSpeechProvider;
import com.github.drafael.chat4j.tts.provider.system.SystemTextToSpeechProvider;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TextToSpeechSettingsTest {

    @Test
    @DisplayName("Provider-specific model and voice selections are preserved independently")
    void resolve_providerSpecificSelections_preservesSelectionsIndependently() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        CredentialResolver credentialResolver = mock(CredentialResolver.class);
        when(credentialResolver.hasRequiredCredentials(any())).thenReturn(true);
        var registry = new TextToSpeechProviderRegistry(List.of(
                new GroqTextToSpeechProvider(
                        new TtsHttpClient((request, cancellation) -> new HttpExchangeResponse(200, null, new byte[0])),
                        credentialResolver
                ),
                new ElevenLabsTextToSpeechProvider(
                        new TtsHttpClient((request, cancellation) -> new HttpExchangeResponse(200, null, new byte[0])),
                        credentialResolver
                )
        ));
        var subject = new TextToSpeechSettings(settingsRepo, registry);

        subject.saveProvider(GroqTextToSpeechProvider.ID);
        subject.saveModel(GroqTextToSpeechProvider.ID, TextToSpeechCatalogItem.of("playai-tts", "Groq Model"));
        subject.saveVoice(GroqTextToSpeechProvider.ID, TextToSpeechCatalogItem.of("Arista-PlayAI", "Arista"));
        subject.saveProvider(ElevenLabsTextToSpeechProvider.ID);
        subject.saveModel(ElevenLabsTextToSpeechProvider.ID, TextToSpeechCatalogItem.of("eleven_flash_v2_5", "Eleven Model"));
        subject.saveVoice(ElevenLabsTextToSpeechProvider.ID, TextToSpeechCatalogItem.of("voice-1", "Voice One"));

        subject.saveProvider(GroqTextToSpeechProvider.ID);
        TextToSpeechSettings.Selection groq = subject.resolve();
        subject.saveProvider(ElevenLabsTextToSpeechProvider.ID);
        TextToSpeechSettings.Selection elevenLabs = subject.resolve();

        assertThat(groq.model().id()).isEqualTo("canopylabs/orpheus-v1-english");
        assertThat(groq.voice().id()).isEqualTo("hannah");
        assertThat(elevenLabs.model().id()).isEqualTo("eleven_flash_v2_5");
        assertThat(elevenLabs.voice().id()).isEqualTo("voice-1");
        assertThat(settingsRepo.get("chat4j.tts.groq.model.id", "")).isEqualTo("playai-tts");
        assertThat(settingsRepo.get("chat4j.tts.elevenlabs.model.id", "")).isEqualTo("eleven_flash_v2_5");
    }

    @Test
    @DisplayName("Default provider is off when System is absent")
    void resolve_noProviderSavedAndSystemAbsent_defaultsToOff() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        var subject = new TextToSpeechSettings(settingsRepo, new TextToSpeechProviderRegistry(emptyList()));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection.enabled()).isFalse();
        assertThat(selection.providerId()).isEqualTo(TextToSpeechSettings.PROVIDER_OFF);
    }

    @Test
    @DisplayName("Missing provider setting defaults to available System provider")
    void resolve_noProviderSavedAndSystemAvailable_defaultsToSystem() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(true));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection.enabled()).isTrue();
        assertThat(selection.available()).isTrue();
        assertThat(selection.providerId()).isEqualTo(SystemTextToSpeechProvider.ID);
        assertThat(settingsRepo.get(TextToSpeechSettings.PROVIDER_KEY)).isEmpty();
    }

    @Test
    @DisplayName("Blank provider setting follows the implicit System default")
    void resolve_blankProviderSavedAndSystemAvailable_defaultsToSystem() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        settingsRepo.put(TextToSpeechSettings.PROVIDER_KEY, " ");
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(true));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection.providerId()).isEqualTo(SystemTextToSpeechProvider.ID);
    }

    @Test
    @DisplayName("Explicit off is respected when System is available")
    void resolve_offProviderSavedAndSystemAvailable_staysOff() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        settingsRepo.put(TextToSpeechSettings.PROVIDER_KEY, TextToSpeechSettings.PROVIDER_OFF);
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(true));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection.enabled()).isFalse();
        assertThat(selection.providerId()).isEqualTo(TextToSpeechSettings.PROVIDER_OFF);
    }

    @Test
    @DisplayName("Saved System stays selected when backend becomes unavailable")
    void resolve_systemSavedAndUnavailable_staysSelectedUnavailable() throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        settingsRepo.put(TextToSpeechSettings.PROVIDER_KEY, SystemTextToSpeechProvider.ID);
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(false));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection.enabled()).isTrue();
        assertThat(selection.available()).isFalse();
        assertThat(selection.providerId()).isEqualTo(SystemTextToSpeechProvider.ID);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "  SyStEm  ")
    void resolve_selectedSystem_readsProviderAndOneFreshBatch(String savedProvider) throws Exception {
        var settingsRepo = spy(new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties")));
        boolean available = savedProvider == null;
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(available));
        if (savedProvider != null) {
            settingsRepo.put(TextToSpeechSettings.PROVIDER_KEY, savedProvider);
        }
        settingsRepo.put("chat4j.tts.system.voice.id", "  CustomVoice  ");
        settingsRepo.put("chat4j.tts.system.voice.label", " ");
        clearInvocations(settingsRepo);

        TextToSpeechSettings.Selection first = subject.resolve();

        assertThat(first.providerId()).isEqualTo(SystemTextToSpeechProvider.ID);
        assertThat(first.available()).isEqualTo(available);
        assertThat(first.model()).isEqualTo(TextToSpeechCatalogItem.of("system", "System TTS"));
        assertThat(first.voice()).isEqualTo(TextToSpeechCatalogItem.of("CustomVoice", "CustomVoice"));
        verify(settingsRepo).get(anyString());
        verify(settingsRepo).getAll(any());

        subject.saveModel(SystemTextToSpeechProvider.ID, TextToSpeechCatalogItem.of("CustomModel", "Custom Model"));
        subject.clearVoice(SystemTextToSpeechProvider.ID);
        clearInvocations(settingsRepo);

        TextToSpeechSettings.Selection second = subject.resolve();

        assertThat(second.providerId()).isEqualTo(SystemTextToSpeechProvider.ID);
        assertThat(second.available()).isEqualTo(available);
        assertThat(second.model()).isEqualTo(TextToSpeechCatalogItem.of("CustomModel", "Custom Model"));
        assertThat(second.voice()).isEqualTo(TextToSpeechCatalogItem.of("system-default", "System Default"));
        verify(settingsRepo).get(anyString());
        verify(settingsRepo).getAll(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"off", "unknown-provider"})
    void resolve_offOrUnknown_readsOnlyProvider(String savedProvider) throws Exception {
        var settingsRepo = spy(new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties")));
        settingsRepo.put(TextToSpeechSettings.PROVIDER_KEY, savedProvider);
        clearInvocations(settingsRepo);
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(true));

        TextToSpeechSettings.Selection selection = subject.resolve();

        assertThat(selection).isEqualTo(TextToSpeechSettings.Selection.off());
        verify(settingsRepo).get(anyString());
        verify(settingsRepo, never()).getAll(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"chat4j.tts.system.model.id", "chat4j.tts.system.voice.id"})
    void resolve_blankStoredId_rejectsSelection(String key) throws Exception {
        var settingsRepo = new SettingsRepository(Files.createTempFile("chat4j-tts-settings", ".properties"));
        settingsRepo.put(key, " ");
        var subject = new TextToSpeechSettings(settingsRepo, registryWithSystem(true));

        assertThatIllegalArgumentException().isThrownBy(subject::resolve).withMessage("id must not be blank");
    }

    private static TextToSpeechProviderRegistry registryWithSystem(boolean available) {
        return new TextToSpeechProviderRegistry(List.of(new FakeSystemProvider(available)));
    }

    private static final class FakeSystemProvider implements TextToSpeechProvider {
        private final boolean available;

        private FakeSystemProvider(boolean available) {
            this.available = available;
        }

        @Override
        public String id() {
            return SystemTextToSpeechProvider.ID;
        }

        @Override
        public String displayName() {
            return "System";
        }

        @Override
        public String requiredEnvVar() {
            return null;
        }

        @Override
        public TextToSpeechCatalogItem defaultModel() {
            return TextToSpeechCatalogItem.of("system", "System TTS");
        }

        @Override
        public TextToSpeechCatalogItem defaultVoice() {
            return TextToSpeechCatalogItem.of("system-default", "System Default");
        }

        @Override
        public List<TextToSpeechCatalogItem> bundledModels() {
            return List.of(defaultModel());
        }

        @Override
        public List<TextToSpeechCatalogItem> bundledVoices() {
            return List.of(defaultVoice());
        }

        @Override
        public boolean available() {
            return available;
        }

        @Override
        public List<TextToSpeechCatalogItem> fetchModels() {
            return emptyList();
        }

        @Override
        public List<TextToSpeechCatalogItem> fetchVoices() {
            return emptyList();
        }

        @Override
        public TextToSpeechAudio synthesize(TextToSpeechRequest request) {
            throw new UnsupportedOperationException();
        }
    }
}
