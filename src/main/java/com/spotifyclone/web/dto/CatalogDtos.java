package com.spotifyclone.web.dto;

import com.spotifyclone.domain.Artist;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {}

    /**
     * One page of results. No "total" count on purpose: counting every match costs a second,
     * often slow, query. Instead we fetch limit+1 rows: if the extra row exists, hasMore = true.
     */
    public record PageResponse<T>(
            List<T> items,
            int limit,
            int offset,
            @Schema(description = "true = call again with offset + limit for the next page") boolean hasMore
    ) {}

    public record ArtistSummary(Long id, String name, String country) {
        public static ArtistSummary of(Artist a) { return new ArtistSummary(a.getId(), a.getName(), a.getCountry()); }
    }

    /** songs / artists is null when that type wasn't requested. */
    public record SearchResponse(
            String query,
            PageResponse<SongResponse> songs,
            PageResponse<ArtistSummary> artists
    ) {}

    public record TrendingItem(int rank, long playCount, SongResponse song) {}

    public record TrendingResponse(String genre, int windowDays, List<TrendingItem> items) {}

    public record ArtistSongsResponse(ArtistSummary artist, PageResponse<SongResponse> songs) {}
}
