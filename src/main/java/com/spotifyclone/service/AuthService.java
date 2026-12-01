package com.spotifyclone.service;

import com.spotifyclone.config.JwtProperties;
import com.spotifyclone.domain.Artist;
import com.spotifyclone.domain.Role;
import com.spotifyclone.domain.User;
import com.spotifyclone.repository.ArtistRepository;
import com.spotifyclone.repository.UserRepository;
import com.spotifyclone.web.dto.AuthDtos.LoginRequest;
import com.spotifyclone.web.dto.AuthDtos.RegisterRequest;
import com.spotifyclone.web.dto.AuthDtos.TokenResponse;
import com.spotifyclone.web.dto.UserDtos.UserResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final ArtistRepository artists;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProps;
    private final MeterRegistry meters;

    public AuthService(UserRepository users, ArtistRepository artists, PasswordEncoder passwordEncoder,
                       JwtEncoder jwtEncoder, JwtProperties jwtProps, MeterRegistry meters) {
        this.users = users;
        this.artists = artists;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.jwtProps = jwtProps;
        this.meters = meters;
    }

    /** Creates the user; ARTIST sign-ups also get an artist profile, in the same transaction. */
    @Transactional
    public UserResponse register(RegisterRequest req) {
        String email = normalize(req.email());
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        Role role = Role.valueOf(req.role().name());
        User user = new User(email, passwordEncoder.encode(req.password()), req.displayName().trim(), role);
        user.setCountry(req.country());
        users.save(user);

        Long artistId = null;
        if (role == Role.ARTIST) {
            artistId = artists.save(new Artist(user, user.getDisplayName(), user.getCountry())).getId();
        }
        return UserResponse.of(user, artistId);
    }

    /** Checks the password and returns a signed JWT. Same error for "no such email" and "wrong password". */
    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = users.findByEmail(normalize(req.email()))
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .orElse(null);
        if (user == null) {
            // A spike in failures = someone guessing passwords. Never log the password itself.
            meters.counter("auth.logins", "result", "failure").increment();
            log.info("Login failed");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        meters.counter("auth.logins", "result", "success").increment();
        log.info("Login ok for user {}", user.getId());

        user.setLastLogin(Instant.now());   // saved automatically at commit (JPA dirty checking)
        return new TokenResponse(issueToken(user), "Bearer", jwtProps.ttl().toSeconds());
    }

    /**
     * Token contents (the "claims"): who (sub = user id), role, email, who issued it, when it expires.
     * Anyone can READ a JWT (it's only base64), so never put secrets in it. The signature only stops
     * anyone from CHANGING it.
     */
    private String issueToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProps.issuer())
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(jwtProps.ttl()))
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
