package com.spotifyclone.catalog;

import com.spotifyclone.domain.Artist;
import com.spotifyclone.repository.ArtistRepository;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.repository.SongRepository.TrendingRow;
import com.spotifyclone.web.dto.CatalogDtos.ArtistSongsResponse;
import com.spotifyclone.web.dto.CatalogDtos.ArtistSummary;
import com.spotifyclone.web.dto.CatalogDtos.PageResponse;
import com.spotifyclone.web.dto.CatalogDtos.SearchResponse;
import com.spotifyclone.web.dto.CatalogDtos.TrendingItem;
import com.spotifyclone.web.dto.CatalogDtos.TrendingResponse;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Read-only browsing: search, trending, songs by artist. */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    public enum SearchType { SONG, ARTIST }

    public static final int TRENDING_WINDOW_DAYS = 7;

    private final SongRepository songs;
    private final ArtistRepository artists;
    private final SongLoader songLoader;

    public CatalogService(SongRepository songs, ArtistRepository artists, SongLoader songLoader) {
        this.songs = songs;
        this.artists = artists;
        this.songLoader = songLoader;
    }

    // ------------------------------------------------------------------ search

    public SearchResponse search(String rawQuery, Set<SearchType> types, int limit, int offset) {
        String cleaned = SearchText.clean(rawQuery);
        if (cleaned.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "q must contain at least one letter or digit");
        }
        Optional<String> fullText = SearchText.booleanModeQuery(cleaned);
        String like = SearchText.likePattern(cleaned);
        int fetch = limit + 1;   // one extra row tells us whether there is a next page

        PageResponse<SongResponse> songPage = null;
        if (types.contains(SearchType.SONG)) {
            List<Long> ids = fullText.isPresent()
                    ? songs.searchIdsFullText(fullText.get(), fetch, offset)
                    : songs.searchIdsLike(like, fetch, offset);
            songPage = songLoader.page(ids, limit, offset);
        }

        PageResponse<ArtistSummary> artistPage = null;
        if (types.contains(SearchType.ARTIST)) {
            List<Long> ids = fullText.isPresent()
                    ? artists.searchIdsFullText(fullText.get(), fetch, offset)
                    : artists.searchIdsLike(like, fetch, offset);
            boolean hasMore = ids.size() > limit;
            List<Long> pageIds = hasMore ? ids.subList(0, limit) : ids;
            Map<Long, Artist> byId = artists.findAllById(pageIds).stream()
                    .collect(Collectors.toMap(Artist::getId, Function.identity()));
            List<ArtistSummary> items = pageIds.stream().map(byId::get).filter(Objects::nonNull)
                    .map(ArtistSummary::of).toList();
            artistPage = new PageResponse<>(items, limit, offset, hasMore);
        }

        return new SearchResponse(rawQuery, songPage, artistPage);
    }

    // ------------------------------------------------------------------ trending

    public TrendingResponse trending(String genre, int limit) {
        String g = (genre == null || genre.isBlank()) ? null : genre.trim();
        Instant since = Instant.now().minus(Duration.ofDays(TRENDING_WINDOW_DAYS));
        List<TrendingRow> rows = songs.findTrending(since, g, limit);

        List<SongResponse> loaded = songLoader.load(rows.stream().map(TrendingRow::getSongId).toList());
        Map<Long, SongResponse> byId = loaded.stream().collect(Collectors.toMap(SongResponse::id, Function.identity()));
        List<TrendingItem> items = new ArrayList<>();
        int rank = 1;
        for (TrendingRow row : rows) {
            SongResponse song = byId.get(row.getSongId());
            if (song != null) {
                items.add(new TrendingItem(rank++, row.getPlayCount(), song));
            }
        }
        return new TrendingResponse(g, TRENDING_WINDOW_DAYS, items);
    }

    // ------------------------------------------------------------------ songs by artist

    public ArtistSongsResponse artistSongs(long artistId, int limit, int offset) {
        Artist artist = artists.findById(artistId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artist " + artistId + " not found"));
        List<Long> ids = songs.findIdsByArtist(artistId, limit + 1, offset);
        return new ArtistSongsResponse(ArtistSummary.of(artist), songLoader.page(ids, limit, offset));
    }
}
