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
package org.apache.roller.weblogger.ui.struts2.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Keeps new authoring code from fetching by id without the ownership check. */
class WeblogObjectsUsageTest {

    private static final Path EDITOR_SOURCES =
            Path.of("src/main/java/org/apache/roller/weblogger/ui/struts2/editor");

    private static final Pattern UNCHECKED_LOOKUP = Pattern.compile(
            "(?i)(mgr|manager(\\(\\))?)\\s*\\.(getWeblogEntry|getWeblogCategory|getTemplate"
            + "|getFolder|getBookmark|getMediaFile|getMediaFileDirectory)\\(");

    /** EntryBean compares the category with the entry's weblog itself. */
    private static final List<String> CHECKS_ITSELF = List.of("EntryBean.java");

    @Test
    void editorActionsLookObjectsUpThroughWeblogObjects() throws IOException {
        try (Stream<Path> sources = Files.list(EDITOR_SOURCES)) {
            assertEquals(CHECKS_ITSELF, sources.filter(this::hasUncheckedLookup)
                    .map(path -> path.getFileName().toString())
                    .collect(Collectors.toList()));
        }
    }

    private boolean hasUncheckedLookup(Path source) {
        try {
            return UNCHECKED_LOOKUP.matcher(Files.readString(source)).find();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
