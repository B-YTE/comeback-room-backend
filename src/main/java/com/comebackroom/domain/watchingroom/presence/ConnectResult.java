package com.comebackroom.domain.watchingroom.presence;

public enum ConnectResult {
    JOINED, // 회원이 방에 새로 입장
    ALREADY_JOINED, // 이미 다른 탭으로 입장해 있었음
    NO_SEAT // 자리(접속 중이거나 또는 유효한 예약 존재)가 없어 거절
}
