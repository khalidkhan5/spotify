package com.spotifyclone.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.spotifyclone.web.dto.SongDtos.SongResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class PlaylistDtos {

    private PlaylistDtos() {}

    // @JsonProperty("isPublic") keeps the JSON name exactly "isPublic" (otherwise Jackson may
    // treat isPublic() as a getter for a property called "public").

    public record CreatePlaylistRequest(
            @NotBlank @Size(max = 200) @Schema(example = "My Favorites") String name,
            @JsonProperty("isPublic") @Schema(example = "false") boolean isPublic
    ) {}

    public record AddSongsRequest(
            @NotEmpty @Size(max = 100) @Schema(example = "[1, 2, 3]") List<@NotNull Long> songIds,
            @Min(0) @Schema(description = "0 = top of the playlist. Leave out to add at the end. "
                    + "Bigger than the playlist size = add at the end.", example = "0") Integer position
    ) {}

    public record PlaylistSummary(
            Long id,
            String name,
            @JsonProperty("isPublic") boolean isPublic,
            long songCount,
            Instant createdAt
    ) {}

    public record PlaylistItemResponse(int position, Instant addedAt, SongResponse song) {}

    public record PlaylistResponse(
            Long id,
            String name,
            @JsonProperty("isPublic") boolean isPublic,
            Long ownerId,
            Instant createdAt,
            List<PlaylistItemResponse> items
    ) {}
}
