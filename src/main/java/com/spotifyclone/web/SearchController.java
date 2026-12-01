package com.spotifyclone.web;

import com.spotifyclone.catalog.CatalogService;
import com.spotifyclone.catalog.CatalogService.SearchType;
import com.spotifyclone.web.dto.CatalogDtos.SearchResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/search")
@Tag(name = "Search & discovery")
public class SearchController {

    private final CatalogService catalog;

    public SearchController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @Operation(summary = "Search songs (by title) and artists (by name), with pagination",
            description = "Words of 3+ letters use the FULLTEXT index (prefix match: 'lov' finds 'Love'). "
                    + "Shorter queries fall back to a slower LIKE scan.")
    public SearchResponse search(
            @Parameter(example = "love") @RequestParam String q,
            @Parameter(description = "song, artist, or both: song,artist")
            @RequestParam(defaultValue = "song,artist") List<String> type,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int offset) {
        return catalog.search(q, parseTypes(type), limit, offset);
    }

    private static Set<SearchType> parseTypes(List<String> raw) {
        Set<SearchType> types = EnumSet.noneOf(SearchType.class);
        for (String t : raw) {
            try {
                types.add(SearchType.valueOf(t.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type must be song and/or artist, got: " + t);
            }
        }
        return types;
    }
}
