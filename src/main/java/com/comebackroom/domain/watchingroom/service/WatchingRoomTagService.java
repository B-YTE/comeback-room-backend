package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.tag.dto.TagWithDisplayName;
import com.comebackroom.domain.tag.service.TagService;
import com.comebackroom.domain.watchingroom.dto.query.RoomTagDisplayName;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WatchingRoomTagService {

    private final TagService tagService;
    private final WatchingRoomTagRepository watchingRoomTagRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> attach(WatchingRoom room, List<String> rawTags) {
        List<TagWithDisplayName> tagWithDisplayNames = tagService.getOrCreateAll(rawTags);
        watchingRoomTagRepository.saveAll(
                tagWithDisplayNames.stream()
                .map(tagWithDisplayName ->
                        WatchingRoomTag.builder()
                                .room(room)
                                .tag(tagWithDisplayName.tag())
                                .displayName(tagWithDisplayName.displayName())
                                .build()
                )
                .toList()
        );
        return tagWithDisplayNames.stream().map(TagWithDisplayName::displayName).toList();
    }

    public List<String> getDisplayNames(Long roomId) {
        return watchingRoomTagRepository.findAllByRoomIdOrderByIdAsc(roomId)
                .stream().map(WatchingRoomTag::getDisplayName).toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void detachAll(Long roomId) {
        watchingRoomTagRepository.deleteAllByRoomId(roomId);
    }

    public Map<Long, List<String>> getDisplayNamesByRoomIds(List<Long> roomIds) {
        if (roomIds.isEmpty()) {
            return Map.of();
        }
        return watchingRoomTagRepository.findDisplayNamesByRoomIds(roomIds).stream()
                .collect(Collectors.groupingBy(
                        RoomTagDisplayName::roomId,
                        Collectors.mapping(RoomTagDisplayName::displayName, Collectors.toList())
                ));
    }

}
