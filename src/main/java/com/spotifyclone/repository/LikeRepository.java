package com.spotifyclone.repository;

import com.spotifyclone.domain.Like;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LikeRepository extends JpaRepository<Like, Like.Id> {

    /**
     * IDEMPOTENT like: liking twice leaves exactly one row and no error.
     * "ON DUPLICATE KEY UPDATE" = if the (user_id, song_id) primary key already exists, do a
     * no-op update instead of failing. Unlike INSERT IGNORE, real errors (like a bad song id
     * breaking the foreign key) still fail loudly.
     */
    @Modifying
    @Query(value = """
            INSERT INTO likes (user_id, song_id) VALUES (:userId, :songId)
            ON DUPLICATE KEY UPDATE user_id = user_id
            """, nativeQuery = true)
    int like(@Param("userId") long userId, @Param("songId") long songId);

    /** Idempotent too: unliking something not liked simply deletes 0 rows. */
    @Modifying
    @Query(value = "DELETE FROM likes WHERE user_id = :userId AND song_id = :songId", nativeQuery = true)
    int unlike(@Param("userId") long userId, @Param("songId") long songId);

    /** Most recently liked first; the PRIMARY KEY (user_id, song_id) index finds the user's rows. */
    @Query(value = """
            SELECT song_id FROM likes
            WHERE user_id = :userId
            ORDER BY created_at DESC, song_id DESC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Long> findLikedSongIds(@Param("userId") long userId, @Param("limit") int limit, @Param("offset") int offset);
}
