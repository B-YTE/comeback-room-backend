package com.comebackroom.domain.watchingroom.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum WatchingRoomSuccessCode implements SuccessCode {
    WATCHING_ROOM_JOINED(HttpStatus.OK, "시청방에 입장했습니다."),
    WATCHING_ROOM_LEFT(HttpStatus.OK, "시청방에서 나갔습니다."),

    POPULAR_WATCHING_ROOM_LIST_RETRIEVED(HttpStatus.OK, "인기 시청방 목록이 성공적으로 조회되었습니다."),
    WATCHING_ROOM_RETRIEVED(HttpStatus.OK, "시청방이 성공적으로 조회되었습니다."),
    WATCHING_ROOM_PARTICIPANT_LIST_RETRIEVED(HttpStatus.OK, "시청방 참여자 목록이 성공적으로 조회되었습니다."),
    WATCHING_ROOM_LIST_RETRIEVED(HttpStatus.OK, "시청방 목록이 성공적으로 조회되었습니다."),
    MY_WATCHING_ROOM_LIST_RETRIEVED(HttpStatus.OK, "내가 만든 시청방 목록이 성공적으로 조회되었습니다."),
    WATCHING_HISTORY_LIST_RETRIEVED(HttpStatus.OK, "시청 기록이 성공적으로 조회되었습니다."),

    WATCHING_ROOM_CREATED(HttpStatus.CREATED, "시청방이 성공적으로 생성되었습니다."),
    WATCHING_ROOM_DELETED(HttpStatus.OK, "시청방이 성공적으로 삭제되었습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
