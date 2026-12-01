package com.spotifyclone.repository;

import com.spotifyclone.domain.Playlist;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaylistRepository extends JpaRepository<Playlist, Long> {

    /**
     * SELECT ... FOR UPDATE: locks this playlist row until the transaction ends.
     * Two requests editing the SAME playlist at the same moment now take turns, so they can't
     * both read "size = 5" and both insert at position 5. Edits to OTHER playlists aren't blocked.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Playlist p where p.id = :id")
    Optional<Playlist> findByIdForUpdate(@Param("id") long id);

    /** Spring Data writes this query from the method name: owner.id = ? ORDER BY createdAt DESC. */
    List<Playlist> findByOwnerIdOrderByCreatedAtDescIdDesc(long ownerId);

    /** Song count per playlist for one owner, in one GROUP BY query: rows of [playlistId, count]. */
    @Query("""
            select i.playlist.id, count(i) from PlaylistItem i
            where i.playlist.owner.id = :ownerId
            group by i.playlist.id
            """)
    List<Object[]> countSongsPerPlaylist(@Param("ownerId") long ownerId);
}
