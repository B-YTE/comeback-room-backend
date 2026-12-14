package com.comebackroom.domain.auth.service;

import com.comebackroom.domain.auth.dto.GoogleLoginResult;
import com.comebackroom.domain.auth.dto.IssuedTokenResult;
import com.comebackroom.domain.auth.dto.request.GoogleSignUpRequest;
import com.comebackroom.domain.auth.entity.GoogleSignupToken;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.auth.repository.GoogleSignupTokenRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.exception.ProfileErrorCode;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.member.validation.NicknameValidator;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.security.refresh.RefreshTokenGenerator;
import com.comebackroom.global.security.refresh.RefreshTokenHasher;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class GoogleAuthService {

    private static final Duration SIGNUP_TOKEN_EXPIRATION = Duration.ofMinutes(5);
    private static final Pattern SIGNUP_TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Set<String> MEMBER_CONSTRAINTS = Set.of(
            "uk_members_email", "uk_members_provider_provider_id");

    private final MemberRepository memberRepository;
    private final ProfileRepository profileRepository;
    private final GoogleSignupTokenRepository signupTokenRepository;
    private final RefreshTokenGenerator tokenGenerator;
    private final RefreshTokenHasher tokenHasher;
    private final AuthService authService;
    private final Clock clock;

    @Transactional
    public GoogleLoginResult login(String subject, String email, boolean emailVerified) {
        if (!StringUtils.hasText(subject) || subject.length() > 255
                || !emailVerified || !StringUtils.hasText(email)) {
            throw new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED);
        }
        String normalizedEmail = EmailNormalizer.normalize(email);
        if (normalizedEmail.length() > 255) {
            throw new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED);
        }

        var optionalMember = memberRepository.findByProviderAndProviderId(Provider.GOOGLE, subject);
        if (optionalMember.isPresent()) {
            return new GoogleLoginResult(authService.issueGoogleSession(optionalMember.get().getId()), null);
        }
        if (memberRepository.findByEmailIgnoreCaseAndProvider(normalizedEmail, Provider.LOCAL).isPresent()) {
            throw new BusinessException(AuthErrorCode.DUPLICATE_MEMBER);
        }
        if (memberRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED);
        }

        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        signupTokenRepository.deleteExpired(now);
        String signupToken = tokenGenerator.generateToken();
        signupTokenRepository.save(new GoogleSignupToken(tokenHasher.hashToken(signupToken),
                subject, normalizedEmail, now.plus(SIGNUP_TOKEN_EXPIRATION)));
        return new GoogleLoginResult(null, signupToken);
    }

    @Transactional
    public IssuedTokenResult signUp(GoogleSignUpRequest request) {
        if (!NicknameValidator.isValid(request.nickname())) {
            throw new BusinessException(GlobalErrorCode.INVALID_INPUT_VALUE);
        }
        if (!SIGNUP_TOKEN_FORMAT.matcher(request.signupToken()).matches()) {
            throw new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED);
        }
        GoogleSignupToken token = signupTokenRepository
                .findWithLockByTokenHash(tokenHasher.hashToken(request.signupToken()))
                .filter(candidate -> candidate.getExpiresAt().isAfter(clock.instant()))
                .orElseThrow(() -> new BusinessException(AuthErrorCode.GOOGLE_LOGIN_FAILED));

        String nickname = request.nickname();
        if (memberRepository.existsByEmailIgnoreCase(token.getEmail()) || memberRepository
                .findByProviderAndProviderId(Provider.GOOGLE, token.getGoogleSubject()).isPresent()) {
            throw new BusinessException(AuthErrorCode.DUPLICATE_MEMBER);
        }
        if (profileRepository.existsByNickname(nickname)) {
            throw new BusinessException(ProfileErrorCode.DUPLICATE_NICKNAME);
        }

        Member member = Member.createGoogleMember(token.getEmail(), token.getGoogleSubject());
        try {
            memberRepository.save(member);
            profileRepository.saveAndFlush(Profile.builder().member(member).nickname(nickname).build());
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                if (Profile.NICKNAME_UNIQUE_CONSTRAINT.equals(name)) {
                    throw new BusinessException(ProfileErrorCode.DUPLICATE_NICKNAME);
                }
                if (name != null && MEMBER_CONSTRAINTS.contains(name)) {
                    throw new BusinessException(AuthErrorCode.DUPLICATE_MEMBER);
                }
            }
            throw exception;
        }

        signupTokenRepository.delete(token);
        return authService.issueGoogleSession(member.getId());
    }
}
