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

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Reads struts.xml, tiles.xml and the JSPs from the source tree, so tests can
 * check that the action classes accept what the pages submit.
 */
final class StrutsSources {

    static final Path RESOURCES = Path.of("src/main/resources");
    static final Path WEBAPP = Path.of("src/main/webapp");

    private static final Pattern FIELD = Pattern.compile(
            "<(?:s:(?:textfield|password|hidden|checkbox|checkboxlist|select|radio|textarea|file)|input|select|textarea)"
            + "\\b[^>]*?\\sname=\"([\\w.]+)\"", Pattern.DOTALL);
    private static final Pattern PARAM = Pattern.compile("<s:param\\s+name=\"([\\w.]+)\"");

    private StrutsSources() {
    }

    static Document parse(Path file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(file.toFile());
    }

    static List<Element> elements(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        List<Element> found = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            found.add((Element) nodes.item(i));
        }
        return found;
    }

    /** Roller's own action classes in struts.xml. */
    static Set<Class<?>> actionClasses() throws Exception {
        Set<Class<?>> classes = new LinkedHashSet<>();
        for (Element action : elements(parse(RESOURCES.resolve("struts.xml")).getDocumentElement(), "action")) {
            if (action.getAttribute("class").startsWith("org.apache.roller")) {
                classes.add(Class.forName(action.getAttribute("class")));
            }
        }
        return classes;
    }

    /**
     * Names of all form fields and link parameters on any page. A page can post
     * to an action other than the one that renders it, and scripts change form
     * targets, so the names are not tied to one action.
     */
    static Set<String> parameterNames() throws Exception {
        Set<String> names = new TreeSet<>();
        for (Path jsp : jsps()) {
            String page = Files.readString(jsp);
            for (Pattern pattern : List.of(FIELD, PARAM)) {
                Matcher matcher = pattern.matcher(page);
                while (matcher.find()) {
                    names.add(matcher.group(1));
                }
            }
        }
        return names;
    }

    private static List<Path> jsps() throws Exception {
        try (var files = Files.walk(WEBAPP.resolve("WEB-INF/jsps"))) {
            return files.filter(file -> file.toString().endsWith(".jsp")).collect(Collectors.toList());
        }
    }

    static Method method(Class<?> type, String prefix, String property) {
        String name = prefix + Character.toUpperCase(property.charAt(0)) + property.substring(1);
        return Arrays.stream(type.getMethods())
                .filter(method -> method.getName().equals(name) && !method.isBridge())
                .filter(method -> method.getParameterCount() == ("set".equals(prefix) ? 1 : 0))
                .findFirst().orElse(null);
    }
}
