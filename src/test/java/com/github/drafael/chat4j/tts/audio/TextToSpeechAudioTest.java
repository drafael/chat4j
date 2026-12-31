package com.github.drafael.chat4j.tts.audio;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TextToSpeechAudioTest {

    @Test
    @DisplayName("Content type takes precedence over fallback format")
    void constructor_contentTypeAndFallbackDisagree_usesContentTypeFormat() {
        var subject = new TextToSpeechAudio(new byte[]{1, 2, 3}, "audio/mpeg", "wav");

        assertThat(subject.format()).isEqualTo("mp3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"MPEG", "MP3", "X-MPEG", "X-MP3"})
    @DisplayName("MP3 aliases take precedence over a WAV parameter and AIFF fallback")
    void constructor_mp3Alias_returnsMp3(String alias) {
        var subject = new TextToSpeechAudio(null, " AuDiO/" + alias + " ; codec=wav", " AIFF ");

        assertThat(subject.format()).isEqualTo("mp3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"WAV", "WAVE", "X-WAV", "VND.WAVE"})
    @DisplayName("WAV aliases take precedence over an MP3 parameter and fallback")
    void constructor_wavAlias_returnsWav(String alias) {
        var subject = new TextToSpeechAudio(null, " AuDiO/" + alias + " ; codec=mp3", " MP3 ");

        assertThat(subject.format()).isEqualTo("wav");
    }

    @Test
    @DisplayName("Unknown media types keep the trimmed fallback, original content type, and defensive copies")
    void constructor_unknownMediaType_preservesFallbackAndMetadata() {
        byte[] bytes = {1, 2, 3};
        String contentType = " audio/x-waveform ; name=sample.mp3 ";
        var subject = new TextToSpeechAudio(bytes, contentType, " AIFF ");

        bytes[0] = 4;
        subject.bytes()[1] = 5;

        assertThat(subject.format()).isEqualTo("AIFF");
        assertThat(subject.contentType()).isEqualTo(contentType);
        assertThat(subject.bytes()).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("Groq WAV responses with unknown chunk sizes are normalized for Java Sound")
    void normalizedWavBytes_unknownRiffAndDataSizes_writesConcreteSizes() {
        byte[] wav = new byte[]{
                'R', 'I', 'F', 'F', -1, -1, -1, -1, 'W', 'A', 'V', 'E',
                'f', 'm', 't', ' ', 16, 0, 0, 0, 1, 0, 1, 0, -64, 93, 0, 0, -128, -69, 0, 0, 2, 0, 16, 0,
                'd', 'a', 't', 'a', -1, -1, -1, -1, 1, 2, 3, 4
        };

        byte[] normalized = JavaSoundAudioPlaybackService.normalizedWavBytes(wav);

        assertThat(littleEndianInt(normalized, 4)).isEqualTo(normalized.length - 8);
        assertThat(littleEndianInt(normalized, 40)).isEqualTo(4);
    }

    private static int littleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16)
                | ((bytes[offset + 3] & 0xFF) << 24);
    }
}
