package com.comebackroom.domain.chat;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.SQL=debug"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("채팅 목록 조회 통합 테스트")
public class ChatListIntegrationTest {

    private static final String GET_CHATS_URL = "/api/v1/watching-rooms/{roomId}/chats";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ProfileRepository profileRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private ChatRepository chatRepository;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Clock clock;

    private Member host;
    private Member viewer;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = saveMemberWithProfile("host123", "사자");
        viewer = saveMemberWithProfile("viewer123", "토끼");
    }

    @AfterEach
    void tearDown() {
        // FK 반대 순서로 지운다: 채팅 → 참여 기록 → 시청방 → 프로필 → 회원
        chatRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        profileRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("참가한 회원은 첫 페이지를 실시간 채팅과 같은 모양으로 size개 받고, 다음 커서도 받는다")
    void getChats_firstPage() throws Exception {
        // given: 진행 중인 공개방, viewer는 참가함
        WatchingRoom room = saveRoom(now.minusMinutes(1), true);
        join(room, viewer);
        Chat first = saveChat(room, host, "곧 시작한다", 0);
        Chat second = saveChat(room, viewer, "와 무대 미쳤다", 138);
        saveChat(room, host, "다음 파트 진짜 좋아요", 141);

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("CHAT_LIST_RETRIEVED"))
                .andExpect(jsonPath("$.data.messages.length()").value(2))
                .andExpect(jsonPath("$.data.messages[0].chatId").value(first.getId()))
                .andExpect(jsonPath("$.data.messages[0].sender.nickname").value("사자"))
                .andExpect(jsonPath("$.data.messages[0].sender.isHost").value(true))
                .andExpect(jsonPath("$.data.messages[1].chatId").value(second.getId()))
                .andExpect(jsonPath("$.data.messages[1].sender.memberId").value(viewer.getId()))
                .andExpect(jsonPath("$.data.messages[1].sender.profileImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.messages[1].sender.isHost").value(false))
                .andExpect(jsonPath("$.data.messages[1].content").value("와 무대 미쳤다"))
                .andExpect(jsonPath("$.data.messages[1].videoPositionSecond").value(138))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.nextCursor").value(second.getId()));
    }

    @Test
    @DisplayName("nextCursor를 cursor로 넘기면 남은 채팅만 받고 hasNext는 false, nextCursor는 null이다")
    void getChats_nextPage() throws Exception {
        // given
        WatchingRoom room = saveRoom(now.minusMinutes(1), true);
        join(room, viewer);
        saveChat(room, host, "하나", 0);
        Chat second = saveChat(room, viewer, "둘", 0);
        Chat third = saveChat(room, host, "셋", 0);

        // when & then: 첫 페이지의 nextCursor(second)를 넘긴다
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .param("cursor", String.valueOf(second.getId()))
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(1))
                .andExpect(jsonPath("$.data.messages[0].chatId").value(third.getId()))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value(nullValue()));
    }

    @Test
    @DisplayName("size를 생략하면 30개씩 조회한다")
    void getChats_defaultSize() throws Exception {
        // given: 채팅 31개
        WatchingRoom room = saveRoom(now.minusMinutes(1), true);
        join(room, viewer);
        for (int i = 1; i <= 31; i++) {
            saveChat(room, viewer, "채팅 " + i, 0);
        }

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(30))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    @DisplayName("보낸 사람이 여러 명이어도 방장의 채팅 목록 요청은 SQL 3개로 처리한다")
    void getChats_hostExecutesThreeQueries() throws Exception {
        // given: 비공개방에서 서로 다른 3명이 채팅
        WatchingRoom room = saveRoom(now.minusMinutes(1), false);
        Member bear = saveMemberWithProfile("bear123", "곰");
        saveChat(room, host, "하나", 0);
        saveChat(room, viewer, "둘", 1);
        saveChat(room, bear, "셋", 2);
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // when
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(host)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(3))
                .andExpect(jsonPath("$.data.messages[2].sender.nickname").value("곰"));

        // then: 인증 회원 상태 확인 1 + 방 조회 1 + 채팅 조회 1
        // (방장이라 참여 확인 생략, 방장 id는 프록시에서 꺼냄, 프로필은 조인으로 함께 조회)
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("진행 중인 방에 참가하지 않은 회원은 403 WATCHING_ROOM_NOT_JOINED를 받는다")
    void getChats_liveRoomNotJoined() throws Exception {
        // given: 공개방이어도 진행 중이면 참가해야 한다
        WatchingRoom room = saveRoom(now.minusMinutes(1), true);

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_JOINED"));
    }

    @Test
    @DisplayName("종료된 공개방은 참가 기록이 없어도 조회한다")
    void getChats_endedPublicRoom() throws Exception {
        // given
        WatchingRoom room = saveRoom(now.minusHours(1), true);
        Chat chat = saveChat(room, host, "다시보기용 채팅", 30);

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages[0].chatId").value(chat.getId()));
    }

    @Test
    @DisplayName("종료된 비공개방에 참여하지 않았던 회원은 403 NOT_WATCHING_ROOM_PARTICIPANT를 받는다")
    void getChats_endedPrivateRoomNotParticipant() throws Exception {
        // given
        WatchingRoom room = saveRoom(now.minusHours(1), false);

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_WATCHING_ROOM_PARTICIPANT"));
    }

    @Test
    @DisplayName("존재하지 않는 시청방이면 404를 반환한다")
    void getChats_roomNotFound() throws Exception {
        mockMvc.perform(get(GET_CHATS_URL, 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_FOUND"));
    }

    @ParameterizedTest(name = "{0}={1}이면 400")
    @CsvSource({"size, 0", "size, 51", "cursor, -1", "cursor, abc"})
    @DisplayName("cursor나 size가 허용 범위를 벗어나면 400 INVALID_INPUT_VALUE를 반환한다")
    void getChats_invalidParam(String name, String value) throws Exception {
        // given
        WatchingRoom room = saveRoom(now.minusMinutes(1), true);
        join(room, viewer);

        // when & then
        mockMvc.perform(get(GET_CHATS_URL, room.getId())
                        .param(name, value)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환한다")
    void getChats_withoutToken() throws Exception {
        mockMvc.perform(get(GET_CHATS_URL, 1L))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private Member saveMemberWithProfile(String loginId, String nickname) {
        Member member = memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
        profileRepository.save(Profile.builder()
                .member(member)
                .nickname(nickname)
                .build());
        return member;
    }

    // 영상 길이 240초: startAt이 1분 전이면 진행 중, 1시간 전이면 종료
    private WatchingRoom saveRoom(LocalDateTime startAt, boolean isPublic) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030")
                .startAt(startAt)
                .build());
    }

    private void join(WatchingRoom room, Member member) {
        roomParticipantRepository.save(RoomParticipant.builder()
                .room(room)
                .member(member)
                .build());
    }

    private Chat saveChat(WatchingRoom room, Member sender, String content, int videoPositionSeconds) {
        return chatRepository.save(Chat.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(sender)
                .content(content)
                .videoPositionSeconds(videoPositionSeconds)
                .build());
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }
}
