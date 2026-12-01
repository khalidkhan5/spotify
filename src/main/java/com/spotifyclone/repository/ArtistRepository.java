package com.spotifyclone.repository;

import com.spotifyclone.domain.Artist;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArtistRepository extends JpaRepository<Artist, Long> {

    Optional<Artist> findByUserId(Long userId);

    /** Full-text search on artist name (uses ft_artists_name). */
    @Query(value = """
            SELECT a.artist_id FROM artists a
            WHERE MATCH(a.name) AGAINST (:q IN BOOLEAN MODE)
            ORDER BY MATCH(a.name) AGAINST (:q IN BOOLEAN MODE) DESC, a.artist_id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> searchIdsFullText(@Param("q") String booleanQuery, @Param("limit") int limit, @Param("offset") int offset);

    @Query(value = """
            SELECT a.artist_id FROM artists a
            WHERE a.name LIKE :pattern
            ORDER BY a.name, a.artist_id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> searchIdsLike(@Param("pattern") String likePattern, @Param("limit") int limit, @Param("offset") int offset);
}
