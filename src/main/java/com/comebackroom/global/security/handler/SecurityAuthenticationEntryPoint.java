package com.comebackroom.global.security.handler;

import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.member.exception.MemberErrorCode;
import com.comebackroom.global.exception.ErrorCode;
import com.comebackroom.global.exception.GlobalErrorCode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final RequestMatcher LOGOUT_ENDPOINT =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/v1/auth/logout");
    private static final RequestMatcher WITHDRAW_MEMBER_ENDPOINT =
            PathPatternRequestMatcher.pathPattern(HttpMethod.DELETE, "/api/v1/members/me");

    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException, ServletException {
        log.debug("인증 실패 path={} type={}",
                request.getRequestURI(), authException.getClass().getSimpleName());
        ErrorCode errorCode = GlobalErrorCode.UNAUTHORIZED;
        if (LOGOUT_ENDPOINT.matches(request)) {
            errorCode = AuthErrorCode.INVALID_TOKEN;
        } else if (WITHDRAW_MEMBER_ENDPOINT.matches(request)) {
            errorCode = MemberErrorCode.UNAUTHORIZED;
        }
        errorResponseWriter.write(request, response, errorCode);
    }
}
