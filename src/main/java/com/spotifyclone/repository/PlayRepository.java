package com.spotifyclone.repository;

import com.spotifyclone.domain.Play;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlayRepository extends JpaRepository<Play, Long> {
    // Trending queries are added in Phase 6.
}
