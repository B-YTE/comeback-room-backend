package com.comebackroom.domain.tag.service;

import com.comebackroom.domain.tag.dto.NormalizedTag;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class TagNormalizer {

    private String normalize(String raw) {
        return raw.replace(" ", "").toUpperCase(Locale.ROOT);
    }

    public List<NormalizedTag> normalizeDistinct(List<String> raws) {
        if (raws == null) {
            return List.of();
        }

        Map<String, String> normalizedMap = new LinkedHashMap<>();
        for (String raw : raws) {
            String key = normalize(raw);
            normalizedMap.putIfAbsent(key, raw);
        }
        return normalizedMap.entrySet().stream()
                .map(entry -> {
                    String displayName =
                            entry.getValue().strip().replaceAll(" +", " ");
                    return new NormalizedTag(entry.getKey(), displayName);
                }).toList();
    }
}
