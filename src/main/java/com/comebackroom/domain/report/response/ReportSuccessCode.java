package com.comebackroom.domain.report.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReportSuccessCode implements SuccessCode {

    REPORT_DETAIL_RETRIEVED(HttpStatus.OK, "리포트가 성공적으로 조회되었습니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
