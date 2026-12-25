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
package org.apache.roller.weblogger.ui.rendering.servlets;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.UUID;
import org.apache.roller.weblogger.TestUtils;
import org.apache.roller.weblogger.pojos.User;
import org.apache.roller.weblogger.pojos.Weblog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A preview shows unpublished entries, so only members of the weblog get one. */
class PreviewPermissionTest {

    private User owner;
    private User outsider;
    private Weblog weblog;

    @BeforeEach
    void setUp() throws Exception {
        TestUtils.setupWeblogger();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = TestUtils.setupUser("owner" + suffix);
        outsider = TestUtils.setupUser("outsider" + suffix);
        weblog = TestUtils.setupWeblog("preview" + suffix, owner);
        TestUtils.endSession(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.teardownWeblog(weblog.getId());
        TestUtils.teardownUser(owner.getUserName());
        TestUtils.teardownUser(outsider.getUserName());
        TestUtils.endSession(true);
    }

    @Test
    void outsidersCannotPreview() throws Exception {
        verify(preview(outsider.getUserName())).sendError(HttpServletResponse.SC_FORBIDDEN);
        verify(resource(outsider.getUserName())).sendError(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void anonymousVisitorsCannotPreview() throws Exception {
        verify(preview(null)).sendError(HttpServletResponse.SC_FORBIDDEN);
        verify(resource(null)).sendError(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void membersReachTheResource() throws Exception {
        HttpServletResponse response = resource(owner.getUserName());
        verify(response, never()).sendError(HttpServletResponse.SC_FORBIDDEN);
        verify(response).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private HttpServletResponse preview(String userName) throws Exception {
        return get(new PreviewServlet(), "/roller-ui/authoring/preview", "/", userName);
    }

    private HttpServletResponse resource(String userName) throws Exception {
        return get(new PreviewResourceServlet(), "/roller-ui/authoring/previewresource",
                "/missing.png", userName);
    }

    private HttpServletResponse get(HttpServlet servlet, String path, String rest, String userName)
            throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getServletPath()).thenReturn(path);
        when(request.getPathInfo()).thenReturn("/" + weblog.getHandle() + rest);
        if (userName != null) {
            when(request.getUserPrincipal()).thenReturn((Principal) () -> userName);
        }
        HttpServletResponse response = mock(HttpServletResponse.class);
        servlet.service(request, response);
        return response;
    }
}
