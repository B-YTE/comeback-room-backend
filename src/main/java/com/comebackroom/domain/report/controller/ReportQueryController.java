package com.comebackroom.domain.report.controller;

import com.comebackroom.domain.report.dto.response.ReportDetailResponse;
import com.comebackroom.domain.report.response.ReportSuccessCode;
import com.comebackroom.domain.report.service.ReportQueryService;
import com.comebackroom.global.response.ApiResponse;
import com.comebackroom.global.security.principal.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReportQueryController {

    private final ReportQueryService reportQueryService;

    @GetMapping("/watching-rooms/{roomId}/report")
    public ResponseEntity<ApiResponse<ReportDetailResponse>> getReport(
            @PathVariable Long roomId,
            @AuthenticationPrincipal MemberPrincipal principal
    ) {
        ReportDetailResponse response = reportQueryService.getReport(roomId, principal.memberId());
        return ApiResponse.success(ReportSuccessCode.REPORT_DETAIL_RETRIEVED, response);
    }
}
