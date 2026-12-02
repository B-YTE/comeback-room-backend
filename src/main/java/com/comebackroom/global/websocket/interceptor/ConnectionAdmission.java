package com.comebackroom.global.websocket.interceptor;

public interface ConnectionAdmission {
    void admit(Long memberId, Long roomId, String tabId);
}
