package com.education.common.security;

import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.security.CustomUserDetails;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private FilterChain filterChain;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void disabledUserIsNotAuthenticatedWithExistingToken() throws Exception {
        String token = "valid-token";
        CustomUserDetails disabledUser = new CustomUserDetails(User.builder()
                .id(1L)
                .email("disabled@college.test")
                .fullName("Отключённый пользователь")
                .password("hash")
                .role(Role.STUDENT)
                .isActive(false)
                .build());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.addHeader("Authorization", "Bearer " + token);

        when(jwtService.extractEmail(token)).thenReturn(disabledUser.getUsername());
        when(userDetailsService.loadUserByUsername(disabledUser.getUsername())).thenReturn(disabledUser);

        new JwtAuthenticationFilter(jwtService, userDetailsService, new RequestAttributeSecurityContextRepository()).doFilter(
                request,
                response,
                filterChain
        );

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }
}
