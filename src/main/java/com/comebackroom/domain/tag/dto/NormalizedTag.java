package com.comebackroom.domain.tag.dto;

public record NormalizedTag(
        String name, // 정규화된 태그명
        String displayName // 사용자가 입력한 원래의 태그명
) {
}
