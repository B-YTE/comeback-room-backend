package com.comebackroom.global.security.jwt;

import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.global.security.principal.MemberPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;

@RequiredArgsConstructor
public class MemberJwtAuthenticationConverter
        implements Converter<Jwt, UsernamePasswordAuthenticationToken> {

    private final MemberRepository memberRepository;

    @Override
    public UsernamePasswordAuthenticationToken convert(Jwt jwt) {
        Long memberId;
        try {
            memberId = Long.valueOf(jwt.getSubject());
        } catch (IllegalArgumentException e) {
            throw new BadCredentialsException("JWT 회원 식별자가 올바르지 않습니다.", e);
        }

        if (memberRepository.existsByIdAndWithdrawnAtIsNotNull(memberId)) {
            throw new BadCredentialsException("탈퇴한 회원의 Access Token입니다.");
        }
        return UsernamePasswordAuthenticationToken.authenticated(
                new MemberPrincipal(memberId), null, AuthorityUtils.NO_AUTHORITIES);
    }
}
