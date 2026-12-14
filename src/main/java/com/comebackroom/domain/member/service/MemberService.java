package com.comebackroom.domain.member.service;

import com.comebackroom.domain.auth.repository.EmailVerificationRepository;
import com.comebackroom.domain.auth.repository.GoogleSignupTokenRepository;
import com.comebackroom.domain.auth.repository.RefreshTokenRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.event.MemberWithdrawnEvent;
import com.comebackroom.domain.member.exception.MemberErrorCode;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final ProfileRepository profileRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final GoogleSignupTokenRepository googleSignupTokenRepository;
    private final ProfileImageService profileImageService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Transactional
    public void withdrawMember(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .filter(candidate -> candidate.getWithdrawnAt() == null)
                .orElseThrow(() -> new BusinessException(MemberErrorCode.UNAUTHORIZED));

        // 비밀번호 재설정과 동일하게 인증 기록을 먼저, 회원 행을 나중에 잠근다.
        emailVerificationRepository.deleteAllForEmail(member.getEmail());
        googleSignupTokenRepository.deleteAllForEmail(member.getEmail());

        Member lockedMember = memberRepository.findWithLockByIdAndWithdrawnAtIsNull(memberId)
                .orElseThrow(() -> new BusinessException(MemberErrorCode.UNAUTHORIZED));
        refreshTokenRepository.deleteAllByMemberId(memberId);
        profileRepository.findWithLockByMemberId(memberId).ifPresent(profileImageService::anonymizeProfile);
        lockedMember.withdraw(clock.instant());
        eventPublisher.publishEvent(new MemberWithdrawnEvent(memberId));
        log.info("회원 탈퇴 처리 memberId={}", memberId);
    }
}
