package com.spotifyclone.web;

import com.spotifyclone.catalog.CatalogService;
import com.spotifyclone.web.dto.CatalogDtos.ArtistSongsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/artists")
@Tag(name = "Search & discovery")
public class ArtistController {

    private final CatalogService catalog;

    public ArtistController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/{id}/songs")
    @Operation(summary = "All songs by an artist (main or featured), newest release first")
    public ArtistSongsResponse songs(
            @PathVariable long id,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int offset) {
        return catalog.artistSongs(id, limit, offset);
    }
}
