package com.comebackroom.domain.auth.service;

import com.comebackroom.domain.auth.dto.request.FindLoginIdRequest;
import com.comebackroom.domain.auth.dto.response.FindLoginIdResponse;
import com.comebackroom.domain.auth.enums.EmailVerificationPurpose;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.enums.Provider;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindLoginIdService {

    private final EmailVerificationService emailVerificationService;
    private final MemberRepository memberRepository;

    @Transactional
    public FindLoginIdResponse findLoginId(FindLoginIdRequest request) {
        String email = EmailNormalizer.normalize(request.email());
        emailVerificationService.consumeToken(email, EmailVerificationPurpose.FIND_ID, request.verificationToken());

        String loginId = memberRepository.findByEmailIgnoreCaseAndProvider(email, Provider.LOCAL)
                .map(Member::getLoginId)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));
        return new FindLoginIdResponse(loginId);
    }
}
