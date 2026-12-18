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

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.util.UUIDGenerator;
import org.apache.roller.weblogger.business.UserManager;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.config.WebloggerConfig;
import org.apache.roller.weblogger.pojos.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * Bridges OIDC-authenticated users to Roller's user store, replacing the
 * OpenID 2.0 login that WEB-INF/security.xml used to configure.
 *
 * <p>The OIDC subject (formatted as {@code issuer#sub}) is matched against the
 * {@code User.openIdUrl} column (the same column OpenID 2.0 used, so the data
 * model is unchanged). A first-time user with a verified email matching an
 * existing account is linked to it; otherwise the user is provisioned
 * just-in-time when {@code users.oidc.autoProvision.enabled} is set.
 */
public class RollerOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private static final Log log = LogFactory.getLog(RollerOidcUserService.class);

    private final OidcUserService delegate = new OidcUserService();

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) {
        if (!RollerClientRegistrationRepository.oidcEnabled()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("oidc_not_enabled"),
                    "authentication.method does not allow OIDC login");
        }
        return resolveUser(delegate.loadUser(userRequest));
    }

    OidcUser resolveUser(OidcUser oidcUser) {
        if (!WebloggerFactory.isBootstrapped()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("roller_not_bootstrapped"),
                    "Roller is not bootstrapped; cannot resolve OIDC user");
        }

        String oidcSubject = toOidcSubject(oidcUser);

        try {
            UserManager umgr = WebloggerFactory.getWeblogger().getUserManager();
            User rollerUser = umgr.getUserByOpenIdUrl(oidcSubject);

            if (rollerUser == null) {
                rollerUser = linkExistingUser(umgr, oidcUser, oidcSubject);
            }
            if (rollerUser == null) {
                rollerUser = provisionUser(umgr, oidcUser, oidcSubject);
            }
            if (!Boolean.TRUE.equals(rollerUser.getEnabled())) {
                throw new OAuth2AuthenticationException(new OAuth2Error("user_disabled"),
                        "Roller user is disabled: " + rollerUser.getUserName());
            }

            List<GrantedAuthority> authorities = new ArrayList<>();
            for (String role : umgr.getRoles(rollerUser)) {
                authorities.add(new SimpleGrantedAuthority(role));
            }
            return new RollerOidcUser(authorities, oidcUser.getIdToken(), oidcUser.getUserInfo(),
                    rollerUser.getUserName());

        } catch (OAuth2AuthenticationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error resolving Roller user for OIDC subject: " + oidcSubject, e);
            throw new OAuth2AuthenticationException(new OAuth2Error("user_resolution_failed"),
                    "Could not resolve Roller user for OIDC subject: " + oidcSubject, e);
        }
    }

    /**
     * Adopts a pre-existing Roller account whose username matches the one
     * asserted by the provider, when the provider has verified an email
     * address matching the account.
     *
     * @return the linked user, or null if there is no account to adopt
     */
    private User linkExistingUser(UserManager umgr, OidcUser oidcUser, String oidcSubject) throws Exception {
        String username = usernameOf(oidcUser);
        User existing = umgr.getUserByUserName(username, null);
        if (existing == null) {
            return null;
        }
        if (!Boolean.TRUE.equals(existing.getEnabled())) {
            throw new OAuth2AuthenticationException(new OAuth2Error("user_disabled"),
                    "Roller user is disabled: " + username);
        }

        String email = oidcUser.getEmail();
        boolean emailVerified = Boolean.TRUE.equals(oidcUser.getEmailVerified())
                && email != null && email.equalsIgnoreCase(existing.getEmailAddress());
        if (!emailVerified) {
            throw new OAuth2AuthenticationException(new OAuth2Error("account_link_required"),
                    "A Roller account named '" + username + "' already exists but is not linked to "
                            + oidcSubject + ". An administrator must set its federated identity, or the"
                            + " provider must assert a verified email address matching the account.");
        }

        // An account already linked to another OIDC identity keeps that link.
        String linked = existing.getOpenIdUrl();
        if (linked != null && linked.contains("#") && !linked.equals(oidcSubject)) {
            throw new OAuth2AuthenticationException(new OAuth2Error("account_link_required"),
                    "The Roller account '" + username + "' is already linked to another identity.");
        }

        existing.setOpenIdUrl(oidcSubject);
        umgr.saveUser(existing);
        WebloggerFactory.getWeblogger().flush();
        log.info("Linked existing Roller user '" + username + "' to OIDC subject " + oidcSubject);
        return existing;
    }

    /**
     * Creates a Roller account from the OIDC claims when auto-provisioning is
     * enabled, linked to the provider by subject and given a random, unused
     * password.
     */
    private User provisionUser(UserManager umgr, OidcUser oidcUser, String oidcSubject) throws Exception {
        String username = usernameOf(oidcUser);

        if (!WebloggerConfig.getBooleanProperty("users.oidc.autoProvision.enabled")) {
            throw new OAuth2AuthenticationException(new OAuth2Error("auto_provision_disabled"),
                    "OIDC auto-provisioning is disabled; no Roller account exists for " + oidcSubject);
        }

        requireProvisionableEmail(oidcUser, username);
        String email = oidcUser.getEmail();

        String fullName = oidcUser.getFullName();
        if (fullName == null || fullName.isBlank()) {
            fullName = username;
        }

        User user = new User();
        user.setId(UUIDGenerator.generateUUID());
        user.setUserName(username);
        user.setFullName(fullName);
        user.setScreenName(username);
        user.setEmailAddress(email);
        user.setOpenIdUrl(oidcSubject);
        user.setPassword(RollerPasswordEncoders.randomUnusedPassword());
        user.setDateCreated(new Timestamp(System.currentTimeMillis()));
        user.setLocale(Locale.getDefault().toString());
        user.setTimeZone(TimeZone.getDefault().getID());
        user.setEnabled(Boolean.TRUE);

        // addUser assigns the default roles (editor, plus admin for the first user)
        umgr.addUser(user);
        WebloggerFactory.getWeblogger().flush();

        // grant admin when the provider asserts an admin role claim
        if (extractRoles(oidcUser).contains("admin")) {
            umgr.grantRole("admin", user);
            WebloggerFactory.getWeblogger().flush();
        }

        log.info("Auto-provisioned OIDC user '" + username + "' (subject: " + oidcSubject + ")");
        return user;
    }

    /**
     * Auto-provisioning requires the provider to supply a verified email, so a
     * new account is never created from an address the user has not proven they
     * control. This mirrors the verified-email requirement already enforced
     * when linking to an existing account. Package-private for testing.
     */
    static void requireProvisionableEmail(OidcUser oidcUser, String username) {
        String email = oidcUser.getEmail();
        if (email == null || email.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("missing_email"),
                    "OIDC provider did not supply an email address for " + username);
        }
        if (!Boolean.TRUE.equals(oidcUser.getEmailVerified())) {
            throw new OAuth2AuthenticationException(new OAuth2Error("email_not_verified"),
                    "OIDC provider did not assert a verified email address for " + username);
        }
    }

    private String usernameOf(OidcUser oidcUser) {
        String username = oidcUser.getPreferredUsername();
        return (username == null || username.isBlank()) ? oidcUser.getSubject() : username;
    }

    /**
     * Reads role names from a flat "roles" claim or Keycloak's nested
     * "realm_access.roles" claim.
     */
    @SuppressWarnings("unchecked")
    private Collection<String> extractRoles(OidcUser oidcUser) {
        Object roles = oidcUser.getClaim("roles");
        if (roles instanceof Collection) {
            return (Collection<String>) roles;
        }
        Object realmAccess = oidcUser.getClaim("realm_access");
        if (realmAccess instanceof Map) {
            Object realmRoles = ((Map<String, Object>) realmAccess).get("roles");
            if (realmRoles instanceof Collection) {
                return (Collection<String>) realmRoles;
            }
        }
        return Collections.emptyList();
    }

    /**
     * Formats the OIDC issuer and subject as {@code issuer#sub} for storage in
     * the {@code User.openIdUrl} column.
     */
    public static String toOidcSubject(OidcUser oidcUser) {
        return oidcUser.getIssuer().toString() + "#" + oidcUser.getSubject();
    }

    /**
     * An OidcUser named after its Roller account, since Roller looks users up
     * by principal name and an OidcUser's default name is the opaque "sub".
     */
    private static class RollerOidcUser extends DefaultOidcUser {

        private final String rollerUserName;

        RollerOidcUser(Collection<? extends GrantedAuthority> authorities,
                OidcIdToken idToken, OidcUserInfo userInfo, String rollerUserName) {
            super(authorities, idToken, userInfo);
            this.rollerUserName = rollerUserName;
        }

        @Override
        public String getName() {
            return rollerUserName;
        }
    }
}
