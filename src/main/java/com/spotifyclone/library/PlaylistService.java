package com.spotifyclone.library;

import com.spotifyclone.domain.Playlist;
import com.spotifyclone.domain.PlaylistItem;
import com.spotifyclone.domain.Song;
import com.spotifyclone.repository.PlaylistItemRepository;
import com.spotifyclone.repository.PlaylistRepository;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.repository.UserRepository;
import com.spotifyclone.web.dto.PlaylistDtos.AddSongsRequest;
import com.spotifyclone.web.dto.PlaylistDtos.CreatePlaylistRequest;
import com.spotifyclone.web.dto.PlaylistDtos.PlaylistItemResponse;
import com.spotifyclone.web.dto.PlaylistDtos.PlaylistResponse;
import com.spotifyclone.web.dto.PlaylistDtos.PlaylistSummary;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Who may do what:
 *   - view:   the owner, or anyone if the playlist is public. Otherwise 404 (not 403), so
 *             strangers can't even learn that a private playlist with that id exists.
 *   - change: the owner only → 403 for anyone else who can see it.
 */
@Service
public class PlaylistService {

    public static final int MAX_SONGS_PER_PLAYLIST = 1000;

    private final PlaylistRepository playlists;
    private final PlaylistItemRepository items;
    private final SongRepository songs;
    private final UserRepository users;

    public PlaylistService(PlaylistRepository playlists, PlaylistItemRepository items,
                           SongRepository songs, UserRepository users) {
        this.playlists = playlists;
        this.items = items;
        this.songs = songs;
        this.users = users;
    }

    @Transactional
    public PlaylistResponse create(long userId, CreatePlaylistRequest req) {
        Playlist p = playlists.save(new Playlist(users.getReferenceById(userId), req.name().trim(), req.isPublic()));
        return new PlaylistResponse(p.getId(), p.getName(), p.isPublic(), userId, p.getCreatedAt(), List.of());
    }

    @Transactional(readOnly = true)
    public PlaylistResponse get(long userId, long playlistId) {
        Playlist p = playlists.findById(playlistId).orElseThrow(() -> notFound(playlistId));
        if (!p.isPublic() && !p.isOwnedBy(userId)) {
            throw notFound(playlistId);
        }
        return toResponse(p);
    }

    @Transactional(readOnly = true)
    public List<PlaylistSummary> listMine(long userId) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : playlists.countSongsPerPlaylist(userId)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return playlists.findByOwnerIdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(p -> new PlaylistSummary(p.getId(), p.getName(), p.isPublic(),
                        counts.getOrDefault(p.getId(), 0L), p.getCreatedAt()))
                .toList();
    }

    /** PUT /playlists/{id}/songs: insert songs, in the given order, starting at `position`. */
    @Transactional
    public PlaylistResponse addSongs(long userId, long playlistId, AddSongsRequest req) {
        Playlist p = loadForEdit(userId, playlistId);   // row is now locked until commit

        Set<Long> songIds = new LinkedHashSet<>(req.songIds());   // keeps request order
        if (songIds.size() != req.songIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "songIds contains duplicates");
        }
        List<Song> found = songs.findAllById(songIds);
        if (found.size() != songIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown song id in songIds");
        }
        List<Long> already = items.findSongIdsAlreadyIn(playlistId, songIds);
        if (!already.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already in playlist: " + already);
        }

        int size = (int) items.countByPlaylist(playlistId);
        if (size + songIds.size() > MAX_SONGS_PER_PLAYLIST) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A playlist can hold at most " + MAX_SONGS_PER_PLAYLIST + " songs");
        }
        int at = (req.position() == null) ? size : Math.min(req.position(), size);

        items.shiftUp(playlistId, at, songIds.size());   // make a gap of n slots at `at`
        Map<Long, Song> byId = new HashMap<>();
        found.forEach(s -> byId.put(s.getId(), s));
        int pos = at;
        for (Long songId : songIds) {
            items.save(new PlaylistItem(p, byId.get(songId), pos++));
        }
        items.flush();
        return toResponse(p);
    }

    @Transactional
    public void removeSong(long userId, long playlistId, long songId) {
        loadForEdit(userId, playlistId);
        PlaylistItem item = items.findById(new PlaylistItem.Id(playlistId, songId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Song " + songId + " is not in this playlist"));
        int removedAt = item.getPosition();
        items.delete(item);
        items.shiftDown(playlistId, removedAt);   // flushes the DELETE first, then closes the gap
    }

    @Transactional
    public void delete(long userId, long playlistId) {
        Playlist p = loadForEdit(userId, playlistId);
        playlists.delete(p);   // playlist_items rows go too: ON DELETE CASCADE in the schema
    }

    // ------------------------------------------------------------------ helpers

    private Playlist loadForEdit(long userId, long playlistId) {
        Playlist p = playlists.findByIdForUpdate(playlistId).orElseThrow(() -> notFound(playlistId));
        if (!p.isOwnedBy(userId)) {
            if (!p.isPublic()) {
                throw notFound(playlistId);
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner can change this playlist");
        }
        return p;
    }

    private PlaylistResponse toResponse(Playlist p) {
        List<PlaylistItemResponse> list = items.findItemsWithSongs(p.getId()).stream()
                .map(i -> new PlaylistItemResponse(i.getPosition(), i.getAddedAt(), SongResponse.of(i.getSong())))
                .toList();
        return new PlaylistResponse(p.getId(), p.getName(), p.isPublic(), p.getOwner().getId(), p.getCreatedAt(), list);
    }

    private static ResponseStatusException notFound(long playlistId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Playlist " + playlistId + " not found");
    }
}
