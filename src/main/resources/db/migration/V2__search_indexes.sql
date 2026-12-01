-- V2: full-text search indexes (Phase 6).
-- A normal index (B-tree) can only find text that STARTS with your query: LIKE 'love%'.
-- A FULLTEXT index splits text into words, so 'love' finds "Endless Love Song" too, fast.
-- Queried with:  MATCH(title) AGAINST ('+love*' IN BOOLEAN MODE)
--
-- This is a NEW file instead of an edit to V1: V1 has already run on any existing database,
-- and Flyway would refuse to start if V1's contents changed (checksum mismatch).

ALTER TABLE songs   ADD FULLTEXT INDEX ft_songs_title (title);
ALTER TABLE artists ADD FULLTEXT INDEX ft_artists_name (name);
