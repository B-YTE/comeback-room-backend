package com.comebackroom.domain.auth.config;

import com.comebackroom.domain.auth.dto.GoogleLoginResult;
import com.comebackroom.domain.auth.exception.AuthErrorCode;
import com.comebackroom.domain.auth.service.GoogleAuthService;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.security.refresh.RefreshTokenCookieProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.NullSecurityContextRepository;

import java.net.URI;

@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.google-oauth.enabled", havingValue = "true")
@EnableConfigurationProperties(GoogleOAuthProperties.class)
public class GoogleOAuthConfig {

    private static final String AUTHORIZATION_PATH = "/api/v1/oauth2/authorization";
    private static final String CALLBACK_PATH = "/api/v1/oauth2/callback/google";
    private static final String FAILURE_PATH = "/login?error=google_login_failed";

    @Bean
    ClientRegistrationRepository googleClientRegistration(GoogleOAuthProperties properties) {
        var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                .clientId(properties.clientId())
                .clientSecret(properties.clientSecret())
                .redirectUri(properties.callbackUrl().toString())
                .scope("openid", "email")
                .build();
        return new InMemoryClientRegistrationRepository(google);
    }

    @Bean
    @Order(1)
    SecurityFilterChain googleOAuthFilterChain(
            HttpSecurity http,
            ClientRegistrationRepository registrations,
            GoogleOAuthProperties properties,
            GoogleAuthService googleAuthService,
            RefreshTokenCookieProvider cookieProvider
    ) throws Exception {
        URI frontend = properties.frontendUrl();
        http.securityMatcher(AUTHORIZATION_PATH + "/google", CALLBACK_PATH)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .oauth2Login(login -> login
                        .clientRegistrationRepository(registrations)
                        .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                        .authorizationEndpoint(endpoint -> endpoint.baseUri(AUTHORIZATION_PATH))
                        .redirectionEndpoint(endpoint -> endpoint.baseUri(CALLBACK_PATH))
                        .successHandler((request, response, authentication) -> {
                            OidcUser user = (OidcUser) authentication.getPrincipal();
                            completeLogin(request, response, frontend, user, googleAuthService, cookieProvider);
                        })
                        .failureHandler((request, response, exception) ->
                                redirect(request, response, frontend, FAILURE_PATH)));
        return http.build();
    }

    private void completeLogin(
            HttpServletRequest request,
            HttpServletResponse response,
            URI frontend,
            OidcUser user,
            GoogleAuthService googleAuthService,
            RefreshTokenCookieProvider cookieProvider
    ) {
        try {
            GoogleLoginResult result = googleAuthService.login(
                    user.getSubject(), user.getEmail(), Boolean.TRUE.equals(user.getEmailVerified()));
            if (result.session() != null) {
                response.addHeader(HttpHeaders.SET_COOKIE,
                        cookieProvider.createCookie(result.session().refreshToken()).toString());
                redirect(request, response, frontend, "/login?google=success");
            } else {
                redirect(request, response, frontend, "/signup#signupToken=" + result.signupToken());
            }
        } catch (BusinessException exception) {
            String path = exception.getErrorCode() == AuthErrorCode.DUPLICATE_MEMBER
                    ? "/login?error=email_already_registered" : FAILURE_PATH;
            redirect(request, response, frontend, path);
        } catch (RuntimeException exception) {
            log.error("Google 로그인 처리 실패", exception);
            redirect(request, response, frontend, FAILURE_PATH);
        }
    }

    private static void redirect(HttpServletRequest request, HttpServletResponse response, URI frontend, String path) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(HttpHeaders.LOCATION, frontend.resolve(path).toASCIIString());
        response.setStatus(HttpServletResponse.SC_FOUND);
    }
}
