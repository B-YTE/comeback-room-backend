package com.comebackroom.domain.member.storage;

import com.comebackroom.domain.member.config.ProfileImageProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
class S3ProfileImageStorage implements ProfileImageStorage {

    private final S3Client s3Client;
    private final S3Presigner presigner;
    private final ProfileImageProperties properties;

    @Override
    public String presignUpload(String key, String contentType, Duration expiration) {
        String bucket = requiredBucket();
        return presigner.presignPutObject(presign -> presign
                .signatureDuration(expiration)
                .putObjectRequest(put -> put.bucket(bucket).key(key).contentType(contentType)))
                .url().toExternalForm();
    }

    @Override
    public Optional<byte[]> readUpload(String key, int maxBytes) {
        String bucket = requiredBucket();
        try (var response = s3Client.getObject(get -> get.bucket(bucket).key(key))) {
            Long contentLength = response.response().contentLength();
            if (contentLength != null && contentLength > maxBytes) {
                response.abort();
                return Optional.empty();
            }
            byte[] image = response.readNBytes(maxBytes + 1);
            if (image.length > maxBytes) {
                response.abort();
                return Optional.empty();
            }
            return Optional.of(image);
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return Optional.empty();
            }
            if (exception.statusCode() == 403) {
                // ListBucket 권한 없이 존재하지 않는 키를 요청한 경우에도 S3는 403을 반환한다.
                log.warn("프로필 이미지 업로드 객체 접근 거절 upstreamRequestId={}", exception.requestId());
                return Optional.empty();
            }
            throw exception;
        } catch (IOException exception) {
            throw new UncheckedIOException("프로필 이미지 업로드 객체 읽기 실패", exception);
        }
    }

    @Override
    public void publish(String key, String contentType, byte[] image) {
        String bucket = requiredBucket();
        s3Client.putObject(put -> put.bucket(bucket).key(key).contentType(contentType),
                RequestBody.fromBytes(image));
    }

    @Override
    public void delete(String key) {
        String bucket = requiredBucket();
        s3Client.deleteObject(delete -> delete.bucket(bucket).key(key));
    }

    private String requiredBucket() {
        if (!StringUtils.hasText(properties.bucket())) {
            throw new IllegalStateException("프로필 이미지 S3 버킷이 설정되지 않았습니다.");
        }
        return properties.bucket();
    }
}
