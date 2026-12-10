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

import java.util.List;
import java.util.Optional;

import javax.inject.Named;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xwiki.bridge.event.DocumentCreatedEvent;
import org.xwiki.bridge.event.DocumentCreatingEvent;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.store.TemporaryAttachmentSessionsManager;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;
import com.xpn.xwiki.web.XWikiRequest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link NewEventUploadedFilesListener}.
 *
 * @version $Id$
 */
@ComponentTest
class NewEventUploadedFilesListenerTest
{
    private static final String PLACEHOLDER = "wiki:Main.randomPage1234567890";

    private static final DocumentReference PLACEHOLDER_REFERENCE =
        new DocumentReference("wiki", "Main", "randomPage1234567890");

    private static final DocumentReference EVENT_REFERENCE =
        new DocumentReference("wiki", List.of("Calendar", "Meeting"), "WebHome");

    private static final String IMAGE = "image.png";

    private static final DocumentReference EVENT_CLASS_REFERENCE =
        new DocumentReference("wiki", "MoccaCalendar", "MoccaCalendarEventClass");

    @InjectMockComponents
    private NewEventUploadedFilesListener listener;

    @MockComponent
    private TemporaryAttachmentSessionsManager temporaryAttachmentSessionsManager;

    @MockComponent
    @Named("current")
    private DocumentReferenceResolver<String> documentReferenceResolver;

    private XWikiContext context;

    private XWikiRequest request;

    private XWikiDocument eventDocument;

    private XWikiAttachment image;

    @BeforeEach
    void setUp()
    {
        this.eventDocument = mockEventDocument(EVENT_REFERENCE);
        this.request = mock(XWikiRequest.class);
        when(this.request.getParameter(NewEventUploadedFilesListener.UPLOADED_FILES_DOCUMENT)).thenReturn(PLACEHOLDER);
        when(this.request.getParameterValues(NewEventUploadedFilesListener.UPLOADED_FILES))
            .thenReturn(new String[] { IMAGE });
        this.context = mock(XWikiContext.class);
        when(this.context.getRequest()).thenReturn(this.request);
        XWikiDocument requestDocument = mock(XWikiDocument.class);
        when(requestDocument.getDocumentReference()).thenReturn(EVENT_REFERENCE);
        when(this.context.getDoc()).thenReturn(requestDocument);
        when(this.documentReferenceResolver.resolve(PLACEHOLDER)).thenReturn(PLACEHOLDER_REFERENCE);

        this.image = mock(XWikiAttachment.class);
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachment(PLACEHOLDER_REFERENCE, IMAGE))
            .thenReturn(Optional.of(this.image));
    }

    @Test
    void attachesUploadedFilesOfPlaceholderToNewEvent()
    {
        when(this.request.getParameterValues(NewEventUploadedFilesListener.UPLOADED_FILES))
            .thenReturn(new String[] { IMAGE, "missing.pdf" });
        when(this.temporaryAttachmentSessionsManager.getUploadedAttachment(PLACEHOLDER_REFERENCE, "missing.pdf"))
            .thenReturn(Optional.empty());

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);

        verify(this.eventDocument).setAttachment(this.image);
        verify(this.temporaryAttachmentSessionsManager, never()).removeUploadedAttachments(any());
    }

    @Test
    void keepsFileAlreadyAttachedToNewEvent()
    {
        when(this.eventDocument.getAttachment(IMAGE)).thenReturn(mock(XWikiAttachment.class));

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);

        verify(this.eventDocument, never()).setAttachment(any(XWikiAttachment.class));
    }

    @Test
    void removesUploadedFilesOfPlaceholderOnceEventIsCreated()
    {
        this.listener.onEvent(new DocumentCreatedEvent(), this.eventDocument, this.context);

        verify(this.temporaryAttachmentSessionsManager).removeUploadedAttachments(PLACEHOLDER_REFERENCE);
        verify(this.eventDocument, never()).setAttachment(any(XWikiAttachment.class));
    }

    @Test
    void ignoresRequestWithoutPlaceholder()
    {
        when(this.request.getParameter(NewEventUploadedFilesListener.UPLOADED_FILES_DOCUMENT)).thenReturn("");

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);
        this.listener.onEvent(new DocumentCreatedEvent(), this.eventDocument, this.context);

        verifyNothingDone(this.eventDocument);
    }

    @Test
    void ignoresDocumentNotSavedByRequest()
    {
        XWikiDocument otherEvent = mockEventDocument(new DocumentReference("wiki", "Calendar", "Other"));

        this.listener.onEvent(new DocumentCreatingEvent(), otherEvent, this.context);
        this.listener.onEvent(new DocumentCreatedEvent(), otherEvent, this.context);

        verifyNothingDone(otherEvent);
    }

    @Test
    void ignoresDocumentThatIsNotEvent()
    {
        when(this.eventDocument.getXObject(EVENT_CLASS_REFERENCE))
            .thenReturn(null);

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);

        verifyNothingDone(this.eventDocument);
    }

    @Test
    void ignoresPlaceholderInAnotherWiki()
    {
        when(this.documentReferenceResolver.resolve(PLACEHOLDER))
            .thenReturn(new DocumentReference("otherWiki", "Main", "randomPage1234567890"));

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);
        this.listener.onEvent(new DocumentCreatedEvent(), this.eventDocument, this.context);

        verifyNothingDone(this.eventDocument);
    }

    @Test
    void ignoresContextWithoutRequest()
    {
        when(this.context.getRequest()).thenReturn(null);

        this.listener.onEvent(new DocumentCreatingEvent(), this.eventDocument, this.context);

        verifyNothingDone(this.eventDocument);
    }

    private XWikiDocument mockEventDocument(DocumentReference reference)
    {
        XWikiDocument document = mock(XWikiDocument.class);
        when(document.getDocumentReference()).thenReturn(reference);
        when(document.resolveClassReference(EventConstants.MOCCA_CALENDAR_EVENT_CLASS_NAME))
            .thenReturn(EVENT_CLASS_REFERENCE);
        when(document.getXObject(EVENT_CLASS_REFERENCE))
            .thenReturn(mock(BaseObject.class));
        return document;
    }

    private void verifyNothingDone(XWikiDocument document)
    {
        verify(document, never()).setAttachment(any(XWikiAttachment.class));
        verify(this.temporaryAttachmentSessionsManager, never()).removeUploadedAttachments(any());
    }
}
