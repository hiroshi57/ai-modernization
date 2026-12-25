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

import java.util.List;
import org.apache.roller.weblogger.TestUtils;
import org.apache.roller.weblogger.pojos.ThemeTemplate.ComponentType;
import org.apache.roller.weblogger.ui.struts2.util.UIAction;
import org.apache.roller.weblogger.ui.struts2.util.UIActionPrepareInterceptor;
import org.apache.struts2.ActionInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * An author names their own weblog, which passes the permission check, and
 * then an id that belongs to somebody else's weblog.
 */
class CrossWeblogAccessTest {

    private WeblogContents mine;
    private WeblogContents theirs;

    @BeforeEach
    void setUp() throws Exception {
        TestUtils.setupWeblogger();
        mine = new WeblogContents("mine");
        theirs = new WeblogContents("theirs");
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.endSession(false);
        mine.remove();
        theirs.remove();
    }

    // ---- entries

    @Test
    void entryOfAnotherWeblogCannotBeOpened() throws Exception {
        assertDenied(entryEdit(theirs.entryId), EntryEdit::execute);
        assertResult("input", entryEdit(mine.entryId), EntryEdit::execute);
    }

    @Test
    void entryOfAnotherWeblogCannotBeSaved() throws Exception {
        assertDenied(entryEdit(theirs.entryId), EntryEdit::saveDraft);
        assertDenied(entryEdit(theirs.entryId), EntryEdit::publish);
        assertDenied(entryEdit(theirs.entryId), EntryEdit::firstSave);
        assertEquals("draft", theirs.entry().getTitle());

        assertResult("input", entryEdit(mine.entryId), EntryEdit::saveDraft);
        assertEquals("changed", mine.entry().getTitle());
    }

    @Test
    void entryOfAnotherWeblogCannotBeRemoved() throws Exception {
        assertDenied(entryRemove(theirs.entryId), EntryRemove::execute);
        assertDenied(entryRemove(theirs.entryId), EntryRemove::remove);
        assertNotNull(theirs.entry());

        assertResult("success", entryRemove(mine.entryId), EntryRemove::remove);
        assertNull(mine.entry());
    }

    @Test
    void commentsOfAnotherWeblogCannotBeListed() throws Exception {
        for (Method<Comments> method : List.<Method<Comments>>of(
                Comments::execute, Comments::query)) {
            assertDenied(comments(theirs.entryId), method);
            Comments shown = assertResult("list", comments(mine.entryId), method);
            assertEquals(1, shown.getPager().getItems().size());
        }
    }

    // ---- templates

    @Test
    void templateOfAnotherWeblogCannotBeOpenedOrSaved() throws Exception {
        assertDenied(templateEdit(theirs.templateId), TemplateEdit::execute);
        assertDenied(templateEdit(theirs.templateId), TemplateEdit::save);
        assertEquals("mine", theirs.template().getName());

        assertResult("input", templateEdit(mine.templateId), TemplateEdit::execute);
        assertResult("input", templateEdit(mine.templateId), TemplateEdit::save);
        assertEquals("changed", mine.template().getName());
    }

    @Test
    void templateOfAnotherWeblogCannotBeRemoved() throws Exception {
        assertDenied(templates(theirs.templateId), Templates::remove);
        assertNotNull(theirs.template());

        assertResult("list", templates(mine.templateId), Templates::remove);
        assertNull(mine.template());
    }

    // ---- categories

    @Test
    void categoryOfAnotherWeblogCannotBeOpenedOrSaved() throws Exception {
        assertDenied(categoryEdit(theirs.categoryId), CategoryEdit::execute);
        assertDenied(categoryEdit(theirs.categoryId), CategoryEdit::save);
        assertEquals("first", categoryName(theirs));

        assertResult("success", categoryEdit(mine.categoryId), CategoryEdit::save);
        assertEquals("changed", categoryName(mine));
    }

    @Test
    void categoryOfAnotherWeblogCannotBeRemoved() throws Exception {
        assertDenied(categoryRemove(theirs.categoryId, null), CategoryRemove::execute);
        assertDenied(categoryRemove(theirs.categoryId, mine.categoryId), CategoryRemove::remove);
        assertEquals("first", categoryName(theirs));
        assertEquals(theirs.handle, theirs.entry().getWebsite().getHandle());
    }

    @Test
    void entriesCannotBeMovedIntoACategoryOfAnotherWeblog() throws Exception {
        assertDenied(categoryRemove(mine.categoryId, theirs.categoryId), CategoryRemove::remove);
        assertEquals(mine.handle, mine.entry().getWebsite().getHandle());

        assertResult("success", categoryRemove(mine.categoryId, mine.spareCategoryId),
                CategoryRemove::remove);
        assertEquals(mine.spareCategoryId, mine.entry().getCategory().getId());
    }

