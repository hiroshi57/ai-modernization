/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  The ASF licenses this file to You
 * under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.  For additional information regarding
 * copyright in this work, please see the NOTICE file in the top level
 * directory of this distribution.
 */

package org.apache.roller.weblogger.ui.core.security;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Tests the auto-provisioning precondition that an OIDC provider must supply a
 * verified email before a new Roller account is created.
 */
public class RollerOidcUserServiceTest {

    private OidcUser oidcUser(String email, Boolean emailVerified) {
        OidcUser user = Mockito.mock(OidcUser.class);
        when(user.getEmail()).thenReturn(email);
        when(user.getEmailVerified()).thenReturn(emailVerified);
        return user;
    }

    @Test
    public void acceptsVerifiedEmail() {
        assertDoesNotThrow(() -> RollerOidcUserService.requireProvisionableEmail(
                oidcUser("alice@example.com", Boolean.TRUE), "alice"));
    }

    @Test
    public void rejectsUnverifiedEmail() {
        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class,
                () -> RollerOidcUserService.requireProvisionableEmail(
                        oidcUser("alice@example.com", Boolean.FALSE), "alice"));
        assertEquals("email_not_verified", ex.getError().getErrorCode());
    }

    @Test
    public void rejectsMissingEmailVerifiedClaim() {
        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class,
                () -> RollerOidcUserService.requireProvisionableEmail(
                        oidcUser("alice@example.com", null), "alice"));
        assertEquals("email_not_verified", ex.getError().getErrorCode());
    }

    @Test
    public void rejectsMissingEmail() {
        OAuth2AuthenticationException ex = assertThrows(OAuth2AuthenticationException.class,
                () -> RollerOidcUserService.requireProvisionableEmail(
                        oidcUser(null, Boolean.TRUE), "alice"));
        assertEquals("missing_email", ex.getError().getErrorCode());
    }
}
