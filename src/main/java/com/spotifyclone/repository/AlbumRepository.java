package com.spotifyclone.repository;

import com.spotifyclone.domain.Album;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlbumRepository extends JpaRepository<Album, Long> {

    /** Used by upload: reuse the artist's album if the title already exists, otherwise create it. */
    Optional<Album> findByArtistIdAndTitle(Long artistId, String title);
}