    // ---- bookmarks

    @Test
    void folderOfAnotherWeblogCannotBeOpenedOrSaved() throws Exception {
        assertDenied(folderEdit(theirs.folderId), FolderEdit::execute);
        assertDenied(folderEdit(theirs.folderId), FolderEdit::save);
        assertEquals("links", theirs.folder().getName());

        assertResult("success", folderEdit(mine.folderId), FolderEdit::save);
        assertEquals("changed", mine.folder().getName());
    }

    @Test
    void bookmarkOfAnotherWeblogCannotBeOpenedOrSaved() throws Exception {
        assertDenied(bookmarkEdit(theirs.bookmarkId, null), BookmarkEdit::execute);
        assertDenied(bookmarkEdit(theirs.bookmarkId, null), BookmarkEdit::save);
        assertDenied(bookmarkEdit(null, theirs.folderId), BookmarkEdit::save);
        assertEquals("link", theirs.bookmark().getName());
        assertEquals(1, theirs.folder().getBookmarks().size());

        assertResult("success", bookmarkEdit(mine.bookmarkId, null), BookmarkEdit::save);
        assertResult("success", bookmarkEdit(null, mine.folderId, "added"), BookmarkEdit::save);
        assertEquals("changed", mine.bookmark().getName());
    }

    @Test
    void folderOfAnotherWeblogCannotBeViewedOrRemoved() throws Exception {
        assertDenied(bookmarks(theirs.folderId), Bookmarks::execute);
        assertDenied(bookmarks(theirs.folderId), Bookmarks::deleteFolder);
        Bookmarks view = bookmarks(null);
        view.setViewFolderId(theirs.folderId);
        assertDenied(view, Bookmarks::view);
        assertNotNull(theirs.folder());

        Bookmarks own = bookmarks(null);
        own.setViewFolderId(mine.folderId);
        assertResult("list", own, Bookmarks::view);
        assertResult("list", bookmarks(mine.folderId), Bookmarks::deleteFolder);
        assertNull(mine.folder());
    }

    @Test
    void bookmarksOfAnotherWeblogCannotBeRemoved() throws Exception {
        assertDenied(bookmarks(mine.folderId, mine.bookmarkId, theirs.bookmarkId),
                Bookmarks::delete);
        assertNotNull(theirs.bookmark());
        assertNotNull(mine.bookmark());

        assertResult("list", bookmarks(mine.folderId, mine.bookmarkId), Bookmarks::delete);
        assertNull(mine.bookmark());
    }

    @Test
    void bookmarksCannotBeMovedBetweenWeblogs() throws Exception {
        assertDenied(moveBookmark(theirs.bookmarkId, mine.folderId), Bookmarks::move);
        assertDenied(moveBookmark(mine.bookmarkId, theirs.folderId), Bookmarks::move);
        assertEquals(theirs.folderId, theirs.bookmark().getFolder().getId());
        assertEquals(mine.folderId, mine.bookmark().getFolder().getId());

        String target = TestUtils.setupFolder(mine.weblog(), "target").getId();
        assertResult("list", moveBookmark(mine.bookmarkId, target), Bookmarks::move);
        assertEquals(target, mine.bookmark().getFolder().getId());
    }

    // ---- media files

    @Test
    void mediaFileOfAnotherWeblogCannotBeOpenedOrSaved() throws Exception {
        assertDenied(mediaFileEdit(theirs.mediaFileId, null), MediaFileEdit::execute);
        assertDenied(mediaFileEdit(theirs.mediaFileId, mine.directoryId), MediaFileEdit::save);
        assertDenied(mediaFileEdit(mine.mediaFileId, theirs.directoryId), MediaFileEdit::save);
        assertEquals("original", theirs.mediaFile().getDescription());
        assertEquals("original", mine.mediaFile().getDescription());

        assertResult("input", mediaFileEdit(mine.mediaFileId, null), MediaFileEdit::execute);
        assertResult("success", mediaFileEdit(mine.mediaFileId, mine.directoryId),
                MediaFileEdit::save);
        assertEquals("changed", mine.mediaFile().getDescription());
    }

    @Test
    void mediaFileOfAnotherWeblogCannotBeEmbedded() throws Exception {
        assertDenied(imageDimension(theirs.mediaFileId), MediaFileImageDim::execute);
        assertResult("success", imageDimension(mine.mediaFileId), MediaFileImageDim::execute);

        assertDenied(embed(theirs.mediaFileId), EntryAddWithMediaFile::execute);
        assertResult("success", embed(mine.mediaFileId), EntryAddWithMediaFile::execute);
    }

