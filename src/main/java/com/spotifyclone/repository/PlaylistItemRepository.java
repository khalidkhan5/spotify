package com.spotifyclone.repository;

import com.spotifyclone.domain.PlaylistItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Positions are kept as 0, 1, 2, ... with no gaps.
 *   insert n songs at p → shift everything at >= p up by n, then insert at p .. p+n-1
 *   remove song at p    → delete it, then shift everything after p down by 1
 */
public interface PlaylistItemRepository extends JpaRepository<PlaylistItem, PlaylistItem.Id> {

    /** The playlist's songs in order, each with album + artists, in one query. */
    @Query("""
            select i from PlaylistItem i
              join fetch i.song s
              join fetch s.album
              join fetch s.primaryArtist
              left join fetch s.artists
            where i.playlist.id = :playlistId
            order by i.position
            """)
    List<PlaylistItem> findItemsWithSongs(@Param("playlistId") long playlistId);

    @Query("select count(i) from PlaylistItem i where i.playlist.id = :playlistId")
    long countByPlaylist(@Param("playlistId") long playlistId);

    @Query("select i.song.id from PlaylistItem i where i.playlist.id = :playlistId and i.song.id in :songIds")
    List<Long> findSongIdsAlreadyIn(@Param("playlistId") long playlistId, @Param("songIds") Collection<Long> songIds);

    /** Make room: one UPDATE statement moves all later songs, no matter how many. */
    @Modifying(flushAutomatically = true)
    @Query("update PlaylistItem i set i.position = i.position + :by where i.playlist.id = :playlistId and i.position >= :from")
    int shiftUp(@Param("playlistId") long playlistId, @Param("from") int from, @Param("by") int by);

    /** Close the gap left by a removed song. */
    @Modifying(flushAutomatically = true)
    @Query("update PlaylistItem i set i.position = i.position - 1 where i.playlist.id = :playlistId and i.position > :removed")
    int shiftDown(@Param("playlistId") long playlistId, @Param("removed") int removedPosition);
}
