package com.spotifyclone.catalog;

import com.spotifyclone.domain.Song;
import com.spotifyclone.repository.SongRepository;
import com.spotifyclone.web.dto.CatalogDtos.PageResponse;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Step 2 of the "ids first, then details" pattern used by every song list
 * (search, artist songs, liked songs): load full songs for an ordered list of ids
 * in ONE query, and keep the order. Call inside a transaction.
 */
@Component
public class SongLoader {

    private final SongRepository songs;

    public SongLoader(SongRepository songs) {
        this.songs = songs;
    }

    public List<SongResponse> load(List<Long> orderedIds) {
        if (orderedIds.isEmpty()) {
            return List.of();   // skip an "IN ()" query
        }
        Map<Long, Song> byId = songs.findAllWithDetails(orderedIds).stream()
                .collect(Collectors.toMap(Song::getId, Function.identity()));
        return orderedIds.stream().map(byId::get).filter(Objects::nonNull).map(SongResponse::of).toList();
    }

    /** ids = up to limit+1 ordered ids (the extra one only signals "there's a next page"). */
    public PageResponse<SongResponse> page(List<Long> ids, int limit, int offset) {
        boolean hasMore = ids.size() > limit;
        List<Long> pageIds = hasMore ? ids.subList(0, limit) : ids;
        return new PageResponse<>(load(pageIds), limit, offset, hasMore);
    }
}
