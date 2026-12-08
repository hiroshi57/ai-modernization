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

import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.config.AuthMethod;
import org.apache.roller.weblogger.config.WebloggerConfig;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/**
 * Builds OAuth2/OIDC client registrations from Roller properties, replacing
 * the OpenID 2.0 configuration that WEB-INF/security.xml used to carry.
 *
 * <p>No registrations are served unless {@code authentication.method} is
 * {@code oidc} or {@code db-oidc}, so configuring providers under another
 * method does not open the {@code /oauth2/authorization/*} endpoints.
 *
 * <p>OIDC discovery is deferred until first access so the identity provider
 * does not need to be reachable during application startup; a provider that
 * failed to resolve is retried, not cached as absent.
 *
 * <p>Properties follow the pattern:
 * <pre>
 * oidc.{registrationId}.client-id=...
 * oidc.{registrationId}.client-secret=...
 * oidc.{registrationId}.issuer-uri=...
 * oidc.{registrationId}.client-name=...  (optional, defaults to registrationId)
 * oidc.{registrationId}.scope=openid,profile,email  (optional)
 * oidc.{registrationId}.client-authentication-method=none  (optional, for a
 *     public client using PKCE; without it a client-secret is required)
 * </pre>
 */
public class RollerClientRegistrationRepository
        implements ClientRegistrationRepository, Iterable<ClientRegistration> {

    private static final Log log = LogFactory.getLog(RollerClientRegistrationRepository.class);
    private static final String PREFIX = "oidc.";

    private final Map<String, ClientRegistration> resolved = new ConcurrentHashMap<>();

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        if (!oidcEnabled()) {
            return null;
        }
        ClientRegistration registration = resolved.get(registrationId);
        if (registration != null) {
            return registration;
        }
        String clientId = configuredProviderIds().get(registrationId);
        if (clientId != null) {
            registration = buildRegistration(registrationId, clientId);
            if (registration != null) {
                resolved.put(registrationId, registration);
            }
        }
        return registration;
    }

    @Override
    public Iterator<ClientRegistration> iterator() {
        return getRegistrations().values().iterator();
    }

    /** Whether the configured authentication method allows OIDC login at all. */
    public static boolean oidcEnabled() {
        AuthMethod method = WebloggerConfig.getAuthMethod();
        return method == AuthMethod.OIDC || method == AuthMethod.DB_OIDC;
    }

    /**
     * The registrations that resolve, in configuration order. Discovery is
     * attempted for any not yet resolved.
     */
    public Map<String, ClientRegistration> getRegistrations() {
        if (!oidcEnabled()) {
            return Collections.emptyMap();
        }
        Map<String, String> configured = configuredProviderIds();
        Map<String, ClientRegistration> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : configured.entrySet()) {
            ClientRegistration registration = resolved.get(entry.getKey());
            if (registration == null) {
                registration = buildRegistration(entry.getKey(), entry.getValue());
                if (registration != null) {
                    resolved.put(entry.getKey(), registration);
                }
            }
            if (registration != null) {
                result.put(entry.getKey(), registration);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    /** Registration ids that have an {@code oidc.<id>.client-id} property set. */
    public static Map<String, String> configuredProviderIds() {
        Map<String, String> registrationIds = new LinkedHashMap<>();
        Enumeration<Object> keys = WebloggerConfig.keys();
        while (keys.hasMoreElements()) {
            String key = String.valueOf(keys.nextElement());
            if (key.startsWith(PREFIX) && key.endsWith(".client-id")) {
                String id = key.substring(PREFIX.length(), key.length() - ".client-id".length());
                String clientId = WebloggerConfig.getProperty(key);
                if (clientId != null && !clientId.isBlank()) {
                    registrationIds.put(id, clientId);
                }
            }
        }
        return registrationIds;
    }

    private ClientRegistration buildRegistration(String id, String clientId) {
        String clientSecret = WebloggerConfig.getProperty(PREFIX + id + ".client-secret");
        String issuerUri = WebloggerConfig.getProperty(PREFIX + id + ".issuer-uri");
        String clientName = WebloggerConfig.getProperty(PREFIX + id + ".client-name", id);
        String scopeStr = WebloggerConfig.getProperty(PREFIX + id + ".scope", "openid,profile,email");
        String clientAuthMethod = WebloggerConfig.getProperty(PREFIX + id + ".client-authentication-method");

        if (clientId == null || clientId.isBlank() || issuerUri == null || issuerUri.isBlank()) {
            log.warn("Skipping OIDC registration '" + id + "': client-id and issuer-uri are required");
            return null;
        }

        boolean publicClient = "none".equalsIgnoreCase(clientAuthMethod);
        if (!publicClient && (clientSecret == null || clientSecret.isBlank())) {
            log.error("Skipping OIDC registration '" + id + "': no client-secret configured. Set oidc."
                    + id + ".client-secret, or oidc." + id
                    + ".client-authentication-method=none for a public client using PKCE.");
            return null;
        }

        try {
            ClientRegistration.Builder builder = ClientRegistrations.fromIssuerLocation(issuerUri)
                    .registrationId(id)
                    .clientId(clientId)
                    .clientName(clientName)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .scope(Arrays.stream(scopeStr.split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .toArray(String[]::new));

            if (publicClient) {
                builder.clientAuthenticationMethod(ClientAuthenticationMethod.NONE);
            } else {
                builder.clientSecret(clientSecret);
            }

            ClientRegistration registration = builder.build();
            log.info("Registered OIDC provider: " + id + " (issuer: " + issuerUri + ")");
            return registration;
        } catch (Exception e) {
            log.error("Failed to configure OIDC provider '" + id + "' (issuer: " + issuerUri + ")", e);
            return null;
        }
    }
}
