package com.github.drafael.chat4j.tts.audio;

import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

public record TextToSpeechAudio(byte[] bytes, String contentType, String format) {

    public TextToSpeechAudio {
        bytes = bytes == null ? new byte[0] : bytes.clone();
        contentType = StringUtils.defaultString(contentType);
        String detectedFormat = formatFromContentType(contentType);
        format = StringUtils.defaultIfBlank(detectedFormat, StringUtils.trimToEmpty(format));
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    @Override
    public String toString() {
        return "TextToSpeechAudio[bytes=<masked:%d>, contentType=%s, format=%s]".formatted(bytes.length, contentType, format);
    }

    private static String formatFromContentType(String contentType) {
        int separator = contentType.indexOf(';');
        String mediaType = separator < 0 ? contentType : contentType.substring(0, separator);
        return switch (mediaType.trim().toLowerCase(Locale.ROOT)) {
            case "audio/mpeg", "audio/mp3", "audio/x-mpeg", "audio/x-mp3" -> "mp3";
            case "audio/wav", "audio/wave", "audio/x-wav", "audio/vnd.wave" -> "wav";
            default -> "";
        };
    }
}
