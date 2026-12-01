package com.spotifyclone.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;

/**
 * One song in one playlist, at a position (0 = first).
 * The primary key is the PAIR (playlist_id, song_id), so a song can be in a playlist only once.
 */
@Entity
@Table(name = "playlist_items")
public class PlaylistItem {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "playlist_id")
        private Long playlistId;
        @Column(name = "song_id")
        private Long songId;

        protected Id() {}

        public Id(Long playlistId, Long songId) {
            this.playlistId = playlistId;
            this.songId = songId;
        }

        public Long getPlaylistId() { return playlistId; }
        public Long getSongId() { return songId; }

        @Override
        public boolean equals(Object o) {
            return o instanceof Id other && Objects.equals(playlistId, other.playlistId) && Objects.equals(songId, other.songId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playlistId, songId);
        }
    }

    @EmbeddedId
    private Id id;

    // @MapsId: the key parts above are filled from these two relations
    @MapsId("playlistId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "playlist_id")
    private Playlist playlist;

    @MapsId("songId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "song_id")
    private Song song;

    @Column(nullable = false)
    private int position;

    @CreationTimestamp
    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt;

    protected PlaylistItem() {
        // for JPA
    }

    public PlaylistItem(Playlist playlist, Song song, int position) {
        this.id = new Id(playlist.getId(), song.getId());
        this.playlist = playlist;
        this.song = song;
        this.position = position;
    }

    public Id getId() { return id; }
    public Playlist getPlaylist() { return playlist; }
    public Song getSong() { return song; }
    public int getPosition() { return position; }
    public Instant getAddedAt() { return addedAt; }
}
