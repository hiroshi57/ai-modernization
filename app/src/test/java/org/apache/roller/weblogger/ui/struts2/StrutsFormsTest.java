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
package org.apache.roller.weblogger.ui.struts2;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.roller.weblogger.TestUtils;
import org.apache.roller.weblogger.ui.struts2.util.UIAction;
import org.apache.struts2.StrutsConstants;
import org.apache.struts2.action.UploadedFilesAware;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.w3c.dom.Element;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Struts 7 drops request parameters and hides values from the pages unless an
 * application opts in, and it does so without an error. These tests fail when a
 * page and its action no longer fit together.
 */
class StrutsFormsTest {

    /** Fields that are dropped on purpose. */
    private static final Set<String> IGNORED = Set.of(
            // struts.xml sets the action name for each action
            "actionName",
            // shown on the bookmarks page, but renaming posts bean.name to folderEdit
            "folder.name");

    @Test
    void formFieldsReachTheirAction() throws Exception {
        var tiles = StrutsSources.tiles();
        List<String> rejected = new ArrayList<>();
        int checked = 0;
        for (Element action : StrutsSources.actions().values()) {
            for (String field : StrutsSources.fieldNames(action, tiles)) {
                checked++;
                collectRejected(action, field, rejected);
            }
        }
        assertTrue(checked > 200, "Only " + checked + " form fields found, the scan is broken");
        assertEquals(List.of(), rejected);
    }

    @Test
    void linkParametersReachTheirAction() throws Exception {
        Map<String, Element> actions = StrutsSources.actions();
        List<String> rejected = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, Set<String>> link : StrutsSources.linkParameters().entrySet()) {
            Element action = actions.get(link.getKey());
            if (action == null) {
                continue;
            }
            for (String parameter : link.getValue()) {
                checked++;
                collectRejected(action, parameter, rejected);
            }
        }
        assertTrue(checked > 20, "Only " + checked + " link parameters found, the scan is broken");
        assertEquals(List.of(), rejected);
    }

    @Test
    void actionsExposeTheSaltOfTheRequest() throws Exception {
        // some actions look up a manager when they are created
        TestUtils.setupWeblogger();
        for (Class<?> type : StrutsSources.actionClasses()) {
            if (UIAction.class.isAssignableFrom(type)) {
                HttpServletRequest request = Mockito.mock(HttpServletRequest.class);
                Mockito.when(request.getAttribute("salt")).thenReturn("abc");
                UIAction action = (UIAction) type.getDeclaredConstructor().newInstance();
                action.withServletRequest(request);
                assertEquals("abc", action.getSalt(), type.getName());
            }
        }
    }

    @Test
    void valuesCanBeReadByThePages() throws Exception {
        Set<String> allowed = Set.of(constant("struts.allowlist.packageNames").split(","));
        assertTrue(allowed.contains("org.apache.roller"), allowed.toString());
        assertTrue(allowed.contains("java.util"), allowed.toString());
        assertTrue(allowed.contains("java.lang"), allowed.toString());
    }

    @Test
    void staticContentPathIsMappedToStruts() throws Exception {
        String webXml = Files.readString(StrutsSources.WEBAPP.resolve("WEB-INF/web.xml"));
        String pattern = "<url-pattern>" + constant("struts.ui.staticContentPath") + "/*</url-pattern>";
        assertTrue(webXml.contains(pattern), pattern);
    }

    @Test
    void settingsAreKnownToStruts() throws Exception {
        Properties settings = new Properties();
        try (var in = Files.newInputStream(StrutsSources.RESOURCES.resolve("struts.properties"))) {
            settings.load(in);
        }
        Set<String> unknown = new TreeSet<>(settings.stringPropertyNames());
        for (Field field : StrutsConstants.class.getFields()) {
            unknown.remove(String.valueOf(field.get(null)));
        }
        // read by the convention plugin, which is not part of the core constants
        unknown.remove("struts.convention.action.includeJars");
        assertEquals(Set.of(), unknown);
    }

    private static void collectRejected(Element action, String parameter, List<String> rejected) throws Exception {
        Class<?> type = Class.forName(action.getAttribute("class"));
        if (!accepts(type, parameter)) {
            rejected.add(action.getAttribute("name") + ": " + type.getSimpleName() + " drops " + parameter);
        }
    }

    /** False if the action has a property for the parameter that Struts would not set. */
    private static boolean accepts(Class<?> type, String parameter) {
        int dot = parameter.indexOf('.');
        if (IGNORED.contains(parameter)) {
            return true;
        }
        if (dot < 0) {
            if (UploadedFilesAware.class.isAssignableFrom(type) && isFile(type, parameter)) {
                return true;
            }
            Method setter = StrutsSources.method(type, "set", parameter);
            return setter == null || setter.isAnnotationPresent(StrutsParameter.class);
        }
        Method getter = StrutsSources.method(type, "get", parameter.substring(0, dot));
        if (getter == null) {
            return true;
        }
        StrutsParameter annotation = getter.getAnnotation(StrutsParameter.class);
        return annotation != null && annotation.depth() >= 1;
    }

    /** Struts 7 hands over uploads through UploadedFilesAware, not through setters. */
    private static boolean isFile(Class<?> type, String parameter) {
        Method setter = StrutsSources.method(type, "set", parameter);
        return setter != null && Set.of(File.class, File[].class).contains(setter.getParameterTypes()[0]);
    }

    private static String constant(String name) throws Exception {
        Element root = StrutsSources.parse(StrutsSources.RESOURCES.resolve("struts.xml")).getDocumentElement();
        List<String> values = StrutsSources.elements(root, "constant").stream()
                .filter(constant -> name.equals(constant.getAttribute("name")))
                .map(constant -> constant.getAttribute("value"))
                .collect(Collectors.toList());
        assertEquals(1, values.size(), name);
        return values.get(0);
    }
}
