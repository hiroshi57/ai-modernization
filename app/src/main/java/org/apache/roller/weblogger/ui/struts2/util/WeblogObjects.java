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
package org.apache.roller.weblogger.ui.struts2.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.apache.roller.weblogger.WebloggerException;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.MediaFile;
import org.apache.roller.weblogger.pojos.MediaFileDirectory;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.pojos.WeblogBookmark;
import org.apache.roller.weblogger.pojos.WeblogBookmarkFolder;
import org.apache.roller.weblogger.pojos.WeblogCategory;
import org.apache.roller.weblogger.pojos.WeblogEntry;
import org.apache.roller.weblogger.pojos.WeblogTemplate;

/**
 * Looks up objects by an id taken from the request.
 *
 * <p>UISecurityInterceptor only checks the user's permission on the action
 * weblog. The ids are a separate request parameter, so each object has to be
 * checked against that same weblog before it is shown or changed.</p>
 *
 * <p>Unknown ids give null, ids from another weblog a
 * {@link CrossWeblogAccessException}, which UIActionPrepareInterceptor turns
 * into the "access denied" page.</p>
 */
public final class WeblogObjects {

    private final Weblog weblog;

    public WeblogObjects(Weblog weblog) {
        this.weblog = weblog;
    }

    public WeblogEntry entry(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getWeblogEntryManager()
                .getWeblogEntry(id), WeblogEntry::getWebsite);
    }

    public WeblogCategory category(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getWeblogEntryManager()
                .getWeblogCategory(id), WeblogCategory::getWeblog);
    }

    public WeblogTemplate template(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getWeblogManager()
                .getTemplate(id), WeblogTemplate::getWeblog);
    }

    public WeblogBookmarkFolder folder(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getBookmarkManager()
                .getFolder(id), WeblogBookmarkFolder::getWeblog);
    }

    public WeblogBookmark bookmark(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getBookmarkManager()
                .getBookmark(id), WeblogBookmark::getWebsite);
    }

    public MediaFileDirectory mediaFileDirectory(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getMediaFileManager()
                .getMediaFileDirectory(id), MediaFileDirectory::getWeblog);
    }

    public MediaFile mediaFile(String id) throws WebloggerException {
        return owned(WebloggerFactory.getWeblogger().getMediaFileManager()
                .getMediaFile(id), file -> file.getDirectory().getWeblog());
    }

    /** Checks every id before returning, so that a caller changes all or nothing. */
    public List<WeblogBookmark> bookmarks(String[] ids) throws WebloggerException {
        List<WeblogBookmark> bookmarks = new ArrayList<>();
        for (String id : ids == null ? new String[0] : ids) {
            bookmarks.add(bookmark(id));
        }
        bookmarks.removeIf(Objects::isNull);
        return bookmarks;
    }

    /** Checks every id before returning, so that a caller changes all or nothing. */
    public List<MediaFile> mediaFiles(String[] ids) throws WebloggerException {
        List<MediaFile> files = new ArrayList<>();
        for (String id : ids == null ? new String[0] : ids) {
            files.add(mediaFile(id));
        }
        files.removeIf(Objects::isNull);
        return files;
    }

    private <T> T owned(T target, Function<T, Weblog> owner) {
        if (target != null && (weblog == null || !weblog.equals(owner.apply(target)))) {
            throw new CrossWeblogAccessException(target.getClass().getSimpleName()
                    + " does not belong to weblog "
                    + (weblog == null ? null : weblog.getHandle()));
        }
        return target;
    }
}
