package com.comebackroom.domain.auth.service;

import com.comebackroom.domain.auth.dto.IssuedTokenResult;
import com.comebackroom.domain.auth.dto.request.LoginRequest;
import com.comebackroom.domain.auth.entity.RefreshToken;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.auth.repository.RefreshTokenRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import com.comebackroom.global.security.refresh.RefreshTokenGenerator;
import com.comebackroom.global.security.refresh.RefreshTokenHasher;
import com.comebackroom.global.security.refresh.RefreshTokenProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final ZoneId APPLICATION_ZONE_ID = ZoneId.of("Asia/Seoul");

    private final MemberRepository memberRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final RefreshTokenHasher refreshTokenHasher;
    private final RefreshTokenProperties refreshTokenProperties;
    private final Clock clock;

    @Transactional
    public IssuedTokenResult login(LoginRequest request) {
        Member member = getAuthenticatedLocalMember(request);
        IssuedTokenResult issuedTokenResult = issueTokens(member);

        log.info("자체 로그인 성공 memberId={}", member.getId());
        return issuedTokenResult;
    }

    @Transactional
    public IssuedTokenResult issueGoogleSession(Long memberId) {
        Member member = memberRepository.findWithLockByIdAndWithdrawnAtIsNull(memberId)
                .filter(candidate -> candidate.getProvider() == Provider.GOOGLE)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED));
        log.info("Google 로그인 성공 memberId={}", memberId);
        return issueTokens(member);
    }

    @Transactional
    public void logout(Long memberId, String rawRefreshToken) {
        String tokenHash = getRefreshTokenHash(rawRefreshToken, AuthErrorCode.INVALID_TOKEN);
        RefreshToken refreshToken = getValidRefreshToken(tokenHash, AuthErrorCode.INVALID_TOKEN);
        if (!refreshToken.getMember().getId().equals(memberId)) {
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }

        refreshTokenRepository.delete(refreshToken);
        log.info("로그아웃 성공 memberId={}", memberId);
    }

    @Transactional
    public IssuedTokenResult refresh(String rawRefreshToken) {
        String tokenHash = getRefreshTokenHash(rawRefreshToken, AuthErrorCode.INVALID_REFRESH_TOKEN);
        Long memberId = refreshTokenRepository.findMemberIdByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));

        // 재설정과 같은 회원 잠금을 잡은 뒤 기존 토큰의 유효성을 다시 확인한다.
        Member member = memberRepository.findWithLockByIdAndWithdrawnAtIsNull(memberId)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_REFRESH_TOKEN));
        RefreshToken refreshToken = getValidRefreshToken(tokenHash, AuthErrorCode.INVALID_REFRESH_TOKEN);

        refreshTokenRepository.delete(refreshToken);
        refreshTokenRepository.flush();

        IssuedTokenResult issuedTokenResult = issueTokens(member);
        log.info("토큰 재발급 성공 memberId={}", member.getId());
        return issuedTokenResult;
    }

    private Member getAuthenticatedLocalMember(LoginRequest request) {
        if (request == null
                || !StringUtils.hasText(request.loginId())
                || !StringUtils.hasText(request.password())) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        Member member = memberRepository.findWithLockByLoginId(request.loginId())
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_CREDENTIALS));

        if (member.getProvider() != Provider.LOCAL
                || !StringUtils.hasText(member.getPassword())
                || !passwordEncoder.matches(request.password(), member.getPassword())) {
            throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        return member;
    }

    private String getRefreshTokenHash(String rawRefreshToken, AuthErrorCode errorCode) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new BusinessException(errorCode);
        }
        return refreshTokenHasher.hashToken(rawRefreshToken);
    }

    private RefreshToken getValidRefreshToken(String refreshTokenHash, AuthErrorCode errorCode) {
        RefreshToken refreshToken = refreshTokenRepository
                .findWithLockByTokenHash(refreshTokenHash)
                .orElseThrow(() -> new BusinessException(errorCode));

        if (!refreshToken.getExpiresAt().isAfter(currentDateTime())) {
            throw new BusinessException(errorCode);
        }

        return refreshToken;
    }

    private IssuedTokenResult issueTokens(Member member) {
        String accessToken = jwtTokenProvider.createAccessToken(member.getId());
        String refreshToken = refreshTokenGenerator.generateToken();
        String refreshTokenHash = refreshTokenHasher.hashToken(refreshToken);
        LocalDateTime expiresAt = currentDateTime().plus(refreshTokenProperties.expiration());

        refreshTokenRepository.save(RefreshToken.issueFor(
                member,
                refreshTokenHash,
                expiresAt
        ));

        return new IssuedTokenResult(accessToken, refreshToken);
    }

    private LocalDateTime currentDateTime() {
        return LocalDateTime.ofInstant(clock.instant(), APPLICATION_ZONE_ID);
    }
}
