package com.comebackroom.global.security.handler;

import com.comebackroom.domain.auth.exception.AuthErrorCode;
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

    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException, ServletException {
        log.debug("인증 실패 path={} type={}",
                request.getRequestURI(), authException.getClass().getSimpleName());
        ErrorCode errorCode = LOGOUT_ENDPOINT.matches(request)
                ? AuthErrorCode.INVALID_TOKEN
                : GlobalErrorCode.UNAUTHORIZED;
        errorResponseWriter.write(request, response, errorCode);
    }
}
