package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.domain.tag.service.TagNormalizer;
import com.comebackroom.domain.tag.service.TagService;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomTagRepository;
import com.comebackroom.global.config.JpaConfig;
import com.comebackroom.global.config.TimeZoneConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Import({TestcontainersConfiguration.class,
        JpaConfig.class, TimeZoneConfig.class,
        TagNormalizer.class, TagService.class, WatchingRoomTagService.class})
public class WatchingRoomTagServiceTest {

    @Autowired
    private WatchingRoomTagService watchingRoomTagService;
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private WatchingRoomTagRepository watchingRoomTagRepository;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("기존 태그는 재사용하고, 입력한 모양으로 저장해 입력 순서대로 돌려준다")
    void attachExistingAndNewTags_reusesTagAndKeepsInputShape() {
        // given
        WatchingRoom room = givenRoom("host");
        Tag existing = tagRepository.save(Tag.builder().name("뉴진스").build());

        // when
        List<String> result = watchingRoomTagService.attach(room, List.of("에스파", "뉴  진스"));

        // then
        assertThat(result).containsExactly("에스파", "뉴 진스");

        entityManager.flush(); // 남은 변경을 DB에 반영
        entityManager.clear(); // 메모리를 비워 DB에서 다시 읽음
        assertThat(tagRepository.findAll())
                .extracting(Tag::getName)
                .containsExactlyInAnyOrder("에스파", "뉴진스");
        assertThat(watchingRoomTagRepository.findAll())
                .extracting(roomTag -> roomTag.getTag().getId())
                .contains(existing.getId());
        assertThat(watchingRoomTagRepository.findAll())
                .extracting(roomTag -> roomTag.getTag().getName(), WatchingRoomTag::getDisplayName)
                .containsExactlyInAnyOrder(
                        tuple("에스파", "에스파"),
                        tuple("뉴진스", "뉴 진스"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED) // 실제 롤백 여부를 확인하기 위해 테스트 트랜잭션 off
    @DisplayName("태그를 붙인 뒤 실패하면 방과 태그가 함께 롤백된다")
    void failAfterAttach_rollsBackRoomAndTags() {
        // given
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // when & then
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            watchingRoomTagService.attach(givenRoom("host"), List.of("에스파"));
            assertThat(tagRepository.count()).isEqualTo(1);
            assertThat(watchingRoomTagRepository.count()).isEqualTo(1);
            throw new IllegalStateException("방 생성 실패");
        })).hasMessage("방 생성 실패");

        assertThat(watchingRoomRepository.count()).isZero();
        assertThat(tagRepository.count()).isZero();
    }

    @Test
    @DisplayName("여러 방의 태그 표시 이름을 방별로 저장한 순서대로 묶고, 태그가 없는 방은 포함하지 않는다")
    void roomsWithAndWithoutTags_groupsDisplayNamesByRoomInSavedOrder() {
        // given
        WatchingRoom aespaRoom = givenRoom("userA");
        WatchingRoom iveRoom = givenRoom("userB");
        WatchingRoom noTagRoom = givenRoom("userC");
        watchingRoomTagService.attach(aespaRoom, List.of("에스파", "뉴  진스"));
        watchingRoomTagService.attach(iveRoom, List.of("IVE"));

        // when
        Map<Long, List<String>> result = watchingRoomTagService.getDisplayNamesByRoomIds(
                List.of(aespaRoom.getId(), iveRoom.getId(), noTagRoom.getId()));

        // then
        assertThat(result).containsOnlyKeys(aespaRoom.getId(), iveRoom.getId());
        assertThat(result.get(aespaRoom.getId())).containsExactly("에스파", "뉴 진스");
        assertThat(result.get(iveRoom.getId())).containsExactly("IVE");
    }

    @Test
    @DisplayName("방 id가 비어 있으면 빈 맵을 돌려준다")
    void emptyRoomIds_returnsEmptyMap() {
        // when
        Map<Long, List<String>> result = watchingRoomTagService.getDisplayNamesByRoomIds(List.of());

        // then
        assertThat(result).isEmpty();
    }

    // === given ===
    private WatchingRoom givenRoom(String hostLoginId) {
        Member host = memberRepository.save(
                Member.createLocalMember(hostLoginId, "encoded-password", hostLoginId + "@example.com"));
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("title")
                .videoUrl("url")
                .videoTitle("video")
                .videoThumbnailUrl("thumbnail")
                .videoDurationSeconds(240)
                .maxParticipants(10)
                .isPublic(true)
                .startAt(LocalDateTime.of(2026, 12, 1, 20, 0))
                .build());
    }
}