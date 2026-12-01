-- V1: full initial schema (see docs/REQUIREMENTS.md §6).
-- Flyway runs this ONCE, the first time the app connects to an empty database,
-- and records it in the flyway_schema_history table. Never edit this file after it has run:
-- schema changes go in a NEW file (V2__..., V3__...).
--
-- utf8mb4 = full Unicode (Hindi titles, emoji). utf8mb4_0900_ai_ci = case-insensitive compare,
-- so 'Khalid@x.com' and 'khalid@x.com' count as the same email for the UNIQUE constraint.

CREATE TABLE users (
    user_id           BIGINT       NOT NULL AUTO_INCREMENT,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    display_name      VARCHAR(100) NOT NULL,
    role              VARCHAR(20)  NOT NULL,                 -- USER | ARTIST | ADMIN
    subscription_type VARCHAR(20)  NOT NULL DEFAULT 'FREE',  -- FREE | PREMIUM
    country           VARCHAR(2)   NULL,                     -- ISO code, e.g. IN
    created_at        DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    last_login        DATETIME(6)  NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- An artist profile. Linked to the user account that manages it (one account = one artist).
CREATE TABLE artists (
    artist_id  BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NULL,
    name       VARCHAR(200) NOT NULL,
    country    VARCHAR(2)   NULL,
    created_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (artist_id),
    CONSTRAINT uk_artists_user UNIQUE (user_id),
    CONSTRAINT fk_artists_user FOREIGN KEY (user_id) REFERENCES users (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE albums (
    album_id     BIGINT       NOT NULL AUTO_INCREMENT,
    artist_id    BIGINT       NOT NULL,
    title        VARCHAR(200) NOT NULL,
    release_date DATE         NULL,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (album_id),
    CONSTRAINT uk_albums_artist_title UNIQUE (artist_id, title),
    CONSTRAINT fk_albums_artist FOREIGN KEY (artist_id) REFERENCES artists (artist_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE songs (
    song_id           BIGINT       NOT NULL AUTO_INCREMENT,
    title             VARCHAR(200) NOT NULL,
    album_id          BIGINT       NOT NULL,
    primary_artist_id BIGINT       NOT NULL,
    genre             VARCHAR(50)  NULL,
    duration_sec      INT          NULL,
    bitrate_kbps      INT          NULL,
    format            VARCHAR(10)  NOT NULL,   -- ogg | m4a | mp3
    file_key          VARCHAR(512) NOT NULL,   -- S3 key, e.g. artist/7/album/3/42.ogg (never a full URL)
    release_date      DATE         NULL,
    created_at        DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (song_id),
    KEY idx_songs_artist (primary_artist_id),
    KEY idx_songs_album (album_id),
    KEY idx_songs_genre (genre),
    CONSTRAINT fk_songs_album FOREIGN KEY (album_id) REFERENCES albums (album_id),
    CONSTRAINT fk_songs_artist FOREIGN KEY (primary_artist_id) REFERENCES artists (artist_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Many-to-many: a song can have several artists (features / collaborations).
CREATE TABLE artist_songs (
    song_id   BIGINT NOT NULL,
    artist_id BIGINT NOT NULL,
    PRIMARY KEY (song_id, artist_id),
    KEY idx_artist_songs_artist (artist_id),
    CONSTRAINT fk_artist_songs_song FOREIGN KEY (song_id) REFERENCES songs (song_id) ON DELETE CASCADE,
    CONSTRAINT fk_artist_songs_artist FOREIGN KEY (artist_id) REFERENCES artists (artist_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE playlists (
    playlist_id BIGINT       NOT NULL AUTO_INCREMENT,
    owner_id    BIGINT       NOT NULL,
    name        VARCHAR(200) NOT NULL,
    is_public   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (playlist_id),
    KEY idx_playlists_owner (owner_id),
    CONSTRAINT fk_playlists_owner FOREIGN KEY (owner_id) REFERENCES users (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE playlist_items (
    playlist_id BIGINT      NOT NULL,
    song_id     BIGINT      NOT NULL,
    position    INT         NOT NULL,
    added_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (playlist_id, song_id),
    KEY idx_playlist_items_order (playlist_id, position),
    CONSTRAINT fk_playlist_items_playlist FOREIGN KEY (playlist_id) REFERENCES playlists (playlist_id) ON DELETE CASCADE,
    CONSTRAINT fk_playlist_items_song FOREIGN KEY (song_id) REFERENCES songs (song_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Composite primary key = a user can like a song only once (liking twice is a no-op).
CREATE TABLE likes (
    user_id    BIGINT      NOT NULL,
    song_id    BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id, song_id),
    KEY idx_likes_song (song_id),
    CONSTRAINT fk_likes_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_likes_song FOREIGN KEY (song_id) REFERENCES songs (song_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE follows (
    user_id    BIGINT      NOT NULL,
    artist_id  BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id, artist_id),
    KEY idx_follows_artist (artist_id),
    CONSTRAINT fk_follows_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_follows_artist FOREIGN KEY (artist_id) REFERENCES artists (artist_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- One row per play. Feeds "trending" (plays in the last 7 days).
-- Index on (played_at, song_id) so "last 7 days" scans only recent rows.
CREATE TABLE plays (
    play_id   BIGINT      NOT NULL AUTO_INCREMENT,
    user_id   BIGINT      NOT NULL,
    song_id   BIGINT      NOT NULL,
    played_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (play_id),
    KEY idx_plays_time_song (played_at, song_id),
    CONSTRAINT fk_plays_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_plays_song FOREIGN KEY (song_id) REFERENCES songs (song_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
