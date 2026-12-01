package com.spotifyclone.upload;

import java.nio.file.Path;
import java.util.Optional;
import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.AudioHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads duration + bitrate from the audio file's header (jaudiotagger library).
 * Doubles as a real format check: a file renamed to .mp3 that isn't audio fails to parse,
 * so we reject it instead of trusting the file name.
 */
@Component
public class AudioMetadataExtractor {

    private static final Logger log = LoggerFactory.getLogger(AudioMetadataExtractor.class);

    public record AudioInfo(int durationSec, int bitrateKbps) {}

    public Optional<AudioInfo> extract(Path file) {
        try {
            AudioFile audio = AudioFileIO.read(file.toFile());
            AudioHeader header = audio.getAudioHeader();
            int duration = header.getTrackLength();
            int bitrate = (int) header.getBitRateAsNumber();
            if (duration <= 0) {
                return Optional.empty();
            }
            return Optional.of(new AudioInfo(duration, bitrate));
        } catch (Exception e) {   // the library throws ~5 different checked exceptions; all mean "not readable audio"
            log.info("Could not read audio metadata: {}", e.toString());
            return Optional.empty();
        }
    }
}
