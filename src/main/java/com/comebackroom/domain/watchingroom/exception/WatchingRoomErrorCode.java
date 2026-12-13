package com.comebackroom.domain.watchingroom.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum WatchingRoomErrorCode implements ErrorCode {
    WATCHING_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 시청방입니다."),
    WATCHING_ROOM_ALREADY_ENDED(HttpStatus.CONFLICT, "이미 종료된 시청방입니다."),
    NOT_WATCHING_ROOM_PARTICIPANT(HttpStatus.FORBIDDEN, "비공개 시청방은 참여자만 조회할 수 있습니다."),
    WATCHING_ROOM_FULL(HttpStatus.CONFLICT, "시청방 정원이 가득 찼습니다."),
    WATCHING_ROOM_NOT_JOINABLE(HttpStatus.CONFLICT, "지금은 입장할 수 없는 시청방입니다."),

    INVALID_PRIVATE_CODE(HttpStatus.FORBIDDEN, "입장 코드가 올바르지 않습니다."),
    PRIVATE_CODE_REQUIRED(HttpStatus.FORBIDDEN, "입장 코드가 필요한 시청방입니다."),

    WATCHING_ROOM_NOT_JOINED(HttpStatus.FORBIDDEN, "시청방에 입장해 있는 참여자만 이용할 수 있습니다."),

    INVALID_YOUTUBE_URL(HttpStatus.BAD_REQUEST, "유효하지 않은 유튜브 영상입니다."),
    YOUTUBE_API_ERROR(HttpStatus.BAD_GATEWAY, "영상 정보를 가져오지 못했습니다. 잠시 후 다시 시도해주세요."),

    WATCHING_ROOM_CREATE_CONFLICT(HttpStatus.CONFLICT, "같은 요청이 처리 중입니다. 잠시 후 다시 시도해 주세요."),
    INVALID_START_TIME(HttpStatus.BAD_REQUEST, "시작 시간은 현재로부터 5분 이후, 30일 이내여야 합니다."),
    WATCHING_ROOM_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "진행 예정이거나 진행 중인 시청방은 최대 10개까지 만들 수 있습니다."),
    WATCHING_ROOM_TIME_OVERLAP(HttpStatus.CONFLICT, "같은 시간대에 이미 내가 만든 시청방이 있습니다."),

    NOT_WATCHING_ROOM_HOST(HttpStatus.FORBIDDEN, "시청방의 방장만 사용할 수 있는 기능입니다."),
    WATCHING_ROOM_NOT_DELETABLE(HttpStatus.CONFLICT, "진행 예정인 시청방만 삭제할 수 있습니다."),
    WATCHING_ROOM_NOT_STARTED(HttpStatus.CONFLICT, "아직 시작하지 않은 시청방입니다."),
    WATCHING_ROOM_NOT_ENDED(HttpStatus.CONFLICT, "아직 종료되지 않은 시청방입니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
