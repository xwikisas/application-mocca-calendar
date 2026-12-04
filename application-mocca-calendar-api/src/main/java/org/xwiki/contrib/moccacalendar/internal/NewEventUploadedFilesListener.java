/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.contrib.moccacalendar.internal;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.bridge.event.DocumentCreatedEvent;
import org.xwiki.bridge.event.DocumentCreatingEvent;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.observation.AbstractEventListener;
import org.xwiki.observation.event.Event;
import org.xwiki.store.TemporaryAttachmentSessionsManager;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.web.XWikiRequest;

/**
 * Attaches to a new event the files uploaded with the WYSIWYG editor while creating it.
 * <p>
 * The name of the event page is known only on save, so the form to create an event is displayed for a placeholder page
 * and the files are uploaded to it. The save action attaches only the files uploaded to the saved page, so the request
 * that saves the event names the placeholder page ({@value #UPLOADED_FILES_DOCUMENT} parameter), and this listener
 * attaches the uploaded files listed in the request ({@value #UPLOADED_FILES} parameter) from the placeholder page.
 * Once the event is saved, their temporary content is deleted.
 * <p>
 * Only the files uploaded in the session of the current user are attached, and only to the event page saved by the
 * current request: the save action has already checked that the current user can edit it.
 *
 * @version $Id$
 * @since 2.23.0
 */
@Component
@Named(NewEventUploadedFilesListener.NAME)
@Singleton
public class NewEventUploadedFilesListener extends AbstractEventListener
{
    /**
     * The name of the listener.
     */
    public static final String NAME = "org.xwiki.contrib.moccacalendar.internal.NewEventUploadedFilesListener";

    /**
     * The request parameter giving the page the files were uploaded to.
     */
    static final String UPLOADED_FILES_DOCUMENT = "uploadedFilesDocument";

    /**
     * The request parameter listing the uploaded files, as the WYSIWYG editor names it.
     */
    static final String UPLOADED_FILES = "uploadedFiles";

    @Inject
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    @Inject
    @Named("current")
    private DocumentReferenceResolver<String> documentReferenceResolver;

    /**
     * Default constructor.
     */
    public NewEventUploadedFilesListener()
    {
        super(NAME, new DocumentCreatingEvent(), new DocumentCreatedEvent());
    }

    @Override
    public void onEvent(Event event, Object source, Object data)
    {
        XWikiDocument document = (XWikiDocument) source;
        XWikiContext context = (XWikiContext) data;
        DocumentReference placeholderReference = getPlaceholderReference(document, context);
        if (placeholderReference == null) {
            return;
        }
        if (event instanceof DocumentCreatingEvent) {
            attachUploadedFiles(document, placeholderReference, context.getRequest());
        } else {
            // The files are saved with the event, so their temporary content isn't needed anymore.
            this.temporaryAttachmentSessionsManager.removeUploadedAttachments(placeholderReference);
        }
    }

    /**
     * @param document the created document
     * @param context the XWiki context
     * @return the page the files of the new event were uploaded to, or {@code null} if the created document isn't an
     *     event saved by the current request with files uploaded to another page of the same wiki
     */
    private DocumentReference getPlaceholderReference(XWikiDocument document, XWikiContext context)
    {
        XWikiRequest request = context.getRequest();
        if (request == null || context.getDoc() == null
            || !document.getDocumentReference().equals(context.getDoc().getDocumentReference())
            || document.getXObject(
                document.resolveClassReference(EventConstants.MOCCA_CALENDAR_EVENT_CLASS_NAME)) == null) {
            return null;
        }
        String placeholder = request.getParameter(UPLOADED_FILES_DOCUMENT);
        if (StringUtils.isBlank(placeholder)) {
            return null;
        }
        DocumentReference placeholderReference = this.documentReferenceResolver.resolve(placeholder);
        if (placeholderReference.equals(document.getDocumentReference())
            || !placeholderReference.getWikiReference().equals(document.getDocumentReference().getWikiReference())) {
            return null;
        }
        return placeholderReference;
    }

    private void attachUploadedFiles(XWikiDocument document, DocumentReference placeholderReference,
        XWikiRequest request)
    {
        String[] fileNames = request.getParameterValues(UPLOADED_FILES);
        if (fileNames == null) {
            return;
        }
        for (String fileName : fileNames) {
            // A file uploaded to the event page itself (e.g. after a failed save) has already been attached.
            if (document.getAttachment(fileName) == null) {
                this.temporaryAttachmentSessionsManager.getUploadedAttachment(placeholderReference, fileName)
                    .ifPresent(document::setAttachment);
            }
        }
    }
}
