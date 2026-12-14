package com.comebackroom.domain.auth.service;

import com.comebackroom.domain.auth.dto.request.ResetPasswordRequest;
import com.comebackroom.domain.auth.entity.EmailVerification;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.auth.repository.RefreshTokenRepository;
import com.comebackroom.domain.auth.validation.PasswordValidator;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private final EmailVerificationService emailVerificationService;
    private final MemberRepository memberRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (!PasswordValidator.isValid(request.newPassword(), request.newPasswordConfirm())) {
            throw new BusinessException(AuthErrorCode.INVALID_PASSWORD_RESET_REQUEST);
        }

        EmailVerification verification = emailVerificationService.consumePasswordResetToken(request.verificationToken());
        Member member = memberRepository.findWithLockByIdAndWithdrawnAtIsNull(verification.getPasswordResetMemberId())
                .filter(candidate -> candidate.getProvider() == Provider.LOCAL)
                .filter(candidate -> verification.getEmail().equals(EmailNormalizer.normalize(candidate.getEmail())))
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVALID_PASSWORD_RESET_REQUEST));

        member.changePassword(passwordEncoder.encode(request.newPassword()));
        refreshTokenRepository.deleteAllByMemberId(member.getId());
        log.info("비밀번호 재설정 성공 memberId={}", member.getId());
    }
}
