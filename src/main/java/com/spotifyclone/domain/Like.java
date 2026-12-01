package com.spotifyclone.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * "User X likes song Y". Rows are written with an idempotent native INSERT
 * (see LikeRepository), so this entity mainly gives the repository a type to work with.
 */
@Entity(name = "SongLike")   // "Like" is a keyword in JPQL (WHERE x LIKE ...), so the entity gets another name
@Table(name = "likes")
public class Like {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "user_id")
        private Long userId;
        @Column(name = "song_id")
        private Long songId;

        protected Id() {}

        public Id(Long userId, Long songId) {
            this.userId = userId;
            this.songId = songId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Id other && Objects.equals(userId, other.userId) && Objects.equals(songId, other.songId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, songId);
        }
    }

    @EmbeddedId
    private Id id;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected Like() {
        // for JPA
    }

    public Id getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
}
