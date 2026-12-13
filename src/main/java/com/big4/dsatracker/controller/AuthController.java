package com.big4.dsatracker.controller;

import com.big4.dsatracker.dto.AuthRequest;
import com.big4.dsatracker.dto.AuthResponse;
import com.big4.dsatracker.entity.AppUser;
import com.big4.dsatracker.repository.AppUserRepository;
import com.big4.dsatracker.security.JwtAuthenticationFilter;
import com.big4.dsatracker.security.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

// Authentication API:
//   POST /api/auth/register  create an account and log in
//   POST /api/auth/login     exchange username/password for a JWT
//   POST /api/auth/logout    clear the auth cookie
//   GET  /api/auth/me        the currently authenticated user
// The JWT is returned in the response body (for API clients, sent back as
// "Authorization: Bearer <token>") and also set as an HttpOnly cookie so the
// browser pages are authenticated automatically.
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final boolean cookieSecure;

    public AuthController(AuthenticationManager authenticationManager, AppUserRepository userRepository,
                          PasswordEncoder passwordEncoder, JwtService jwtService,
                          @Value("${jwt.cookie-secure:false}") boolean cookieSecure) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.cookieSecure = cookieSecure;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody AuthRequest request, HttpServletResponse response) {
        String username = request.username().trim();
        if (userRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Username already taken"));
        }
        userRepository.save(new AppUser(username, passwordEncoder.encode(request.password()), "USER"));
        return ResponseEntity.status(HttpStatus.CREATED).body(issueToken(username, response));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody AuthRequest request, HttpServletResponse response) {
        String username = request.username().trim();
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, request.password()));
        } catch (AuthenticationException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid username or password"));
        }
        return ResponseEntity.ok(issueToken(username, response));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, buildCookie("", Duration.ZERO).toString());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal UserDetails user) {
        return Map.of("username", user.getUsername(), "roles", user.getAuthorities());
    }

    private AuthResponse issueToken(String username, HttpServletResponse response) {
        String token = jwtService.generateToken(username);
        response.addHeader(HttpHeaders.SET_COOKIE,
                buildCookie(token, Duration.ofMillis(jwtService.getExpirationMs())).toString());
        return new AuthResponse(token, "Bearer", jwtService.getExpirationMs(), username);
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        return ResponseCookie.from(JwtAuthenticationFilter.AUTH_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
