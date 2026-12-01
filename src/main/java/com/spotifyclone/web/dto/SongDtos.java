package com.spotifyclone.web.dto;

import com.spotifyclone.domain.Album;
import com.spotifyclone.domain.Artist;
import com.spotifyclone.domain.Song;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public final class SongDtos {

    private SongDtos() {}

    public record ArtistRef(Long id, String name) {
        public static ArtistRef of(Artist a) { return new ArtistRef(a.getId(), a.getName()); }
    }

    public record AlbumRef(Long id, String title, LocalDate releaseDate) {
        public static AlbumRef of(Album a) { return new AlbumRef(a.getId(), a.getTitle(), a.getReleaseDate()); }
    }

    /** GET /songs/{id}: everything the player needs. Open streamUrl in a browser tab to listen. */
    public record SongPlaybackResponse(
            SongResponse song,
            String streamUrl,
            Instant streamUrlExpiresAt
    ) {}

    /** Song metadata as the API shows it. The S3 key stays internal; playback URLs come in Phase 5. */
    public record SongResponse(
            Long id,
            String title,
            ArtistRef primaryArtist,
            List<ArtistRef> artists,
            AlbumRef album,
            String genre,
            Integer durationSec,
            Integer bitrateKbps,
            String format,
            LocalDate releaseDate,
            Instant createdAt
    ) {
        /** Must be called inside a transaction (touches lazy album/artist relations). */
        public static SongResponse of(Song s) {
            List<ArtistRef> artists = s.getArtists().stream()
                    .map(ArtistRef::of)
                    .sorted(Comparator.comparing(ArtistRef::id))
                    .toList();
            return new SongResponse(s.getId(), s.getTitle(), ArtistRef.of(s.getPrimaryArtist()), artists,
                    AlbumRef.of(s.getAlbum()), s.getGenre(), s.getDurationSec(), s.getBitrateKbps(),
                    s.getFormat(), s.getReleaseDate(), s.getCreatedAt());
        }
    }
}
