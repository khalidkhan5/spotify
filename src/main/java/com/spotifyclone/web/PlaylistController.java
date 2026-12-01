package com.spotifyclone.web;

import com.spotifyclone.library.PlaylistService;
import com.spotifyclone.web.dto.PlaylistDtos.AddSongsRequest;
import com.spotifyclone.web.dto.PlaylistDtos.CreatePlaylistRequest;
import com.spotifyclone.web.dto.PlaylistDtos.PlaylistResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/playlists")
@Tag(name = "Playlists")
public class PlaylistController {

    private final PlaylistService playlists;

    public PlaylistController(PlaylistService playlists) {
        this.playlists = playlists;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a playlist")
    public PlaylistResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreatePlaylistRequest request) {
        return playlists.create(CurrentUser.id(jwt), request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "A playlist with its songs in order (yours, or anyone's public one)")
    public PlaylistResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return playlists.get(CurrentUser.id(jwt), id);
    }

    @PutMapping("/{id}/songs")
    @Operation(summary = "Add songs at a position (owner only)",
            description = "Songs after that position move down to make room. 409 if a song is already in the playlist.")
    public PlaylistResponse addSongs(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                     @Valid @RequestBody AddSongsRequest request) {
        return playlists.addSongs(CurrentUser.id(jwt), id, request);
    }

    @DeleteMapping("/{id}/songs/{songId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a song (owner only); later songs move up to close the gap")
    public void removeSong(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long songId) {
        playlists.removeSong(CurrentUser.id(jwt), id, songId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a playlist (owner only)")
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        playlists.delete(CurrentUser.id(jwt), id);
    }
}
