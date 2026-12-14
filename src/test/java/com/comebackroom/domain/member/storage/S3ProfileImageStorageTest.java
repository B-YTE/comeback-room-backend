package com.comebackroom.domain.member.storage;

import com.comebackroom.domain.member.config.ProfileImageProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class S3ProfileImageStorageTest {

    private static final String KEY = "profile-uploads/1/test.png";
    private static final ProfileImageProperties PROPERTIES = new ProfileImageProperties(
            "profile-image-test", "ap-northeast-2", "https://images.example.com");

    private final S3Client client = mock(S3Client.class);

    @Test
    void signsPutForFiveMinutesWithTheGivenContentType() {
        try (S3Presigner presigner = S3Presigner.builder().region(Region.AP_NORTHEAST_2)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test-key", "test-secret")))
                .build()) {
            var storage = new S3ProfileImageStorage(client, presigner, PROPERTIES);
            URI url = URI.create(storage.presignUpload(KEY, "image/png", Duration.ofMinutes(5)));

            assertThat(url.getHost()).startsWith("profile-image-test.s3");
            assertThat(url.getPath()).isEqualTo("/" + KEY);
            String query = URLDecoder.decode(url.getRawQuery(), StandardCharsets.UTF_8);
            assertThat(query).contains("X-Amz-Expires=300", "X-Amz-SignedHeaders=content-type;host");
        }
    }

    @Test
    void rejectsOversizeEvenWhenS3ReportsSmallerContentLength() {
        var storage = new S3ProfileImageStorage(client, mock(S3Presigner.class), PROPERTIES);
        var response = new ResponseInputStream<>(GetObjectResponse.builder().contentLength(2L).build(),
                new ByteArrayInputStream(new byte[4]));
        when(client.getObject(ArgumentMatchers.<Consumer<GetObjectRequest.Builder>>any())).thenReturn(response);

        assertThat(storage.readUpload(KEY, 3)).isEmpty();
    }

    @Test
    void distinguishesAnUnavailableObjectFromAnS3ServiceFailure() {
        var storage = new S3ProfileImageStorage(client, mock(S3Presigner.class), PROPERTIES);
        when(client.getObject(ArgumentMatchers.<Consumer<GetObjectRequest.Builder>>any())).thenThrow(
                S3Exception.builder().statusCode(403).build(),
                S3Exception.builder().statusCode(404).build(),
                S3Exception.builder().statusCode(503).build());

        assertThat(storage.readUpload(KEY, 3)).isEmpty();
        assertThat(storage.readUpload(KEY, 3)).isEmpty();
        assertThatThrownBy(() -> storage.readUpload(KEY, 3)).isInstanceOf(S3Exception.class);
    }
}
