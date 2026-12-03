package gr.aueb.cf.eduapp.security;

import gr.aueb.cf.eduapp.dto.ErrorResponseDTO;
import gr.aueb.cf.eduapp.model.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

@Component
@RequiredArgsConstructor
@Slf4j
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    private static final RequestMatcher CHANGE_PASSWORD_REQUEST =
            PathPatternRequestMatcher.withDefaults()
                    .matcher(HttpMethod.PUT, "/api/v1/users/{uuid}/password");

    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null
                && authentication.getPrincipal() instanceof User user
                && user.isMustChangePassword()
                && !CHANGE_PASSWORD_REQUEST.matches(request)) {

            log.debug("Blocking request for user with uuid={}: password change required", user.getUuid());

            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json; charset=UTF-8");

            response.getWriter().write(
                    objectMapper.writeValueAsString(
                            new ErrorResponseDTO("PASSWORD_CHANGE_REQUIRED", "Password change is required before accessing this resource.")
                    )
            );
            return;
        }

        filterChain.doFilter(request, response);
    }
}
