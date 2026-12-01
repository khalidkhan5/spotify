package com.spotifyclone.repository;

import com.spotifyclone.domain.Follow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FollowRepository extends JpaRepository<Follow, Follow.Id> {

    /** Idempotent follow (same trick as LikeRepository.like). */
    @Modifying
    @Query(value = """
            INSERT INTO follows (user_id, artist_id) VALUES (:userId, :artistId)
            ON DUPLICATE KEY UPDATE user_id = user_id
            """, nativeQuery = true)
    int follow(@Param("userId") long userId, @Param("artistId") long artistId);

    @Modifying
    @Query(value = "DELETE FROM follows WHERE user_id = :userId AND artist_id = :artistId", nativeQuery = true)
    int unfollow(@Param("userId") long userId, @Param("artistId") long artistId);
}
