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

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Date;
import java.util.UUID;
import org.apache.roller.weblogger.TestUtils;
import org.apache.roller.weblogger.business.MediaFileManager;
import org.apache.roller.weblogger.business.Weblogger;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.CustomTemplateRendition;
import org.apache.roller.weblogger.pojos.MediaFile;
import org.apache.roller.weblogger.pojos.MediaFileDirectory;
import org.apache.roller.weblogger.pojos.TemplateRendition.RenditionType;
import org.apache.roller.weblogger.pojos.TemplateRendition.TemplateLanguage;
import org.apache.roller.weblogger.pojos.ThemeTemplate.ComponentType;
import org.apache.roller.weblogger.pojos.User;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.pojos.WeblogBookmark;
import org.apache.roller.weblogger.pojos.WeblogBookmarkFolder;
import org.apache.roller.weblogger.pojos.WeblogEntry;
import org.apache.roller.weblogger.pojos.WeblogTemplate;
import org.apache.roller.weblogger.util.RollerMessages;

/** One weblog with one of everything an author can address by id. */
final class WeblogContents {

    final User owner;
    final String weblogId;
    final String handle;
    final String entryId;
    final String categoryId;
    final String spareCategoryId;
    final String templateId;
    final String folderId;
    final String bookmarkId;
    final String directoryId;
    final String mediaFileId;

    WeblogContents(String name) throws Exception {
        handle = name + UUID.randomUUID().toString().substring(0, 8);
        owner = TestUtils.setupUser(handle);
        Weblog weblog = TestUtils.setupWeblog(handle, owner);
        weblogId = weblog.getId();
        categoryId = TestUtils.setupWeblogCategory(weblog, "first").getId();
        spareCategoryId = TestUtils.setupWeblogCategory(weblog, "second").getId();
        entryId = addEntry();
        templateId = addTemplate();
        folderId = TestUtils.setupFolder(weblog(), "links").getId();
        bookmarkId = addBookmark();
        directoryId = roller().getMediaFileManager()
                .createMediaFileDirectory(weblog(), "pictures").getId();
        TestUtils.endSession(true);
        mediaFileId = addMediaFile();
        TestUtils.endSession(true);
    }

    static Weblogger roller() {
        return WebloggerFactory.getWeblogger();
    }

    Weblog weblog() throws Exception {
        return roller().getWeblogManager().getWeblog(weblogId);
    }

    WeblogEntry entry() throws Exception {
        return roller().getWeblogEntryManager().getWeblogEntry(entryId);
    }

    WeblogTemplate template() throws Exception {
        return roller().getWeblogManager().getTemplate(templateId);
    }

    WeblogBookmark bookmark() throws Exception {
        return roller().getBookmarkManager().getBookmark(bookmarkId);
    }

    WeblogBookmarkFolder folder() throws Exception {
        return roller().getBookmarkManager().getFolder(folderId);
    }

    MediaFile mediaFile() throws Exception {
        return roller().getMediaFileManager().getMediaFile(mediaFileId);
    }

    /** Null unless the uploaded content is still on disk. */
    InputStream storedMediaFile() throws Exception {
        return roller().getMediaFileManager().getMediaFile(mediaFileId, true).getInputStream();
    }

    MediaFileDirectory directory() throws Exception {
        return roller().getMediaFileManager().getMediaFileDirectory(directoryId);
    }

    void remove() throws Exception {
        TestUtils.teardownWeblog(weblogId);
        TestUtils.teardownUser(owner.getUserName());
        TestUtils.endSession(true);
    }

    private String addEntry() throws Exception {
        WeblogEntry entry = TestUtils.setupWeblogEntry("draft",
                roller().getWeblogEntryManager().getWeblogCategory(categoryId),
                WeblogEntry.PubStatus.DRAFT, weblog(), owner);
        TestUtils.setupComment("private", entry);
        return entry.getId();
    }

    private String addTemplate() throws Exception {
        WeblogTemplate template = new WeblogTemplate();
        template.setWeblog(weblog());
        template.setAction(ComponentType.CUSTOM);
        template.setName("mine");
        template.setLink("mine");
        template.setLastModified(new Date());
        roller().getWeblogManager().saveTemplate(template);
        CustomTemplateRendition rendition =
                new CustomTemplateRendition(template, RenditionType.STANDARD);
        rendition.setTemplate("original");
        rendition.setTemplateLanguage(TemplateLanguage.VELOCITY);
        roller().getWeblogManager().saveTemplateRendition(rendition);
        roller().flush();
        return template.getId();
    }

    private String addBookmark() throws Exception {
        WeblogBookmark bookmark = new WeblogBookmark(folder(), "link", "",
                "http://example.com", null, null);
        roller().getBookmarkManager().saveBookmark(bookmark);
        roller().flush();
        return bookmark.getId();
    }

    private String addMediaFile() throws Exception {
        MediaFileManager manager = roller().getMediaFileManager();
        MediaFile file = new MediaFile();
        file.setName("note.txt");
        file.setDescription("original");
        file.setContentType("text/plain");
        file.setLength(4);
        file.setInputStream(new ByteArrayInputStream("note".getBytes()));
        file.setWeblog(weblog());
        file.setDirectory(directory());
        manager.createMediaFile(weblog(), file, new RollerMessages());
        roller().flush();
        return file.getId();
    }
}
