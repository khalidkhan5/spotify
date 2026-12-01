package com.spotifyclone.playback;

import com.spotifyclone.domain.Play;
import com.spotifyclone.domain.Song;
import com.spotifyclone.repository.PlayRepository;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.repository.UserRepository;
import com.spotifyclone.storage.StorageService;
import com.spotifyclone.storage.StorageService.SignedUrl;
import com.spotifyclone.storage.StorageService.StoredStream;
import com.spotifyclone.web.dto.SongDtos.SongPlaybackResponse;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * The read flow from docs/REQUIREMENTS.md §4.1, in two flavours:
 *
 *  A) SIGNED URL (the real design):  API returns metadata + a temporary S3 link.
 *     The audio bytes go S3 → listener directly. Our server never touches them.
 *
 *  B) PROXY STREAM (built only to compare): API reads from S3 and forwards every byte.
 *     Works, but the server now carries all the bandwidth and holds a thread for the
 *     whole download. That is exactly what (A) avoids.
 */
@Service
public class PlaybackService {

    /** One simple range like "bytes=0-1023", "bytes=1000-" or "bytes=-500" (last 500 bytes). */
    private static final Pattern SINGLE_RANGE = Pattern.compile("^bytes=(\\d+-\\d*|-\\d+)$");

    private final SongRepository songs;
    private final UserRepository users;
    private final PlayRepository plays;
    private final StorageService storage;
    private final Counter playsCounter;
    private final Counter signedUrlsCounter;

    public PlaybackService(SongRepository songs, UserRepository users, PlayRepository plays, StorageService storage,
                           MeterRegistry meters) {
        this.songs = songs;
        this.users = users;
        this.plays = plays;
        this.storage = storage;
        this.playsCounter = Counter.builder("songs.plays").description("Plays recorded").register(meters);
        this.signedUrlsCounter = Counter.builder("songs.signed_urls").description("Playback links issued").register(meters);
    }

    /** (A) Metadata + signed URL. One DB query, one in-memory signature. Cheap. */
    @Transactional(readOnly = true)
    public SongPlaybackResponse getForPlayback(long songId) {
        Song song = load(songId);
        SignedUrl url = storage.signedGetUrl(song.getFileKey());
        signedUrlsCounter.increment();
        return new SongPlaybackResponse(SongResponse.of(song), url.url(), url.expiresAt());
    }

    /**
     * (B) Opens the song in S3, optionally just a byte range. The caller copies the stream to
     * the HTTP response and closes it.
     * Multi-range requests ("bytes=0-10,20-30") are rare for audio; we ignore them and send the
     * whole file, which the HTTP spec allows.
     */
    public StoredStream openStream(long songId, String rangeHeader) {
        String fileKey = load(songId).getFileKey();   // plain column, no lazy loading needed
        String range = (rangeHeader != null && SINGLE_RANGE.matcher(rangeHeader.trim()).matches())
                ? rangeHeader.trim() : null;
        try {
            return storage.open(fileKey, range);
        } catch (S3Exception e) {
            if (e.statusCode() == 416) {   // range starts past the end of the file
                throw new ResponseStatusException(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE, "Range not satisfiable");
            }
            throw e;
        }
    }

    /**
     * Analytics: one row per play. getReferenceById gives a placeholder object with only the id,
     * so no SELECT is run for the user or song; Hibernate just needs the ids for the INSERT.
     */
    @Transactional
    public void recordPlay(long userId, long songId) {
        if (!songs.existsById(songId)) {
            throw notFound(songId);
        }
        plays.save(new Play(users.getReferenceById(userId), songs.getReferenceById(songId)));
        playsCounter.increment();
    }

    private Song load(long songId) {
        return songs.findById(songId).orElseThrow(() -> notFound(songId));
    }

    private static ResponseStatusException notFound(long songId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Song " + songId + " not found");
    }
}
