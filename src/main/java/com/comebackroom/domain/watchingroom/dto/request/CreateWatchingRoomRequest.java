package com.comebackroom.domain.watchingroom.dto.request;

import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.List;

public record CreateWatchingRoomRequest(
        @NotBlank @Size(max = 50)
        String title,
        @NotBlank @Size(max = 500)
        String videoUrl,
        @NotNull
        Boolean isPublic,
        @Pattern(regexp = "[0-9]{4,10}") // 숫자 4-10자리
        String privateCode,
        @NotNull @Min(1) @Max(500)
        Integer maxParticipants,
        @NotNull
        LocalDateTime startAt,
        @Size(max = 10)
        List<@NotBlank @Size(max = 20) @Pattern(regexp = "[ㄱ-ㅎㅏ-ㅣ가-힣a-zA-Z0-9 ]+") String> tags
) {
    @AssertTrue
    public boolean isPrivateCodeConsistent() {
        // 비공개방인 경우 privateCode 필수
        if (isPublic == null) {
            return true;
        }
        return isPublic ? privateCode == null : privateCode != null;
    }

 }
