package com.comebackroom.domain.tag.dto;

import com.comebackroom.domain.tag.entity.Tag;

public record TagWithDisplayName(
        Tag tag,
        String displayName
) {
}
