package com.comebackroom.domain.member.storage;

import java.time.Duration;
import java.util.Optional;

public interface ProfileImageStorage {

    String presignUpload(String key, String contentType, Duration expiration);

    Optional<byte[]> readUpload(String key, int maxBytes);

    void publish(String key, String contentType, byte[] image);

    void delete(String key);
}
