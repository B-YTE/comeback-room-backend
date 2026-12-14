package com.comebackroom.domain.chat.repository;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.dto.query.ChatRow;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.config.JpaConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@Import({TestcontainersConfiguration.class, JpaConfig.class})
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DisplayName("채팅 목록 조회 쿼리")
class ChatListQueryTest {

    @Autowired private ChatRepository chatRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private EntityManager entityManager;

    private Member lion;
    private Member rabbit;
    private WatchingRoom room;

    @BeforeEach
    void setUp() {
        lion = saveMemberWithProfile("lion123", "사자", "https://cdn.example.com/lion.png");
        rabbit = saveMemberWithProfile("rabbit123", "토끼", null);
        room = watchingRoomRepository.save(createRoom(lion));
    }

    @Test
    @DisplayName("커서보다 id가 큰 채팅만 id 오름차순으로 조회한다")
    void findPageAfter_returnsChatsAfterCursorInOrder() {
        // given
        Chat first = saveChat(room, lion, "곧 시작한다");
        Chat second = saveChat(room, rabbit, "두근두근");
        Chat third = saveChat(room, lion, "와 무대 미쳤다");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfter(
                room.getId(), first.getId(), PageRequest.of(0, 10));

        // then
        assertThat(rows).extracting(ChatRow::chatId)
                .containsExactly(second.getId(), third.getId());
    }

    @Test
    @DisplayName("보낸 사람의 닉네임과 프로필 이미지를 함께 조회한다")
    void findPageAfter_includesSenderProfile() {
        // given
        saveChat(room, lion, "곧 시작한다");
        saveChat(room, rabbit, "두근두근");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfter(
                room.getId(), 0L, PageRequest.of(0, 10));

        // then
        assertThat(rows)
                .extracting(ChatRow::senderId, ChatRow::senderNickname, ChatRow::senderProfileImageUrl)
                .containsExactly(
                        tuple(lion.getId(), "사자", "https://cdn.example.com/lion.png"),
                        tuple(rabbit.getId(), "토끼", null));
    }

    @Test
    @DisplayName("프로필이 없는 회원의 채팅도 빠지지 않고 닉네임만 null로 조회된다")
    void findPageAfter_keepsChatWhenProfileMissing() {
        // given
        Member noProfile = memberRepository.save(
                Member.createLocalMember("ghost123", "{bcrypt}encoded-password", "ghost@example.com"));
        Chat chat = saveChat(room, noProfile, "프로필이 없어요");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfter(
                room.getId(), 0L, PageRequest.of(0, 10));

        // then
        assertThat(rows)
                .extracting(ChatRow::chatId, ChatRow::senderId, ChatRow::senderNickname)
                .containsExactly(tuple(chat.getId(), noProfile.getId(), null));
    }

    @Test
    @DisplayName("다른 시청방의 채팅은 조회되지 않는다")
    void findPageAfter_excludesChatsOfOtherRoom() {
        // given
        WatchingRoom otherRoom = watchingRoomRepository.save(createRoom(lion));
        Chat mine1 = saveChat(room, lion, "여기는 내 방");
        saveChat(otherRoom, rabbit, "여기는 다른 방");
        Chat mine2 = saveChat(room, rabbit, "또 내 방");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfter(
                room.getId(), 0L, PageRequest.of(0, 10));

        // then
        assertThat(rows).extracting(ChatRow::chatId)
                .containsExactly(mine1.getId(), mine2.getId());
    }

