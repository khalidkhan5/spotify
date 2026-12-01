package com.spotifyclone.repository;

import com.spotifyclone.domain.Song;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Pattern used by the list queries below (search, artist songs):
 *   1. a fast query that returns only the matching song IDS, in the right order, one page of them
 *   2. findAllWithDetails(ids) loads those songs + album + artists in ONE query (JOIN FETCH)
 * This avoids the "N+1 query problem" (1 query for the list, then 1 more query per song).
 */
public interface SongRepository extends JpaRepository<Song, Long> {

    @Query("""
            select distinct s from Song s
              join fetch s.album
              join fetch s.primaryArtist
              left join fetch s.artists
            where s.id in :ids
            """)
    List<Song> findAllWithDetails(@Param("ids") Collection<Long> ids);

    /** Full-text search (uses ft_songs_title). Best match first. */
    @Query(value = """
            SELECT s.song_id FROM songs s
            WHERE MATCH(s.title) AGAINST (:q IN BOOLEAN MODE)
            ORDER BY MATCH(s.title) AGAINST (:q IN BOOLEAN MODE) DESC, s.song_id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> searchIdsFullText(@Param("q") String booleanQuery, @Param("limit") int limit, @Param("offset") int offset);

    /** Fallback for very short queries ("Yo") that FULLTEXT ignores. Can't use an index: scans the table. */
    @Query(value = """
            SELECT s.song_id FROM songs s
            WHERE s.title LIKE :pattern
            ORDER BY s.title, s.song_id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> searchIdsLike(@Param("pattern") String likePattern, @Param("limit") int limit, @Param("offset") int offset);

    /** All songs the artist is on (as main artist OR featured), newest release first. */
    @Query(value = """
            SELECT s.song_id FROM songs s
            JOIN artist_songs x ON x.song_id = s.song_id
            WHERE x.artist_id = :artistId
            ORDER BY s.release_date DESC, s.song_id DESC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> findIdsByArtist(@Param("artistId") long artistId, @Param("limit") int limit, @Param("offset") int offset);

    /** One row of the trending query. Spring fills it from the SQL column aliases. */
    interface TrendingRow {
        Long getSongId();
        Long getPlayCount();
    }

    /**
     * Most-played songs since :since. The (played_at, song_id) index means MySQL reads only
     * the recent part of the plays table, not all of history.
     */
    @Query(value = """
            SELECT p.song_id AS songId, COUNT(*) AS playCount
            FROM plays p
            JOIN songs s ON s.song_id = p.song_id
            WHERE p.played_at >= :since
              AND (:genre IS NULL OR s.genre = :genre)
            GROUP BY p.song_id
            ORDER BY playCount DESC, p.song_id
            LIMIT :limit
            """, nativeQuery = true)
    List<TrendingRow> findTrending(@Param("since") Instant since, @Param("genre") String genre, @Param("limit") int limit);
}
