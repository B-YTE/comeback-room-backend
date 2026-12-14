package com.comebackroom.domain.member.service;

import com.comebackroom.domain.member.dto.response.GetMyProfileResponse;
import com.comebackroom.domain.member.dto.response.UpdateNicknameResponse;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.exception.ProfileErrorCode;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.member.validation.NicknameValidator;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProfileService {

    private final ProfileRepository profileRepository;

    @Transactional(readOnly = true)
    public GetMyProfileResponse getMyProfile(Long memberId) {
        Profile profile = getProfile(memberId);
        return new GetMyProfileResponse(profile.getNickname(), profile.getProfileImageUrl());
    }

    @Transactional
    public UpdateNicknameResponse updateNickname(Long memberId, String nickname) {
        if (!NicknameValidator.isValid(nickname)) {
            throw new BusinessException(GlobalErrorCode.INVALID_INPUT_VALUE);
        }

        Profile profile = profileRepository.findWithLockByMemberId(memberId)
                .filter(candidate -> !candidate.isAnonymized())
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.PROFILE_NOT_FOUND));
        profile.updateNickname(nickname);
        try {
            profileRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && Profile.NICKNAME_UNIQUE_CONSTRAINT.equals(violation.getConstraintName())) {
                throw new BusinessException(ProfileErrorCode.DUPLICATE_NICKNAME);
            }
            throw exception;
        }
        return new UpdateNicknameResponse(profile.getNickname());
    }

    private Profile getProfile(Long memberId) {
        return profileRepository.findByMemberId(memberId)
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.PROFILE_NOT_FOUND));
    }
}
