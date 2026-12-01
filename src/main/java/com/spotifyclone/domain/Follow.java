package com.spotifyclone.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** "User X follows artist Y". Written with an idempotent native INSERT (see FollowRepository). */
@Entity
@Table(name = "follows")
public class Follow {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "user_id")
        private Long userId;
        @Column(name = "artist_id")
        private Long artistId;

        protected Id() {}

        public Id(Long userId, Long artistId) {
            this.userId = userId;
            this.artistId = artistId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Id other && Objects.equals(userId, other.userId) && Objects.equals(artistId, other.artistId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, artistId);
        }
    }

    @EmbeddedId
    private Id id;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected Follow() {
        // for JPA
    }

    public Id getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
}
