package pe.terandigital.barberia.config;

import java.time.Clock;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;

import pe.terandigital.barberia.security.RestAccessDeniedHandler;
import pe.terandigital.barberia.security.RestAuthenticationEntryPoint;
/**
 * Seguridad de la plataforma: sesión HTTP (cookie JSESSIONID HttpOnly/SameSite=Lax/Secure en
 * prod), CSRF por cookie XSRF-TOKEN + header X-XSRF-TOKEN, sin CORS, sin formLogin ni httpBasic,
 * respuestas JSON 401/403.
 *
 * <p>El login/logout/me viven bajo /api/admin/auth por compatibilidad y sirven a dueños y
 * barberos. El resto de /api/admin/** es solo para DUENO; /api/barbero/** solo para BARBERO;
 * /api/publico/** es público.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Fuerza de BCrypt acordada para las contraseñas de todos los usuarios. */
    public static final int BCRYPT_STRENGTH = 12;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(BCRYPT_STRENGTH);
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName("XSRF-TOKEN");
        repository.setHeaderName("X-XSRF-TOKEN");
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CookieCsrfTokenRepository csrfTokenRepository,
            RestAuthenticationEntryPoint entryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {

        // Acepta el token tal cual llega en el header X-XSRF-TOKEN (sin XOR), que es lo que
        // envía Angular leyendo la cookie XSRF-TOKEN.
        CsrfTokenRequestAttributeHandler csrfRequestHandler = new CsrfTokenRequestAttributeHandler();

        http
                .csrf(csrf -> csrf
                        // La API pública de reserva no usa sesión ni cookies: sus POST no llevan CSRF.
                        .ignoringRequestMatchers("/api/publico/**")
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(csrfRequestHandler))
                .cors(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(fixation -> fixation.changeSessionId()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/admin/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/admin/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/admin/auth/logout").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/admin/auth/me").authenticated()
                        .requestMatchers("/api/admin/**").hasRole("DUENO")
                        .requestMatchers("/api/barbero/**").hasRole("BARBERO")
                        .requestMatchers("/api/publico/**").permitAll()
                        .anyRequest().denyAll());

        return http.build();
    }
}
