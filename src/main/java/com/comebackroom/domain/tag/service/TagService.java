package com.comebackroom.domain.tag.service;

import com.comebackroom.domain.tag.dto.NormalizedTag;
import com.comebackroom.domain.tag.dto.TagWithDisplayName;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TagService {

    private final Clock clock;

    private final TagNormalizer tagNormalizer;
    private final TagRepository tagRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public List<TagWithDisplayName> getOrCreateAll(List<String> rawTags){
        List<NormalizedTag> normalizedTags = tagNormalizer.normalizeDistinct(rawTags);
        if (normalizedTags.isEmpty()) {
            return List.of();
        }

        // 데드락 방지 위해 정렬
        List<String> sortedNames = normalizedTags.stream().map(NormalizedTag::name).sorted().toList();

        LocalDateTime now = LocalDateTime.now(clock);
        for(String name : sortedNames) {
            tagRepository.insertIfAbsent(name, now);
        }

        Map<String, Tag> tagsByName = tagRepository.findAllByNameIn(sortedNames).stream()
                .collect(Collectors.toMap(Tag::getName, Function.identity()));

        return normalizedTags.stream()
                .map(normalizedTag -> new TagWithDisplayName(
                        tagsByName.get(normalizedTag.name()), normalizedTag.displayName())
                )
                .toList();
    }
}