    @Test
    void mediaFileOfAnotherWeblogCannotBeRemovedOrShared() throws Exception {
        assertDenied(mediaFile(theirs.mediaFileId), MediaFileView::delete);
        assertDenied(mediaFile(theirs.mediaFileId), MediaFileView::includeInGallery);
        assertDenied(selection(null, mine.mediaFileId, theirs.mediaFileId),
                MediaFileView::deleteSelected);
        assertNotNull(theirs.storedMediaFile());
        assertNotNull(mine.storedMediaFile());
        assertEquals(false, theirs.mediaFile().getSharedForGallery());

        assertResult("success", mediaFile(mine.mediaFileId), MediaFileView::includeInGallery);
        assertEquals(true, mine.mediaFile().getSharedForGallery());
        assertResult("success", selection(null, mine.mediaFileId), MediaFileView::deleteSelected);
        assertNull(mine.mediaFile());
    }

    @Test
    void mediaFilesCannotBeMovedBetweenWeblogs() throws Exception {
        assertDenied(selection(mine.directoryId, theirs.mediaFileId), MediaFileView::moveSelected);
        assertDenied(selection(theirs.directoryId, mine.mediaFileId), MediaFileView::moveSelected);
        assertEquals(theirs.directoryId, theirs.mediaFile().getDirectory().getId());
        assertEquals(mine.directoryId, mine.mediaFile().getDirectory().getId());

        String target = mine.weblog().getMediaFileDirectory("default").getId();
        assertNotEquals(target, mine.directoryId);
        assertResult("success", selection(target, mine.mediaFileId), MediaFileView::moveSelected);
        assertEquals(target, mine.mediaFile().getDirectory().getId());
    }

    @Test
    void directoryOfAnotherWeblogCannotBeViewedOrRemoved() throws Exception {
        assertDenied(directory(theirs.directoryId), MediaFileView::execute);
        assertDenied(directory(theirs.directoryId), MediaFileView::fetchDirectoryContentLight);
        assertDenied(directory(theirs.directoryId), MediaFileView::deleteFolder);
        assertDenied(viewDirectory(theirs.directoryId), MediaFileView::view);
        assertNotNull(theirs.directory());

        assertResult("success", directory(mine.directoryId), MediaFileView::execute);
        assertResult("success", viewDirectory(mine.directoryId), MediaFileView::view);
        assertResult("success", directory(mine.directoryId), MediaFileView::deleteFolder);
        assertNull(mine.directory());
    }

    @Test
    void imageChooserAndUploadRejectDirectoryOfAnotherWeblog() throws Exception {
        assertDenied(chooser(theirs.directoryId), MediaFileImageChooser::execute);
        assertResult("success", chooser(mine.directoryId), MediaFileImageChooser::execute);

        assertDenied(upload(theirs.directoryId), MediaFileAdd::execute);
        assertResult("input", upload(mine.directoryId), MediaFileAdd::execute);
    }

    // ---- running an action the way Struts does

    private interface Method<T> {
        String call(T action) throws Exception;
    }

    private <T extends UIAction> void assertDenied(T action, Method<T> method) throws Exception {
        assertResult(UIAction.DENIED, action, method);
    }

    /** Returns the action that ran, with whatever it would have shown. */
    private <T extends UIAction> T assertResult(String result, T action, Method<T> method)
            throws Exception {
        TestUtils.endSession(false);
        T quiet = withoutMessageLookup(action);
        quiet.setActionWeblog(mine.weblog());
        quiet.setAuthenticatedUser(TestUtils.getManagedUser(mine.owner));
        ActionInvocation invocation = mock(ActionInvocation.class);
        when(invocation.getAction()).thenReturn(quiet);
        when(invocation.invoke()).thenAnswer(i -> method.call(quiet));
        assertEquals(result, new UIActionPrepareInterceptor().doIntercept(invocation));
        TestUtils.endSession(false);
        return quiet;
    }

    /** Message bundles need a running Struts container. */
    private static <T extends UIAction> T withoutMessageLookup(T action) {
        T quiet = spy(action);
        doReturn("").when(quiet).getText(any());
        doReturn("").when(quiet).getText(anyString(), any(String.class), any(String.class));
        doReturn("").when(quiet).getText(anyString(), any(List.class));
        doReturn(java.util.Locale.US).when(quiet).getLocale();
        return quiet;
    }

    private static String categoryName(WeblogContents contents) throws Exception {
        return WeblogContents.roller().getWeblogEntryManager()
                .getWeblogCategory(contents.categoryId).getName();
    }

    // ---- requests

