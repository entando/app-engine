package org.entando.entando.aps.servlet.security;

import com.agiletec.aps.system.services.user.IAuthenticationProviderManager;
import com.agiletec.aps.system.services.user.IUserManager;
import org.apache.commons.lang3.StringUtils;
import org.entando.entando.ent.util.EntLogging;
import org.entando.entando.keycloak.services.KeycloakConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

@Order(70)
@Configuration
@EnableWebSecurity
public class KeycloakSecurityConfig extends AuthorizationServerConfiguration {

    private static final EntLogging.EntLogger _logger =  EntLogging.EntLogFactory.getSanitizedLogger(KeycloakSecurityConfig.class);

    public static final String API_PATH = "/api";
    private static final String HEALTH_PATH = API_PATH + "/health";
    private static final String READINESS_PATH = HEALTH_PATH + "/readiness";

    private final KeycloakAuthenticationFilter keycloakAuthenticationFilter;
    private final KeycloakConfiguration configuration;
    private final IUserManager userManager;
    private final IAuthenticationProviderManager authenticationProviderManager;

    @Value("${iframe.disabled:false}")
    private boolean iframeDisabled;

    @Autowired
    public KeycloakSecurityConfig(final KeycloakAuthenticationFilter keycloakAuthenticationFilter,
                                  final KeycloakConfiguration configuration,
                                  final IUserManager userManager,
                                  final IAuthenticationProviderManager authenticationProviderManager) {
        this.keycloakAuthenticationFilter = keycloakAuthenticationFilter;
        this.configuration = configuration;
        this.userManager = userManager;
        this.authenticationProviderManager = authenticationProviderManager;
    }

    @Bean
    @Order(60)
    public SecurityFilterChain healthSecurityFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher(new OrRequestMatcher(new AntPathRequestMatcher(HEALTH_PATH),
                        new AntPathRequestMatcher(READINESS_PATH)))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(RequestCacheConfigurer::disable)
                .headers(headers -> headers.frameOptions(iframeDisabled
                        ? HeadersConfigurer.FrameOptionsConfig::disable
                        : HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                .anonymous(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()));
        return http.build();
    }

    @Bean
    @Order(70)
    public SecurityFilterChain keycloakSecurityFilterChain(HttpSecurity http) throws Exception {
        _logger.debug("KeycloakSecurityConfig.keycloakSecurityFilterChain() called, Keycloak enabled: " + configuration.isEnabled());
        if (configuration.isEnabled()) {
            _logger.debug("Keycloak enabled, configuring security filter chain");

            http.authorizeHttpRequests(authorize -> {
                authorize
                        .requestMatchers(new AntPathRequestMatcher(HEALTH_PATH)).permitAll()
                        .requestMatchers(new AntPathRequestMatcher(READINESS_PATH)).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/v3/api-docs")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/v3/api-docs/**")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/swagger-ui/**")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/swagger-ui.html")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/webjars/**")).permitAll();
                if (StringUtils.isNotEmpty(configuration.getSecureUris())) {
                    final String[] urls = configuration.getSecureUris().split(",");
                    _logger.debug("Securing configured URIs: " + String.join(", ", urls));
                    for (String url : urls) {
                        if (StringUtils.isNotEmpty(url)) {
                            authorize.requestMatchers(new AntPathRequestMatcher(url)).authenticated();
                        }
                    }
                }

                authorize.anyRequest().permitAll();

            });

            http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.ALWAYS))
                    .headers(headers -> headers.frameOptions(iframeDisabled
                            ? HeadersConfigurer.FrameOptionsConfig::disable
                            : HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                    .addFilterBefore(keycloakAuthenticationFilter, BasicAuthenticationFilter.class)
                    .anonymous(AbstractHttpConfigurer::disable)
                    .csrf(AbstractHttpConfigurer::disable) //NOSONAR
                    .cors(cors -> cors.configurationSource(corsConfigurationSource()));
            return http.build();
        } else {
            // Keycloak disabled - use BasicAuthFilter for DB authentication
            _logger.warn("▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒");
            _logger.warn("▒▒▒ [SECURITY] Keycloak disabled; using Basic Auth. UNSAFE FOR PRODUCTION. ▒▒▒");
            _logger.warn("▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒");

            BasicAuthFilter basicAuthFilter = new BasicAuthFilter(userManager, authenticationProviderManager);

            http.authorizeHttpRequests(authorize -> {
                authorize
                        .requestMatchers(new AntPathRequestMatcher(HEALTH_PATH)).permitAll()
                        .requestMatchers(new AntPathRequestMatcher(READINESS_PATH)).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/v3/api-docs")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/v3/api-docs/**")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/swagger-ui/**")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/swagger-ui.html")).permitAll()
                        .requestMatchers(new AntPathRequestMatcher("/api/webjars/**")).permitAll()
                        .anyRequest().permitAll();
            });

            http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.ALWAYS))
                    .headers(headers -> headers.frameOptions(iframeDisabled
                            ? HeadersConfigurer.FrameOptionsConfig::disable
                            : HeadersConfigurer.FrameOptionsConfig::sameOrigin))
                    .addFilterBefore(basicAuthFilter, BasicAuthenticationFilter.class)
                    .anonymous(AbstractHttpConfigurer::disable)
                    .csrf(AbstractHttpConfigurer::disable) //NOSONAR
                    .cors(cors -> cors.configurationSource(corsConfigurationSource()));

            return http.build();
        }
    }

}
