package club.ttg.dnd5.security;

import club.ttg.dnd5.domain.user.model.Role;
import club.ttg.dnd5.domain.user.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Пускает модуль импорта VTTG к листам персонажа по справке «чтение листов».
 * <p>
 * Игрок открывает мир на машине мастера, и access-токен туда отдавать нельзя: с ним можно
 * действовать от имени человека на всём сайте. Вместо токена auth-service выдаёт справку,
 * подписанную отдельным ключом (RS256). Здесь она принимается только на чтение списка листов и
 * одного листа ({@link #SHEETS_PATH}); на остальных путях её отвергает {@link JwtAuthFilter} —
 * подпись не того ключа.
 * <p>
 * Стоит после {@link JwtAuthFilter}: тот, не узнав токен, очищает контекст безопасности.
 */
@Component
@RequiredArgsConstructor
public class SheetsTicketAuthFilter extends OncePerRequestFilter {
    static final String ISSUER = "ttg-auth";
    static final String PURPOSE = "sheets-read";
    static final String ROLE = "USER";

    private static final Pattern SHEETS_PATH =
            Pattern.compile("/api/v2/vttg/character-sheets(/[0-9a-fA-F-]{36})?");
    private static final String TICKET_ALGORITHM = Jwts.SIG.RS256.getId();

    private final IdentityTicketKeys keys;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        return !HttpMethod.GET.matches(request.getMethod())
                || !SHEETS_PATH.matcher(request.getRequestURI()).matches()
                || header == null
                || !header.startsWith(JwtAuthFilter.BEARER_PREFIX);
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        // Обычный токен уже принял JwtAuthFilter.
        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            filterChain.doFilter(request, response);

            return;
        }

        String ticket = request.getHeader(HttpHeaders.AUTHORIZATION)
                .substring(JwtAuthFilter.BEARER_PREFIX.length());

        try {
            authenticate(readClaims(ticket), request);
        } catch (JwtException | IllegalArgumentException exception) {
            SecurityContextHolder.clearContext();
            // Модуль по 401 просит войти заново, а 403 означает «нет доступа к листу».
            // Именно setStatus: sendError ушёл бы на /error, закрытый для анонима, и стал 403.
            response.setStatus(keys.isAvailable()
                    ? HttpServletResponse.SC_UNAUTHORIZED
                    : HttpServletResponse.SC_SERVICE_UNAVAILABLE);

            return;
        }

        filterChain.doFilter(request, response);
    }

    private Claims readClaims(String ticket) {
        return Jwts.parser()
                .keyLocator(header -> {
                    if (!(header instanceof JwsHeader jwsHeader)
                            || !TICKET_ALGORITHM.equals(jwsHeader.getAlgorithm())
                            || !StringUtils.hasText(jwsHeader.getKeyId())) {
                        throw new UnsupportedJwtException("Это не справка auth-service");
                    }

                    return keys.find(jwsHeader.getKeyId())
                            .orElseThrow(() -> new UnsupportedJwtException("Незнакомый ключ справки"));
                })
                .requireIssuer(ISSUER)
                .require("purpose", PURPOSE)
                .build()
                .parseSignedClaims(ticket)
                .getPayload();
    }

    private void authenticate(Claims claims, HttpServletRequest request) {
        String username = claims.get("username", String.class);
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        Set<String> audience = claims.getAudience();

        if (claims.getExpiration() == null || !StringUtils.hasText(username)) {
            throw new UnsupportedJwtException("В справке не хватает полей");
        }

        // Справка выдана для одного мира: со страницы другого адреса она не действует.
        if (origin != null && (audience == null || !audience.contains(origin))) {
            throw new UnsupportedJwtException("Справка выдана для другого адреса");
        }

        User user = new User();
        user.setUuid(UUID.fromString(claims.getSubject()));
        user.setUsername(username);
        user.setEnabled(true);
        user.setRoles(List.of(Role.builder().name(ROLE).build()));

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }
}
