package com.spotifyclone.upload;

import java.util.Locale;
import java.util.Optional;

/** The audio formats we accept, with the Content-Type S3 should serve them with. */
public enum AudioFormat {
    OGG("ogg", "audio/ogg"),
    M4A("m4a", "audio/mp4"),   // AAC audio inside an MP4 container
    MP3("mp3", "audio/mpeg");

    private final String extension;
    private final String contentType;

    AudioFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() { return extension; }
    public String contentType() { return contentType; }

    public static Optional<AudioFormat> fromFilename(String filename) {
        if (filename == null || !filename.contains(".")) {
            return Optional.empty();
        }
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        for (AudioFormat f : values()) {
            if (f.extension.equals(ext)) {
                return Optional.of(f);
            }
        }
        return Optional.empty();
    }
}
