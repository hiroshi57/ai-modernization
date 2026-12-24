/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.roller.weblogger.ui.core.security;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.config.WebloggerConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

/**
 * Roller's Spring Security configuration in Java, replacing WEB-INF/security.xml.
 *
 * <p>The web application context that web.xml sets up loads this class (see the
 * contextClass / contextConfigLocation context-params), so Spring Security's
 * {@code springSecurityFilterChain} bean is created here and the
 * {@code DelegatingFilterProxy} in web.xml delegates to it.
 *
 * <p>Logins use the Roller database (RollerUserDetailsService). OpenID Connect
 * login is added when oidc.* client registrations are configured and
 * authentication.method is oidc or db-oidc. Role names carry no ROLE_ prefix,
 * matching the empty role prefix the old security.xml used.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Log log = LogFactory.getLog(SecurityConfig.class);

    static final String LOGIN_PAGE = "/roller-ui/login.rol";
    static final String LOGIN_PROCESSING_URL = "/roller_j_security_check";
    /** Where a login ends that no protected page asked for, as in 6.1.3. */
    static final String SUCCESS_URL = "/";

    @Bean
    public PasswordEncoder passwordEncoder() {
        return RollerPasswordEncoders.create();
    }

    @Bean
    public RollerClientRegistrationRepository clientRegistrationRepository() {
        return new RollerClientRegistrationRepository();
    }

    @Bean
    public RollerOidcUserService rollerOidcUserService() {
        return new RollerOidcUserService();
    }

    /** Static files, served without security so they can be cached. */
    @Bean
    public WebSecurityCustomizer staticResources() {
        return web -> web.ignoring().requestMatchers("/images/**", "/scripts/**", "/styles/**");
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            PasswordEncoder passwordEncoder,
            RollerClientRegistrationRepository clientRegistrationRepository,
            RollerOidcUserService rollerOidcUserService) throws Exception {

        http.authorizeHttpRequests(requests -> requests
                .requestMatchers(LOGIN_PAGE, LOGIN_PROCESSING_URL, "/roller-ui/logout.rol",
                        "/oauth2/**", "/login/oauth2/**").permitAll()
                .requestMatchers("/roller-ui/login-redirect**").hasAnyAuthority("admin", "editor")
                .requestMatchers("/roller-ui/profile**").hasAnyAuthority("admin", "editor")
                .requestMatchers("/roller-ui/createWeblog**").hasAnyAuthority("admin", "editor")
                .requestMatchers("/roller-ui/menu**").hasAnyAuthority("admin", "editor")
                .requestMatchers("/roller-ui/authoring/**").hasAnyAuthority("admin", "editor")
                .requestMatchers("/roller-ui/admin/**").hasAuthority("admin")
                .requestMatchers("/rewrite-status*").hasAuthority("admin")
                .anyRequest().permitAll());

        DaoAuthenticationProvider daoProvider = new DaoAuthenticationProvider();
        daoProvider.setUserDetailsService(new RollerUserDetailsService());
        daoProvider.setPasswordEncoder(passwordEncoder);
        http.authenticationProvider(daoProvider);

        http.formLogin(form -> form
                .loginPage(LOGIN_PAGE)
                .usernameParameter("j_username")
                .passwordParameter("j_password")
                .loginProcessingUrl(LOGIN_PROCESSING_URL)
                .failureUrl(LOGIN_PAGE + "?error=true")
                .defaultSuccessUrl(SUCCESS_URL));

        if (WebloggerConfig.getBooleanProperty("securelogin.enabled")) {
            http.exceptionHandling(handling -> handling.authenticationEntryPoint(httpsLoginEntryPoint()));
        }

        // OAuth2/OIDC login, only when providers are configured under an OIDC method
        if (RollerClientRegistrationRepository.oidcEnabled()
                && !RollerClientRegistrationRepository.configuredProviderIds().isEmpty()) {
            http.oauth2Login(oauth2 -> oauth2
                    .clientRegistrationRepository(clientRegistrationRepository)
                    .loginPage(LOGIN_PAGE)
                    .userInfoEndpoint(userInfo -> userInfo.oidcUserService(rollerOidcUserService))
                    .defaultSuccessUrl(SUCCESS_URL)
                    .failureUrl(LOGIN_PAGE + "?error=oidc"));
            log.info("OIDC login enabled");
        }

        if (rememberMeEnabled()) {
            String key = WebloggerConfig.getProperty("rememberme.key", "springRocks");
            http.rememberMe(rememberMe -> rememberMe
                    .key(key)
                    .rememberMeServices(new RollerRememberMeServices(new RollerUserDetailsService())));
        }

        // Roller uses its own logout action
        http.logout(logout -> logout.disable());

        // Roller protects its own forms with the salt that LoadSaltFilter and
        // ValidateSaltFilter check, so Spring's own CSRF token is not used.
        http.csrf(csrf -> csrf.disable());

        // some Roller UI (e.g. the media file editor) uses iframes
        http.headers(headers -> headers.frameOptions(frameOptions -> frameOptions.sameOrigin()));

        return http.build();
    }

    /** Sends users who need to log in to the HTTPS address of the login page. */
    static LoginUrlAuthenticationEntryPoint httpsLoginEntryPoint() {
        LoginUrlAuthenticationEntryPoint entryPoint = new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE);
        entryPoint.setForceHttps(true);
        return entryPoint;
    }

    static boolean rememberMeEnabled() {
        return WebloggerConfig.getBooleanProperty("rememberme.enabled");
    }
}
