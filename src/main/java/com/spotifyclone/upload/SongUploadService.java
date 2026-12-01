package com.spotifyclone.upload;

import com.spotifyclone.domain.Album;
import com.spotifyclone.domain.Artist;
import com.spotifyclone.domain.Song;
import com.spotifyclone.repository.AlbumRepository;
import com.spotifyclone.repository.ArtistRepository;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.storage.CdnInvalidator;
import com.spotifyclone.storage.StorageService;
import com.spotifyclone.upload.AudioMetadataExtractor.AudioInfo;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * The upload (write) flow from docs/REQUIREMENTS.md §4.2:
 *
 *   1. validate format + size (size is enforced by Spring: max 20 MB → 413)
 *   2. read duration/bitrate from the file (also proves it really is audio)
 *   3. store the file at  pending/{uploadId}.{ext}
 *   4. ONE DB transaction:
 *        find-or-create album → insert song (+ featured artists) → get the new song id
 *        → copy file to  artist/{artistId}/album/{albumId}/{songId}.{ext}
 *        → commit
 *   5. after commit: delete the pending copy, invalidate CDN cache (no-op for now)
 *
 * Why this order? Every failure leaves a safe state:
 *   - fails before 4      → only a pending/ file, auto-deleted by an S3 lifecycle rule after 1 day
 *   - S3 copy fails in 4  → DB rolls back; song never appears; pending/ file cleaned up later
 *   - commit fails in 4   → an extra copy at the final key that no song points to (harmless)
 *   - delete fails in 5   → leftover pending/ file, cleaned up later
 * What can NEVER happen: a song row in search whose audio file doesn't exist.
 */
@Service
public class SongUploadService {

    private static final Logger log = LoggerFactory.getLogger(SongUploadService.class);

    public record UploadSongRequest(String title, String albumTitle, String genre,
                                    LocalDate releaseDate, List<Long> featuredArtistIds) {}

    private final ArtistRepository artists;
    private final AlbumRepository albums;
    private final SongRepository songs;
    private final StorageService storage;
    private final CdnInvalidator cdn;
    private final AudioMetadataExtractor extractor;
    private final TransactionTemplate tx;
    private final Counter uploadedCounter;

    public SongUploadService(ArtistRepository artists, AlbumRepository albums, SongRepository songs,
                             StorageService storage, CdnInvalidator cdn, AudioMetadataExtractor extractor,
                             TransactionTemplate tx, MeterRegistry meters) {
        this.artists = artists;
        this.albums = albums;
        this.songs = songs;
        this.storage = storage;
        this.cdn = cdn;
        this.extractor = extractor;
        this.tx = tx;
        // Shows up as songs_uploaded_total at /actuator/prometheus
        this.uploadedCounter = Counter.builder("songs.uploaded").description("Songs uploaded successfully").register(meters);
    }

    public SongResponse upload(long userId, MultipartFile file, UploadSongRequest req) {
        // --- 1. validate ---
        Long artistId = artists.findByUserId(userId).map(Artist::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "No artist profile for this account"));
        validateText(req.title(), "title", 200);
        validateText(req.albumTitle(), "albumTitle", 200);
        if (req.genre() != null && req.genre().length() > 50) {
            throw badRequest("genre must be at most 50 characters");
        }
        if (file == null || file.isEmpty()) {
            throw badRequest("file is required");
        }
        AudioFormat format = AudioFormat.fromFilename(file.getOriginalFilename())
                .orElseThrow(() -> badRequest("Unsupported format. Allowed: .ogg, .m4a, .mp3"));

        String uploadId = UUID.randomUUID().toString();
        String pendingKey = "pending/" + uploadId + "." + format.extension();

        Path temp = null;
        try {
            // The audio library needs a real file on disk, so copy the upload to a temp file.
            temp = Files.createTempFile("upload-" + uploadId, "." + format.extension());
            file.transferTo(temp);

            // --- 2. metadata (+ "is it really audio?") ---
            AudioInfo info = extractor.extract(temp)
                    .orElseThrow(() -> badRequest("File is not a readable ." + format.extension() + " audio file"));

            // --- 3. pending/ ---
            storage.put(pendingKey, temp, format.contentType());

            // --- 4. DB transaction + move to final key ---
            SongResponse saved;
            try {
                saved = tx.execute(status -> saveSongAndPlaceFile(artistId, req, format, info, pendingKey));
            } catch (RuntimeException e) {
                log.warn("Upload {} failed after storing {}; file left for lifecycle cleanup", uploadId, pendingKey);
                throw e;
            }

            // --- 5. after commit ---
            deleteQuietly(pendingKey);
            cdn.invalidate("artist/%d/album/%d/".formatted(artistId, saved.album().id()));
            uploadedCounter.increment();
            log.info("Uploaded song {} '{}' for artist {}", saved.id(), saved.title(), artistId);
            return saved;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // temp files are cleaned up by the OS eventually
                }
            }
        }
    }

    /** Runs inside the transaction. Throwing anything here rolls the DB back. */
    private SongResponse saveSongAndPlaceFile(Long artistId, UploadSongRequest req, AudioFormat format,
                                              AudioInfo info, String pendingKey) {
        Artist artist = artists.findById(artistId).orElseThrow();
        String albumTitle = req.albumTitle().trim();
        Album album = albums.findByArtistIdAndTitle(artistId, albumTitle)
                .orElseGet(() -> albums.save(new Album(artist, albumTitle, req.releaseDate())));

        Song song = new Song(req.title().trim(), album, artist, format.extension(), pendingKey);
        song.setGenre(req.genre() == null || req.genre().isBlank() ? null : req.genre().trim());
        song.setDurationSec(info.durationSec());
        song.setBitrateKbps(info.bitrateKbps());
        song.setReleaseDate(req.releaseDate() != null ? req.releaseDate() : album.getReleaseDate());
        addFeaturedArtists(song, artistId, req.featuredArtistIds());

        songs.saveAndFlush(song);   // flush = run the INSERT now, so MySQL assigns the song id

        String finalKey = "artist/%d/album/%d/%d.%s".formatted(artistId, album.getId(), song.getId(), format.extension());
        song.setFileKey(finalKey);              // UPDATE happens at commit
        storage.copy(pendingKey, finalKey);     // if this throws, the whole transaction rolls back
        return SongResponse.of(song);
    }

    private void addFeaturedArtists(Song song, Long primaryArtistId, List<Long> featuredIds) {
        if (featuredIds == null || featuredIds.isEmpty()) {
            return;
        }
        Set<Long> ids = new HashSet<>(featuredIds);
        ids.remove(primaryArtistId);
        List<Artist> found = artists.findAllById(ids);
        if (found.size() != ids.size()) {
            throw badRequest("Unknown artist id in featuredArtistIds");
        }
        song.getArtists().addAll(found);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("Could not delete {}; lifecycle rule will remove it: {}", key, e.toString());
        }
    }

    private static void validateText(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            throw badRequest(field + " is required");
        }
        if (value.trim().length() > max) {
            throw badRequest(field + " must be at most " + max + " characters");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
