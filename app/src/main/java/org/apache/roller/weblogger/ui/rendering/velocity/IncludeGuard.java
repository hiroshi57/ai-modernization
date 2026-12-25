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

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.WebloggerException;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.Template;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.pojos.WeblogTemplate;
import org.apache.velocity.app.event.IncludeEventHandler;
import org.apache.velocity.context.Context;

/**
 * Limits what #parse and #include in an author's template can reach: templates
 * of the same weblog, templates of shared themes and .vm files.
 *
 * <p>Without it the resource loaders would find any weblog's template by id and
 * any file on the classpath, including the one with the database password.</p>
 *
 * <p>One instance serves one rendering. Its weblog is that of the rendered
 * template or, for a shared theme file, of the first weblog template it
 * includes. Template code cannot change it, unlike the values in the Velocity
 * context.</p>
 */
class IncludeGuard implements IncludeEventHandler {

    private static final Log log = LogFactory.getLog(IncludeGuard.class);

    /** The loaders disagree on what follows the bar, so only a device type may. */
    private static final Pattern NAME = Pattern.compile("([^|]+)(\\|\\w+)?");

    private Weblog weblog;

    IncludeGuard(Template rendered) {
        if (rendered instanceof WeblogTemplate) {
            weblog = ((WeblogTemplate) rendered).getWeblog();
        }
    }

    /** Returns null, which makes the directive render nothing, to refuse. */
    @Override
    public String includeEvent(Context context, String includePath, String currentPath,
            String directive) {
        Matcher name = NAME.matcher(includePath == null ? "" : includePath);
        try {
            if (name.matches() && isAllowed(name.group(1))) {
                return includePath;
            }
        } catch (WebloggerException ex) {
            log.debug("Error looking up included template " + includePath, ex);
        }
        log.warn("DENIED: " + directive + " of " + includePath + " in " + currentPath);
        return null;
    }

    private boolean isAllowed(String id) throws WebloggerException {
        WeblogTemplate included = WebloggerFactory.getWeblogger().getWeblogManager()
                .getTemplate(id);
        if (included != null) {
            return isSameWeblog(included.getWeblog());
        }
        return id.endsWith(".vm") || isSharedThemeTemplate(id);
    }

    private boolean isSameWeblog(Weblog owner) {
        if (weblog == null) {
            weblog = owner;
        }
        return owner.equals(weblog);
    }

    /** Shared theme templates are named theme:template. */
    private static boolean isSharedThemeTemplate(String id) throws WebloggerException {
        String[] parts = id.split(":", 2);
        return parts.length == 2 && WebloggerFactory.getWeblogger().getThemeManager()
                .getTheme(parts[0]).getTemplateByName(parts[1]) != null;
    }
}