    @Test
    @DisplayName("Pageable 크기만큼만 조회한다")
    void findPageAfter_limitsRowsByPageSize() {
        // given
        Chat first = saveChat(room, lion, "하나");
        Chat second = saveChat(room, rabbit, "둘");
        saveChat(room, lion, "셋");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfter(
                room.getId(), 0L, PageRequest.of(0, 2));

        // then
        assertThat(rows).extracting(ChatRow::chatId)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    @DisplayName("직전 페이지의 마지막 chatId를 커서로 넘기면 빠지거나 겹치는 채팅 없이 이어진다")
    void consecutivePages_haveNoGapOrDuplicate() {
        // given
        Chat c1 = saveChat(room, lion, "하나");
        Chat c2 = saveChat(room, rabbit, "둘");
        Chat c3 = saveChat(room, lion, "셋");
        entityManager.flush();
        entityManager.clear();

        // when
        List<ChatRow> page1 = chatRepository.findPageAfter(
                room.getId(), 0L, PageRequest.of(0, 2));

        // 두 페이지 사이에 새 채팅이 저장된다 (라이브 중)
        Chat c4 = saveChat(room, rabbit, "넷");
        entityManager.flush();
        entityManager.clear();

        // 첫 페이지의 마지막 chatId를 커서로
        long cursor = page1.get(page1.size() - 1).chatId();
        List<ChatRow> page2 = chatRepository.findPageAfter(
                room.getId(), cursor, PageRequest.of(0, 2));

        // then
        List<Long> merged = Stream.concat(page1.stream(), page2.stream())
                .map(ChatRow::chatId)
                .toList();
        assertThat(merged).containsExactly(c1.getId(), c2.getId(), c3.getId(), c4.getId());
    }

    @Test
    @DisplayName("시작 시각 이전에 저장된 대기 채팅은 빼고, 시작 시각 이후(정각 포함) 채팅만 id 오름차순으로 조회한다")
    void findPageAfterSince_excludesChatsBeforeStart() {
        // given: 방 시작 20:00
        LocalDateTime start = room.getStartAt();
        Chat waiting1 = saveChatAt(room, lion, "곧 시작한다", start.minusMinutes(10));
        Chat waiting2 = saveChatAt(room, rabbit, "두근두근", start.minusSeconds(1));
        Chat atStart = saveChatAt(room, lion, "시작!", start);
        Chat live = saveChatAt(room, rabbit, "와 무대 미쳤다", start.plusMinutes(1));
        entityManager.clear();

        // when
        List<ChatRow> rows = chatRepository.findPageAfterSince(
                room.getId(), 0L, start, PageRequest.of(0, 10));

        // then
        assertThat(rows).extracting(ChatRow::chatId)
                .containsExactly(atStart.getId(), live.getId())
                .doesNotContain(waiting1.getId(), waiting2.getId());
    }

    @Test
    @DisplayName("대기 채팅이 앞에 있어도 직전 페이지의 마지막 chatId로 이어 조회하면 라이브 채팅이 빠지거나 겹치지 않는다")
    void findPageAfterSince_continuesWithCursor() {
        // given: 대기 채팅 2개 뒤에 라이브 채팅 3개
        LocalDateTime start = room.getStartAt();
        saveChatAt(room, lion, "대기 1", start.minusMinutes(5));
        saveChatAt(room, rabbit, "대기 2", start.minusMinutes(1));
        Chat live1 = saveChatAt(room, lion, "라이브 1", start.plusSeconds(10));
        Chat live2 = saveChatAt(room, rabbit, "라이브 2", start.plusSeconds(20));
        Chat live3 = saveChatAt(room, lion, "라이브 3", start.plusSeconds(30));
        entityManager.clear();

        // when: 한 페이지 2개씩
        List<ChatRow> firstPage = chatRepository.findPageAfterSince(
                room.getId(), 0L, start, PageRequest.of(0, 2));
        Long cursor = firstPage.getLast().chatId();
        List<ChatRow> secondPage = chatRepository.findPageAfterSince(
                room.getId(), cursor, start, PageRequest.of(0, 2));

        // then
        assertThat(firstPage).extracting(ChatRow::chatId)
                .containsExactly(live1.getId(), live2.getId());
        assertThat(secondPage).extracting(ChatRow::chatId)
                .containsExactly(live3.getId());
    }

    @Test
    @DisplayName("리포트 채팅 수는 이 방에서 시작 시각 이후(정각 포함)에 저장된 채팅만 센다")
    void countByRoomIdAndCreatedAtGreaterThanEqual_countsOnlyChatsSinceStart() {
        // given
        LocalDateTime start = room.getStartAt();
        saveChatAt(room, lion, "대기", start.minusSeconds(1));
        saveChatAt(room, rabbit, "정각", start);
        saveChatAt(room, lion, "라이브", start.plusMinutes(1));

        WatchingRoom otherRoom = watchingRoomRepository.save(createRoom(lion));
        saveChatAt(otherRoom, rabbit, "다른 방 라이브", start.plusMinutes(1));
        entityManager.clear();

        // when
        long count = chatRepository.countByRoomIdAndCreatedAtGreaterThanEqual(room.getId(), start);

        // then
        assertThat(count).isEqualTo(2);
    }

    private Member saveMemberWithProfile(String loginId, String nickname, String profileImageUrl) {
        Member member = memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
        profileRepository.save(Profile.builder()
                .member(member)
                .nickname(nickname)
                .profileImageUrl(profileImageUrl)
                .build());
        return member;
    }

    private Chat saveChat(WatchingRoom room, Member sender, String content) {
        return chatRepository.save(Chat.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(sender)
                .content(content)
                .videoPositionSeconds(0)
                .build());
    }

    private WatchingRoom createRoom(Member host) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .privateCode(null)
                .startAt(LocalDateTime.of(2026, 11, 20, 20, 0))
                .build();
    }

    // created_at은 JPA Auditing이 저장 시각으로 채우고 updatable = false라서 대기/라이브 구분이 필요한 테스트는 저장 후 네이티브 UPDATE로 시각을 정한다
    private Chat saveChatAt(WatchingRoom room, Member sender, String content, LocalDateTime createdAt) {
        Chat chat = saveChat(room, sender, content);
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE chats SET created_at = :createdAt WHERE id = :id")
                .setParameter("createdAt", createdAt)
                .setParameter("id", chat.getId())
                .executeUpdate();
        return chat;
    }
}
