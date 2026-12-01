package com.spotifyclone.web;

import com.spotifyclone.catalog.CatalogService;
import com.spotifyclone.playback.PlaybackService;
import com.spotifyclone.web.dto.CatalogDtos.TrendingResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import com.spotifyclone.storage.StorageService.StoredStream;
import com.spotifyclone.upload.SongUploadService;
import com.spotifyclone.upload.SongUploadService.UploadSongRequest;
import com.spotifyclone.web.dto.SongDtos.SongPlaybackResponse;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/songs")
@Tag(name = "Songs", description = "Upload and play songs")
public class SongController {

    private final SongUploadService uploadService;
    private final PlaybackService playbackService;
    private final CatalogService catalogService;

    public SongController(SongUploadService uploadService, PlaybackService playbackService,
                          CatalogService catalogService) {
        this.uploadService = uploadService;
        this.playbackService = playbackService;
        this.catalogService = catalogService;
    }

    // ---------------------------------------------------------------- write flow (Phase 4)

    /**
     * multipart/form-data = the browser-style "form with a file" request. Swagger shows a file
     * picker plus a text box for each field.
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ARTIST')")   // USER accounts get 403 Forbidden
    @Operation(summary = "Upload a song (ARTIST only). .ogg / .m4a / .mp3, max 20 MB",
            description = "The album is created automatically the first time you use a new albumTitle.")
    public SongResponse upload(
            @AuthenticationPrincipal Jwt jwt,
            @RequestPart("file") MultipartFile file,
            @RequestParam String title,
            @RequestParam String albumTitle,
            @RequestParam(required = false) String genre,
            @Parameter(description = "yyyy-MM-dd", example = "2026-11-20")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate releaseDate,
            @Parameter(description = "Other artists featured on the song (artist ids)")
            @RequestParam(required = false) List<Long> featuredArtistIds) {
        return uploadService.upload(CurrentUser.id(jwt), file,
                new UploadSongRequest(title, albumTitle, genre, releaseDate, featuredArtistIds));
    }

    // ---------------------------------------------------------------- discovery (Phase 6)

    /** "/trending" is a fixed path, so Spring matches it before the "/{id}" pattern below. */
    @GetMapping("/trending")
    @Operation(summary = "Most-played songs in the last 7 days, optionally for one genre")
    public TrendingResponse trending(
            @Parameter(example = "pop") @RequestParam(required = false) String genre,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return catalogService.trending(genre, limit);
    }

    // ---------------------------------------------------------------- read flow (Phase 5)

    @GetMapping("/{id}")
    @Operation(summary = "Song metadata + a signed streamUrl (valid 15 min)",
            description = "Open streamUrl in a new browser tab: the song plays straight from S3, "
                    + "and seeking works. After it expires the link returns 403.")
    public SongPlaybackResponse get(@PathVariable long id) {
        return playbackService.getForPlayback(id);
    }

    /**
     * The "server streams the bytes itself" alternative, kept for comparison.
     * Writes straight to the HTTP response so you can see exactly what happens:
     * status 206 + Content-Range for a range request, 200 for the whole file.
     */
    @GetMapping("/{id}/stream")
    @Operation(summary = "Alternative: stream audio THROUGH the API server (supports Range header)",
            description = "Send header Range: bytes=0-99999 to get just the first 100 KB (206 Partial Content). "
                    + "Compare with GET /songs/{id}: here every byte passes through our server.")
    public void stream(@PathVariable long id,
                       @Parameter(description = "e.g. bytes=0-99999")
                       @RequestHeader(value = HttpHeaders.RANGE, required = false) String range,
                       HttpServletResponse response) throws IOException {
        StoredStream audio = playbackService.openStream(id, range);
        try (InputStream body = audio.body()) {
            response.setStatus(audio.contentRange() != null ? HttpStatus.PARTIAL_CONTENT.value() : HttpStatus.OK.value());
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");   // tells players "you may seek"
            response.setContentType(audio.contentType());
            response.setContentLengthLong(audio.contentLength());
            if (audio.contentRange() != null) {
                response.setHeader(HttpHeaders.CONTENT_RANGE, audio.contentRange());   // e.g. bytes 0-99999/4200000
            }
            body.transferTo(response.getOutputStream());   // S3 → our server → client, chunk by chunk
        }
    }

    @PostMapping("/{id}/play")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Record that I played this song (analytics; feeds trending)")
    public void recordPlay(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        playbackService.recordPlay(CurrentUser.id(jwt), id);
    }
}
