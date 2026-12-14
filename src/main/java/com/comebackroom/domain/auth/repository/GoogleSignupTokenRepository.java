package com.comebackroom.domain.auth.repository;

import com.comebackroom.domain.auth.entity.GoogleSignupToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface GoogleSignupTokenRepository extends JpaRepository<GoogleSignupToken, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<GoogleSignupToken> findWithLockByTokenHash(String tokenHash);

    @Modifying
    @Query("delete from GoogleSignupToken token where token.expiresAt <= :now")
    void deleteExpired(@Param("now") Instant now);

    @Modifying
    @Query("delete from GoogleSignupToken token where token.email = lower(trim(:email))")
    void deleteAllForEmail(@Param("email") String email);
}
