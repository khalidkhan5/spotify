package com.spotifyclone.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "songs")
public class Song {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "song_id")
    private Long id;

    @Column(nullable = false)
    private String title;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "album_id", nullable = false)
    private Album album;

    /** Main artist: a shortcut so "songs by artist" doesn't need the join table. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "primary_artist_id", nullable = false)
    private Artist primaryArtist;

    /** All artists on the song, including features (the artist_songs join table). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "artist_songs",
            joinColumns = @JoinColumn(name = "song_id"),
            inverseJoinColumns = @JoinColumn(name = "artist_id"))
    private Set<Artist> artists = new HashSet<>();

    private String genre;

    @Column(name = "duration_sec")
    private Integer durationSec;

    @Column(name = "bitrate_kbps")
    private Integer bitrateKbps;

    @Column(nullable = false)
    private String format;

    /** S3 object key, e.g. artist/7/album/3/42.ogg. Signed URLs are generated from it on demand. */
    @Column(name = "file_key", nullable = false)
    private String fileKey;

    @Column(name = "release_date")
    private LocalDate releaseDate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Song() {
        // for JPA
    }

    public Song(String title, Album album, Artist primaryArtist, String format, String fileKey) {
        this.title = title;
        this.album = album;
        this.primaryArtist = primaryArtist;
        this.format = format;
        this.fileKey = fileKey;
        this.artists.add(primaryArtist);
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public Album getAlbum() { return album; }
    public Artist getPrimaryArtist() { return primaryArtist; }
    public Set<Artist> getArtists() { return artists; }
    public String getGenre() { return genre; }
    public Integer getDurationSec() { return durationSec; }
    public Integer getBitrateKbps() { return bitrateKbps; }
    public String getFormat() { return format; }
    public String getFileKey() { return fileKey; }
    public LocalDate getReleaseDate() { return releaseDate; }
    public Instant getCreatedAt() { return createdAt; }

    public void setGenre(String genre) { this.genre = genre; }
    public void setDurationSec(Integer durationSec) { this.durationSec = durationSec; }
    public void setBitrateKbps(Integer bitrateKbps) { this.bitrateKbps = bitrateKbps; }
    public void setFileKey(String fileKey) { this.fileKey = fileKey; }
    public void setReleaseDate(LocalDate releaseDate) { this.releaseDate = releaseDate; }
}
