package com.comebackroom.domain.tag.service;

import com.comebackroom.domain.tag.dto.NormalizedTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class TagNormalizerTest {

    private final TagNormalizer tagNormalizer = new TagNormalizer();

    @Test
    @DisplayName("공백과 대소문자만 다른 태그는 하나로 합친다")
    void mergeSameTags() {
        // given
        List<String> raws = List.of("뉴진스 컴백", "뉴진스컴백", "ive", "IVE");

        // when
        List<NormalizedTag> result = tagNormalizer.normalizeDistinct(raws);

        // then
        assertThat(result)
                .extracting(NormalizedTag::name)
                .containsExactly("뉴진스컴백", "IVE");
    }

    @Test
    @DisplayName("합쳐지는 태그는 먼저 입력한 모양을 남긴다")
    void keepFirstDisplayName() {
        // given
        List<String> raws = List.of("iVe", "IVE", "ive");

        // when
        List<NormalizedTag> result = tagNormalizer.normalizeDistinct(raws);

        // then
        assertThat(result).containsExactly(new NormalizedTag("IVE", "iVe"));
    }

    @Test
    @DisplayName("표시 이름은 앞뒤 공백을 없애고 연속 공백을 한 칸으로 만든다")
    void cleanDisplayName() {
        // given
        List<String> raws = List.of("  뉴진스   컴백 ");

        // when
        List<NormalizedTag> result = tagNormalizer.normalizeDistinct(raws);

        // then
        assertThat(result).containsExactly(new NormalizedTag("뉴진스컴백", "뉴진스 컴백"));
    }

    @Test
    @DisplayName("입력한 순서를 유지한다")
    void keepInputOrder() {
        // given
        List<String> raws = List.of("컴백", "IVE", "레이");

        // when
        List<NormalizedTag> result = tagNormalizer.normalizeDistinct(raws);

        // then
        assertThat(result)
                .extracting(NormalizedTag::name)
                .containsExactly("컴백", "IVE", "레이");
    }

    @Test
    @DisplayName("태그가 null이면 빈 목록을 반환한다")
    void returnEmptyListWhenNull() {
        // when
        List<NormalizedTag> result = tagNormalizer.normalizeDistinct(null);

        // then
        assertThat(result).isEmpty();
    }
}