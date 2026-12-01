package com.spotifyclone.service;

import com.spotifyclone.domain.Artist;
import com.spotifyclone.domain.Role;
import com.spotifyclone.domain.User;
import com.spotifyclone.repository.ArtistRepository;
import com.spotifyclone.repository.UserRepository;
import com.spotifyclone.web.dto.UserDtos.UpdateProfileRequest;
import com.spotifyclone.web.dto.UserDtos.UserResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    private final UserRepository users;
    private final ArtistRepository artists;

    public UserService(UserRepository users, ArtistRepository artists) {
        this.users = users;
        this.artists = artists;
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(long userId) {
        User user = load(userId);
        return UserResponse.of(user, artistIdOf(user));
    }

    /** Updates display name + country. For ARTIST accounts the artist profile follows along. */
    @Transactional
    public UserResponse updateProfile(long userId, UpdateProfileRequest req) {
        User user = load(userId);
        user.setDisplayName(req.displayName().trim());
        user.setCountry(req.country());

        Long artistId = null;
        if (user.getRole() == Role.ARTIST) {
            Artist artist = artists.findByUserId(userId).orElse(null);
            if (artist != null) {
                artist.setName(user.getDisplayName());
                artist.setCountry(user.getCountry());
                artistId = artist.getId();
            }
        }
        return UserResponse.of(user, artistId);
    }

    /** A valid token for a deleted user → 401, same as no token. */
    private User load(long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
    }

    private Long artistIdOf(User user) {
        if (user.getRole() != Role.ARTIST) {
            return null;
        }
        return artists.findByUserId(user.getId()).map(Artist::getId).orElse(null);
    }
}
