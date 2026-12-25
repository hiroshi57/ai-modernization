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
package org.apache.roller.weblogger.ui.rendering.velocity;

import jakarta.servlet.ServletContext;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import org.apache.roller.weblogger.TestUtils;
import org.apache.roller.weblogger.business.WeblogManager;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.CustomTemplateRendition;
import org.apache.roller.weblogger.pojos.StaticTemplate;
import org.apache.roller.weblogger.pojos.Template;
import org.apache.roller.weblogger.pojos.TemplateRendition.RenditionType;
import org.apache.roller.weblogger.pojos.TemplateRendition.TemplateLanguage;
import org.apache.roller.weblogger.pojos.ThemeTemplate.ComponentType;
import org.apache.roller.weblogger.pojos.User;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.pojos.WeblogTemplate;
import org.apache.roller.weblogger.ui.core.RollerContext;
import org.apache.roller.weblogger.ui.rendering.mobile.MobileDeviceRepository.DeviceType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** A template can pull in others by id, which must not reach other weblogs. */
class TemplateIncludeTest {

    private MockedStatic<RollerContext> rollerContext;
    private User user;
    private Weblog mine;
    private Weblog theirs;
    private String ownPart;
    private String foreignPart;

    @BeforeEach
    void setUp() throws Exception {
        TestUtils.setupWeblogger();
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getResourceAsStream(anyString()))
                .thenAnswer(call -> webappFile(call.getArgument(0)));
        rollerContext = mockStatic(RollerContext.class);
        rollerContext.when(RollerContext::getServletContext).thenReturn(servletContext);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        user = TestUtils.setupUser("inc" + suffix);
        mine = TestUtils.setupWeblog("mine" + suffix, user);
        theirs = TestUtils.setupWeblog("theirs" + suffix, user);
        ownPart = addTemplate(mine, "part", "OWN").getId();
        foreignPart = addTemplate(theirs, "part", "SECRET").getId();
    }

    @AfterEach
    void tearDown() throws Exception {
        rollerContext.close();
        TestUtils.endSession(false);
        TestUtils.teardownWeblog(mine.getId());
        TestUtils.teardownWeblog(theirs.getId());
        TestUtils.teardownUser(user.getUserName());
        TestUtils.endSession(true);
    }

    @Test
    void templatesOfTheSameWeblogCanBeIncluded() throws Exception {
        assertEquals("[OWN|OWN]", renderMine("[#parse('" + ownPart
                + "|standard')|#include('" + ownPart + "|standard')]"));
    }

    @Test
    void templatesOfAnotherWeblogCannotBeIncluded() throws Exception {
        assertEquals("[]", renderMine("[#parse('" + foreignPart + "|standard')]"));
        assertEquals("[]", renderMine("[#include('" + foreignPart + "|standard')]"));
        assertEquals("[]", renderMine("[#include('" + foreignPart + "')]"));
    }

    @Test
    void indirectIncludesAreRejectedToo() throws Exception {
        String nested = addTemplate(mine, "nested",
                "#parse('" + foreignPart + "|standard')").getId();
        assertEquals("[]", renderMine("[#parse('" + nested + "|standard')]"));
        assertEquals("[]", renderMine("[#evaluate(\"#parse('" + foreignPart + "|standard')\")]"));
        assertEquals("[]", renderMine(
                "[#macro(leak)#parse('" + foreignPart + "|standard')#end#leak()]"));
    }

    @Test
    void sharedThemeTemplateStaysWithTheFirstWeblogItIncludes() throws Exception {
        // stands in for a shared theme file, which has no weblog of its own
        Template shared = new StaticTemplate("templates/include-two.vm", TemplateLanguage.VELOCITY);
        HashMap<String, Object> model = new HashMap<>();
        model.put("first", ownPart + "|standard");
        model.put("second", foreignPart + "|standard");
        assertEquals("[OWN|]", render(shared, model));
    }

    @Test
    void filesOtherThanTemplatesCannotBeIncluded() throws Exception {
        String config = "org/apache/roller/weblogger/config/roller.properties";
        for (String path : List.of(config, "../web.xml", "x.vm|a/../../" + config,
                ownPart + "|a/../../" + config, "basic:" + config, "nosuchtheme:x")) {
            assertEquals("[]", renderMine("[#include('" + path + "')]"), path);
        }
    }

    @Test
    void sharedTemplateFilesCanBeIncluded() throws Exception {
        assertEquals("[ok]", renderMine("[#parse('templates/shared-part.vm')]"));
        String themed = renderMine("#include('basic:" + themeTemplateName() + "|standard')");
        assertTrue(themed.contains("<html"), themed);
    }

    private static String themeTemplateName() throws Exception {
        return WebloggerFactory.getWeblogger().getThemeManager().getTheme("basic")
                .getDefaultTemplate().getName();
    }

    private String renderMine(String content) throws Exception {
        String name = "page" + UUID.randomUUID();
        return render(addTemplate(mine, name, content), new HashMap<>());
    }

    private static String render(Template template, HashMap<String, Object> model)
            throws Exception {
        StringWriter out = new StringWriter();
        new VelocityRenderer(template, DeviceType.standard).render(model, out);
        return out.toString().trim();
    }

    private static InputStream webappFile(String path) throws Exception {
        if (path.endsWith("include-two.vm")) {
            return new ByteArrayInputStream("[#parse($first)|#parse($second)]".getBytes());
        }
        if (path.endsWith("shared-part.vm")) {
            return new ByteArrayInputStream("ok".getBytes());
        }
        File file = new File("src/main/webapp", path);
        return file.isFile() ? new FileInputStream(file) : null;
    }

    private static WeblogTemplate addTemplate(Weblog weblog, String name, String content)
            throws Exception {
        WeblogManager manager = WebloggerFactory.getWeblogger().getWeblogManager();
        WeblogTemplate template = new WeblogTemplate();
        template.setWeblog(TestUtils.getManagedWebsite(weblog));
        template.setAction(ComponentType.CUSTOM);
        template.setName(name);
        template.setLastModified(new Date());
        manager.saveTemplate(template);
        CustomTemplateRendition rendition =
                new CustomTemplateRendition(template, RenditionType.STANDARD);
        rendition.setTemplate(content);
        rendition.setTemplateLanguage(TemplateLanguage.VELOCITY);
        manager.saveTemplateRendition(rendition);
        TestUtils.endSession(true);
        return manager.getTemplate(template.getId());
    }
}
