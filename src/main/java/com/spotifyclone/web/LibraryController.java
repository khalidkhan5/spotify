package com.spotifyclone.web;

import com.spotifyclone.library.LibraryService;
import com.spotifyclone.library.PlaylistService;
import com.spotifyclone.web.dto.CatalogDtos.PageResponse;
import com.spotifyclone.web.dto.PlaylistDtos.PlaylistSummary;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** "My library": likes, follows, my playlists. All calls act on the logged-in user. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "My library", description = "Likes, follows and my playlists")
public class LibraryController {

    private final LibraryService library;
    private final PlaylistService playlists;

    public LibraryController(LibraryService library, PlaylistService playlists) {
        this.library = library;
        this.playlists = playlists;
    }

    @PostMapping("/songs/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Like a song (safe to repeat: liking twice = one like)")
    public void like(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        library.like(CurrentUser.id(jwt), id);
    }

    @DeleteMapping("/songs/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Unlike a song (safe to repeat)")
    public void unlike(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        library.unlike(CurrentUser.id(jwt), id);
    }

    @GetMapping("/users/me/liked-songs")
    @Operation(summary = "Songs I liked, most recent first")
    public PageResponse<SongResponse> likedSongs(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int offset) {
        return library.likedSongs(CurrentUser.id(jwt), limit, offset);
    }

    @GetMapping("/users/me/playlists")
    @Operation(summary = "My playlists with song counts, newest first")
    public List<PlaylistSummary> myPlaylists(@AuthenticationPrincipal Jwt jwt) {
        return playlists.listMine(CurrentUser.id(jwt));
    }

    @PostMapping("/users/me/follow/{artistId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Follow an artist (safe to repeat)")
    public void follow(@AuthenticationPrincipal Jwt jwt, @PathVariable long artistId) {
        library.follow(CurrentUser.id(jwt), artistId);
    }

    @DeleteMapping("/users/me/follow/{artistId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Unfollow an artist (safe to repeat)")
    public void unfollow(@AuthenticationPrincipal Jwt jwt, @PathVariable long artistId) {
        library.unfollow(CurrentUser.id(jwt), artistId);
    }
}
