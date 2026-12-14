package com.comebackroom.domain.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "google_signup_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GoogleSignupToken {

    @Id
    @Column(name = "token_hash", length = 64)
    private String tokenHash;

    @Column(name = "google_subject", nullable = false)
    private String googleSubject;

    @Column(nullable = false)
    private String email;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public GoogleSignupToken(String tokenHash, String googleSubject, String email, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.googleSubject = googleSubject;
        this.email = email;
        this.expiresAt = expiresAt;
    }
}
