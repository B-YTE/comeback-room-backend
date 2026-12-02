package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.websocket.exception.WebSocketErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
public class PresenceConnectionAdmissionTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long ROOM_ID = 100L;
    private static final String TAB_ID = "tab-1";

    @Mock
    private RoomPresenceStore presenceStore;

    @InjectMocks
    private PresenceConnectionAdmission admission;

    @Test
    @DisplayName("자리가 없으면 새 ticket을 받도록 거절한다")
    void admitWithoutSeat_isRejected() {
        // given
        given(presenceStore.connect(ROOM_ID, MEMBER_ID, TAB_ID)).willReturn(ConnectResult.NO_SEAT);

        // when & then
        assertThatThrownBy(() -> admission.admit(MEMBER_ID, ROOM_ID, TAB_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(WebSocketErrorCode.INVALID_TICKET));
    }

    @ParameterizedTest
    @EnumSource(value = ConnectResult.class, names = {"JOINED", "ALREADY_JOINED"})
    @DisplayName("새로 입장했거나 이미 입장한 회원이면 예외 없이 연결을 승낙한다")
    void admitWithSeat_isAccepted(ConnectResult result) {
        // given
        given(presenceStore.connect(ROOM_ID, MEMBER_ID, TAB_ID)).willReturn(result);

        // when & then
        assertThatCode(() -> admission.admit(MEMBER_ID, ROOM_ID, TAB_ID))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Redis 장애로 확정에 실패하면 삼키지 않고 그대로 던져 연결을 막는다")
    void admitWhenStoreFails_propagatesException() {
        // given
        given(presenceStore.connect(ROOM_ID, MEMBER_ID, TAB_ID))
                .willThrow(new IllegalStateException("redis down"));

        // when & then
        assertThatThrownBy(() -> admission.admit(MEMBER_ID, ROOM_ID, TAB_ID))
                .isInstanceOf(IllegalStateException.class);
    }
}