    private EntryEdit entryEdit(String id) {
        EntryEdit action = new EntryEdit();
        action.setActionName("entryEdit");
        action.getBean().setId(id);
        action.getBean().setTitle("changed");
        action.getBean().setText("changed");
        action.getBean().setTagsAsString("");
        action.getBean().setLocale("en_US");
        action.getBean().setCategoryId(mine.categoryId);
        return action;
    }

    private static EntryRemove entryRemove(String id) {
        EntryRemove action = new EntryRemove();
        action.setRemoveId(id);
        return action;
    }

    private static Comments comments(String entryId) {
        Comments action = new Comments();
        action.getBean().setEntryId(entryId);
        return action;
    }

    private static TemplateEdit templateEdit(String id) {
        TemplateEdit action = new TemplateEdit();
        action.getBean().setId(id);
        action.getBean().setName("changed");
        action.getBean().setAction(ComponentType.CUSTOM);
        action.getBean().setLink("changed");
        action.getBean().setContentsStandard("changed");
        return action;
    }

    private static Templates templates(String removeId) {
        Templates action = new Templates();
        action.setRemoveId(removeId);
        return action;
    }

    private static CategoryEdit categoryEdit(String id) {
        CategoryEdit action = new CategoryEdit();
        action.getBean().setId(id);
        action.getBean().setName("changed");
        return action;
    }

    private static CategoryRemove categoryRemove(String id, String targetId) {
        CategoryRemove action = new CategoryRemove();
        action.setRemoveId(id);
        action.setTargetCategoryId(targetId);
        return action;
    }

    private static FolderEdit folderEdit(String id) {
        FolderEdit action = new FolderEdit();
        action.setActionName("folderEdit");
        action.setFolderId(id);
        action.withServletResponse(mock(jakarta.servlet.http.HttpServletResponse.class));
        action.getBean().setId(id);
        action.getBean().setName("changed");
        return action;
    }

    private static BookmarkEdit bookmarkEdit(String id, String folderId) {
        return bookmarkEdit(id, folderId, "changed");
    }

    private static BookmarkEdit bookmarkEdit(String id, String folderId, String name) {
        BookmarkEdit action = new BookmarkEdit();
        action.setActionName(id == null ? "bookmarkAdd" : "bookmarkEdit");
        action.setFolderId(folderId);
        action.getBean().setId(id);
        action.getBean().setName(name);
        action.getBean().setUrl("http://example.com/changed");
        return action;
    }

    private static Bookmarks bookmarks(String folderId, String... selected) {
        Bookmarks action = new Bookmarks();
        action.setFolderId(folderId);
        action.setSelectedBookmarks(selected);
        return action;
    }

    private Bookmarks moveBookmark(String id, String targetFolderId) {
        Bookmarks action = bookmarks(mine.folderId, id);
        action.setTargetFolderId(targetFolderId);
        return action;
    }

    private static MediaFileEdit mediaFileEdit(String id, String directoryId) {
        MediaFileEdit action = new MediaFileEdit();
        action.setMediaFileId(id);
        action.getBean().setName("changed.txt");
        action.getBean().setDescription("changed");
        action.getBean().setDirectoryId(directoryId);
        return action;
    }

    private static MediaFileImageDim imageDimension(String id) {
        MediaFileImageDim action = new MediaFileImageDim();
        action.setMediaFileId(id);
        return action;
    }

    private static EntryAddWithMediaFile embed(String id) {
        EntryAddWithMediaFile action = new EntryAddWithMediaFile();
        action.setSelectedImages(new String[] {id});
        return action;
    }

    private static MediaFileView mediaFile(String id) {
        MediaFileView action = new MediaFileView();
        action.setMediaFileId(id);
        return action;
    }

    private static MediaFileView selection(String targetDirectoryId, String... ids) {
        MediaFileView action = new MediaFileView();
        action.setSelectedMediaFiles(ids);
        action.setSelectedDirectory(targetDirectoryId);
        return action;
    }

    private static MediaFileView directory(String id) {
        MediaFileView action = new MediaFileView();
        action.setDirectoryId(id);
        return action;
    }

    private static MediaFileView viewDirectory(String id) {
        MediaFileView action = new MediaFileView();
        action.setViewDirectoryId(id);
        return action;
    }

    private static MediaFileImageChooser chooser(String directoryId) {
        MediaFileImageChooser action = new MediaFileImageChooser();
        action.setDirectoryId(directoryId);
        return action;
    }

    private static MediaFileAdd upload(String directoryId) {
        MediaFileAdd action = new MediaFileAdd();
        action.getBean().setDirectoryId(directoryId);
        return action;
    }
}
