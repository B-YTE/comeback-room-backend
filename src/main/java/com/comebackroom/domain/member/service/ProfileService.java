package com.comebackroom.domain.member.service;

import com.comebackroom.domain.member.dto.response.GetMyProfileResponse;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.exception.ProfileErrorCode;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final ProfileRepository profileRepository;

    @Transactional(readOnly = true)
    public GetMyProfileResponse getMyProfile(Long memberId) {
        Profile profile = profileRepository.findByMemberId(memberId)
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.PROFILE_NOT_FOUND));
        return new GetMyProfileResponse(profile.getNickname(), profile.getProfileImageUrl());
    }
}
