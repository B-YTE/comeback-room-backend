package com.comebackroom.domain.poll;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.poll.entity.Poll;
import com.comebackroom.domain.poll.entity.PollVote;
import com.comebackroom.domain.poll.repository.PollOptionRepository;
import com.comebackroom.domain.poll.repository.PollRepository;
import com.comebackroom.domain.poll.repository.PollVoteRepository;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.presence.ConnectResult;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.http.HttpHeaders;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("투표 참여 통합 테스트")
public class PollVoteIntegrationTest {

    private static final String VOTE_POLL_URL = "/api/v1/polls/{pollId}/votes";

    @Autowired
    private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private PollRepository pollRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private RoomPresenceStore presenceStore;
    @Autowired private PollOptionRepository pollOptionRepository;
    @Autowired private PollVoteRepository pollVoteRepository;
    @Autowired private Clock clock;

    private Member host;
    private Member voter;
    private Member outsider;
    private WatchingRoom room;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = memberRepository.save(
                Member.createLocalMember("host1223", "{bcrypt}encoded-password", "host@example.com"));
        voter = memberRepository.save(
                Member.createLocalMember("voter123", "{bcrypt}encoded-password", "voter@example.com"));
        outsider = memberRepository.save(
                Member.createLocalMember("outsider1", "{bcrypt}encoded-password", "outsider@example.com"));
        room = watchingRoomRepository.save(createRoom(host, true));
        roomParticipantRepository.save(RoomParticipant.builder().member(voter).room(room).build());
    }

    @AfterEach
    void tearDown() {
        pollVoteRepository.deleteAllInBatch();
        pollOptionRepository.deleteAllInBatch();
        pollRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("참여자가 투표하면 201을 반환하고 선택지별 득표 수와 선택 여부를 응답한다")
    void votePoll() throws Exception {
        // given
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));
        vote(target, host, 0);

        // when & then
        performVote(target, voter, optionId(target, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_CREATED"))
                .andExpect(jsonPath("$.data.pollId").value(target.getId()))
                .andExpect(jsonPath("$.data.status").value("ONGOING"))
                .andExpect(jsonPath("$.data.totalVoteCount").value(2))
                .andExpect(jsonPath("$.data.pollOptions[0].voteCount").value(1))
                .andExpect(jsonPath("$.data.pollOptions[0].isSelected").value(false))
                .andExpect(jsonPath("$.data.pollOptions[1].voteCount").value(1))
                .andExpect(jsonPath("$.data.pollOptions[1].isSelected").value(true));

        assertThat(pollVoteRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("방장은 참여 기록이 없어도 투표할 수 있다")
    void voteByHostWithoutParticipation() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));

        performVote(target, host, optionId(target, 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_CREATED"))
                .andExpect(jsonPath("$.data.pollOptions[0].isSelected").value(true));

        assertThat(pollVoteRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("선택지 id 없이 요청하면 400을 반환하고 득표를 저장하지 않는다")
    void failWhenPollOptionIdMissing() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));

        mockMvc.perform(post(VOTE_POLL_URL, 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(voter))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.message").value("잘못된 입력값입니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환하고 득표를 저장하지 않는다")
    void failWithoutToken() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));

        mockMvc.perform(post(VOTE_POLL_URL, target.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(optionId(target, 0))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("투표가 없다면 404를 반환한다")
    void failWhenPollNotFound() throws Exception {
        mockMvc.perform(post(VOTE_POLL_URL, 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(voter))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(1L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POLL_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 투표입니다."));
    }

    @Test
    @DisplayName("공개방이라도 참여 기록이 없는 회원이 투표하면 403을 반환한다")
    void failWhenNotParticipant() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));

        performVote(target, outsider, optionId(target, 0))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("시청방 참여자만 투표할 수 있습니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("대기 중인 방에 입장해 있는 회원은 시청 기록이 없어도 투표할 수 있다")
    void voteInScheduledRoomByEnteredMember() throws Exception {
        // given: 시작 10분 전 대기방에서 방장이 만든 투표, outsider는 대기방에 접속 중 (시청 기록 없음)
        WatchingRoom scheduledRoom = watchingRoomRepository.save(createRoom(host, true, now.plusMinutes(10)));
        Poll target = pollRepository.save(
                Poll.create(scheduledRoom, "대기 중 투표", List.of("A", "B"), now, 10));
        enter(scheduledRoom, outsider, "tab-1");

        // when & then
        performVote(target, outsider, optionId(target, 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_CREATED"))
                .andExpect(jsonPath("$.data.pollOptions[0].isSelected").value(true));

        assertThat(pollVoteRepository.count()).isEqualTo(1);
        assertThat(roomParticipantRepository.existsByRoomIdAndMemberId(scheduledRoom.getId(), outsider.getId()))
                .isFalse();
    }

    @Test
    @DisplayName("대기 중인 방에서 나간 회원이 투표하면 403을 반환하고 득표를 저장하지 않는다")
    void failVoteInScheduledRoomAfterLeave() throws Exception {
        // given: 대기방에 들어왔다가 나감
        WatchingRoom scheduledRoom = watchingRoomRepository.save(createRoom(host, true, now.plusMinutes(10)));
        Poll target = pollRepository.save(
                Poll.create(scheduledRoom, "대기 중 투표", List.of("A", "B"), now, 10));
        enter(scheduledRoom, outsider, "tab-1");
        presenceStore.disconnect(scheduledRoom.getId(), outsider.getId(), "tab-1");

        // when & then
        performVote(target, outsider, optionId(target, 0))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_FORBIDDEN"));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("종료 시각이 지난 시청방의 투표에 참여하면 409를 반환하고 득표를 저장하지 않는다")
    void failWhenRoomEnded() throws Exception {
        // given: 이미 끝난 방, voter는 그 방의 시청 기록이 있음 (권한은 통과하고 종료 검사에서 막혀야 한다)
        WatchingRoom endedRoom = watchingRoomRepository.save(createRoom(host, true, now.minusHours(1)));
        roomParticipantRepository.save(RoomParticipant.builder().member(voter).room(endedRoom).build());
        Poll target = pollRepository.save(Poll.create(endedRoom, "참여할 투표", List.of("A", "B"), now, 10));

        // when & then
        performVote(target, voter, optionId(target, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_ALREADY_ENDED"))
                .andExpect(jsonPath("$.message").value("이미 종료된 시청방입니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("마감된 투표에 참여하면 409를 반환하고 득표를 저장하지 않는다")
    void failWhenPollEnded() throws Exception {
        Poll target = pollRepository.save(createPoll("마감된 투표", now.minusMinutes(30), 10, "A", "B"));

        performVote(target, voter, optionId(target, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLL_ALREADY_ENDED"))
                .andExpect(jsonPath("$.message").value("이미 마감된 투표입니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("다른 투표의 선택지로 투표하면 400을 반환하고 득표를 저장하지 않는다")
    void failWhenOptionOfOtherPoll() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));
        Poll other = pollRepository.save(createPoll("다른 투표", now, 10, "C", "D"));

        performVote(target, voter, optionId(other, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_POLL_OPTION"))
                .andExpect(jsonPath("$.message").value("해당 투표의 선택지가 아닙니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("존재하지 않는 선택지로 투표하면 400을 반환하고 득표를 저장하지 않는다")
    void failWhenPollOptionNotFound() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));

        performVote(target, voter, 999_999L)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_POLL_OPTION"))
                .andExpect(jsonPath("$.message").value("해당 투표의 선택지가 아닙니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("이미 참여한 투표에 다시 투표하면 409를 반환하고 기존 득표만 남는다")
    void failWhenAlreadyVoted() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now, 10, "A", "B"));
        vote(target, voter, 0);

        performVote(target, voter, optionId(target, 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POLL_ALREADY_VOTED"))
                .andExpect(jsonPath("$.message").value("이미 참여한 투표입니다."));

        assertThat(pollVoteRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("참여자가 아닌 회원이 마감된 투표에 요청하면 403을 먼저 반환한다")
    void checkParticipantBeforePollStatus() throws Exception {
        Poll target = pollRepository.save(createPoll("참여할 투표", now.minusMinutes(30), 10, "A", "B"));

        performVote(target, outsider, optionId(target, 1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("POLL_VOTE_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("시청방 참여자만 투표할 수 있습니다."));

        assertThat(pollVoteRepository.count()).isZero();
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private WatchingRoom createRoom(Member host, boolean isPublic) {
        return createRoom(host, isPublic, now.minusMinutes(1)); // 진행 중
    }

    private WatchingRoom createRoom(Member host, boolean isPublic, LocalDateTime startAt) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030") // 비공개방은 입장 코드가 꼭 있어야 한다 (WatchingRoom 생성자 검증)
                .startAt(startAt)
                .build();
    }

    // 참가 API의 자리 예약 → 웹소켓 연결과 같은 접속 기록을 남긴다
    private void enter(WatchingRoom room, Member member, String tabId) {
        assertThat(presenceStore.reserve(room.getId(), member.getId(), room.getMaxParticipants(), Duration.ofSeconds(10)))
                .isTrue();
        assertThat(presenceStore.connect(room.getId(), member.getId(), tabId))
                .isEqualTo(ConnectResult.JOINED);
    }

    private Poll createPoll(String question, LocalDateTime createTime, int durationMinutes, String... contents) {
        return Poll.create(room, question, List.of(contents), createTime, durationMinutes);
    }

    private ResultActions performVote(Poll poll, Member member, Long pollOptionId) throws Exception {
        return mockMvc.perform(post(VOTE_POLL_URL, poll.getId())
                .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(pollOptionId)));
    }

    private void vote(Poll poll, Member member, int optionIndex) {
        pollVoteRepository.save(PollVote.builder()
                .poll(poll)
                .member(member)
                .pollOption(poll.getPollOptionList().get(optionIndex))
                .build());
    }

    private static String requestBody(Long pollOptionId) {
        return """
            { "pollOptionId": %d }
            """.formatted(pollOptionId);
    }

    private Long optionId(Poll poll, int index) {
        return poll.getPollOptionList().get(index).getId();
    }
}
