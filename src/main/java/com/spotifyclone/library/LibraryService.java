package com.spotifyclone.library;

import com.spotifyclone.catalog.SongLoader;
import com.spotifyclone.repository.ArtistRepository;
import com.spotifyclone.repository.FollowRepository;
import com.spotifyclone.repository.LikeRepository;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.web.dto.CatalogDtos.PageResponse;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Likes and follows. Every write here is IDEMPOTENT: doing it twice has the same result as
 * doing it once. That matters because clients retry. A phone on a bad network may send
 * "like" twice without knowing the first one worked, and that must not fail or double-count.
 */
@Service
public class LibraryService {

    private final LikeRepository likes;
    private final FollowRepository follows;
    private final SongRepository songs;
    private final ArtistRepository artists;
    private final SongLoader songLoader;

    public LibraryService(LikeRepository likes, FollowRepository follows, SongRepository songs,
                          ArtistRepository artists, SongLoader songLoader) {
        this.likes = likes;
        this.follows = follows;
        this.songs = songs;
        this.artists = artists;
        this.songLoader = songLoader;
    }

    @Transactional
    public void like(long userId, long songId) {
        if (!songs.existsById(songId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Song " + songId + " not found");
        }
        likes.like(userId, songId);
    }

    @Transactional
    public void unlike(long userId, long songId) {
        likes.unlike(userId, songId);
    }

    @Transactional(readOnly = true)
    public PageResponse<SongResponse> likedSongs(long userId, int limit, int offset) {
        return songLoader.page(likes.findLikedSongIds(userId, limit + 1, offset), limit, offset);
    }

    @Transactional
    public void follow(long userId, long artistId) {
        if (!artists.existsById(artistId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Artist " + artistId + " not found");
        }
        follows.follow(userId, artistId);
    }

    @Transactional
    public void unfollow(long userId, long artistId) {
        follows.unfollow(userId, artistId);
    }
}
