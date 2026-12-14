package com.comebackroom.domain.member.service;

import com.comebackroom.domain.member.config.ProfileImageProperties;
import com.comebackroom.domain.member.dto.response.CreateProfileImageUploadResponse;
import com.comebackroom.domain.member.dto.response.UpdateProfileImageResponse;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.exception.ProfileErrorCode;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.member.storage.ProfileImageStorage;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileImageService {

    private static final Duration UPLOAD_EXPIRATION = Duration.ofMinutes(5);
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final String UPLOAD_PREFIX = "profile-uploads/";
    private static final String PUBLISHED_PREFIX = "profiles/";
    private static final Pattern IMAGE_FILE = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}\\.(jpg|png|webp)");

    private final ProfileRepository profileRepository;
    private final ProfileImageStorage storage;
    private final ProfileImageProperties properties;

    public CreateProfileImageUploadResponse createUpload(Long memberId, String contentType) {
        ProfileImageFormat format = ProfileImageFormat.fromMediaType(contentType)
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.INVALID_IMAGE_TYPE));
        String key = newKey(UPLOAD_PREFIX, memberId, format);
        return new CreateProfileImageUploadResponse(
                storage.presignUpload(key, format.mediaType(), UPLOAD_EXPIRATION), key, UPLOAD_EXPIRATION.toSeconds());
    }

    @Transactional
    public UpdateProfileImageResponse updateProfileImage(Long memberId, String objectKey) {
        String uploadPrefix = UPLOAD_PREFIX + memberId + "/";
        ProfileImageFormat format = getUploadFormat(uploadPrefix, objectKey);
        byte[] image = storage.readUpload(objectKey, MAX_IMAGE_BYTES)
                .filter(bytes -> bytes.length <= MAX_IMAGE_BYTES && format.matchesImage(bytes))
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.INVALID_PROFILE_IMAGE));

        String key = newKey(PUBLISHED_PREFIX, memberId, format);
        String baseUrl = displayBaseUrl();
        String imageUrl = baseUrl + key;
        Profile profile = profileRepository.findWithLockByMemberId(memberId)
                .filter(candidate -> !candidate.isAnonymized())
                .orElseThrow(() -> new BusinessException(ProfileErrorCode.PROFILE_NOT_FOUND));
        String previousKey = managedKey(baseUrl, memberId, profile.getProfileImageUrl());

        registerCleanup(key, previousKey);
        storage.publish(key, format.mediaType(), image);
        profile.updateProfileImage(imageUrl);
        return new UpdateProfileImageResponse(imageUrl);
    }

    public void anonymizeProfile(Profile profile) {
        String imageUrl = profile.getProfileImageUrl();
        String key = null;
        if (imageUrl != null && StringUtils.hasText(properties.baseUrl())) {
            key = managedKey(displayBaseUrl(), profile.getMember().getId(), imageUrl);
        }
        profile.anonymize(key);
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void deleteWithdrawnProfileImages() {
        for (Profile profile : profileRepository.findAllByPendingImageDeletionKeyIsNotNull()) {
            String key = profile.getPendingImageDeletionKey();
            if (deleteImage(key)) {
                profileRepository.clearPendingImageDeletionKey(profile.getId(), key);
            }
        }
    }

    private static ProfileImageFormat getUploadFormat(String prefix, String key) {
        if (key.startsWith(prefix)) {
            var match = IMAGE_FILE.matcher(key.substring(prefix.length()));
            if (match.matches()) {
                return ProfileImageFormat.fromExtension(match.group(1)).orElseThrow();
            }
        }
        throw new BusinessException(ProfileErrorCode.INVALID_PROFILE_IMAGE);
    }

    private static String newKey(String prefix, Long memberId, ProfileImageFormat format) {
        return prefix + memberId + "/" + UUID.randomUUID() + "." + format.extension();
    }

    private String displayBaseUrl() {
        URI url = URI.create(properties.baseUrl());
        if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null
                || url.getUserInfo() != null || url.getQuery() != null || url.getFragment() != null
                || url.toASCIIString().length() > 400) {
            throw new IllegalStateException("프로필 이미지 표시 주소를 HTTPS URL로 설정해야 합니다.");
        }
        String value = url.toASCIIString();
        return value.endsWith("/") ? value : value + "/";
    }

    private static String managedKey(String baseUrl, Long memberId, String url) {
        String prefix = baseUrl + PUBLISHED_PREFIX + memberId + "/";
        if (url != null && url.startsWith(prefix) && IMAGE_FILE.matcher(url.substring(prefix.length())).matches()) {
            return url.substring(baseUrl.length());
        }
        return null;
    }

    private void registerCleanup(String newKey, String previousKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED && previousKey != null) {
                    deleteImage(previousKey);
                } else if (status == STATUS_ROLLED_BACK) {
                    deleteImage(newKey);
                }
            }
        });
    }

    private boolean deleteImage(String key) {
        try {
            storage.delete(key);
            return true;
        } catch (RuntimeException exception) {
            log.warn("프로필 이미지 정리 실패 key={}", key, exception);
            return false;
        }
    }
}
