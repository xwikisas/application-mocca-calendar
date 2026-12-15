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
package org.xwiki.contrib.moccacalendar.internal.importJob;

import java.util.Date;
import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.contrib.moccacalendar.internal.EventConstants;
import org.xwiki.fullcalendar.model.CalendarEvent;
import org.xwiki.fullcalendar.model.RecurrentEventModification;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.DocumentReferenceResolver;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.wysiwyg.converter.HTMLConverter;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CalendarEventImporter}.
 *
 * @version $Id$
 */
@ComponentTest
class CalendarEventImporterTest
{
    private static final String PARENT = "xwiki:Space.Calendar.WebHome";

    private static final String EVENT_NAME = "Meeting";

    private static final DocumentReference PARENT_REF =
        new DocumentReference("xwiki", List.of("Space", "Calendar"), "WebHome");

    private static final DocumentReference EVENT_REF =
        new DocumentReference("xwiki", List.of("Space", "Calendar", EVENT_NAME), "WebHome");

    @InjectMockComponents
    private CalendarEventImporter importer;

    @MockComponent
    private Provider<XWikiContext> wikiContextProvider;

    @MockComponent
    private HTMLConverter htmlConverter;

    @MockComponent
    @Named("current")
    private DocumentReferenceResolver<String> documentReferenceResolver;

    @Mock
    private XWikiContext context;

    @Mock
    private XWiki wiki;

    @Mock
    private XWikiDocument eventDoc;

    @BeforeEach
    void setUp() throws Exception
    {
        when(this.wikiContextProvider.get()).thenReturn(this.context);
        when(this.context.getWiki()).thenReturn(this.wiki);
        when(this.documentReferenceResolver.resolve(PARENT)).thenReturn(PARENT_REF);
        when(this.wiki.getDocument(any(DocumentReference.class), any(XWikiContext.class))).thenReturn(this.eventDoc);
        when(this.eventDoc.isNew()).thenReturn(true);
    }

    @Test
    void getUniqueEventName() throws Exception
    {
        assertSame(this.eventDoc, this.importer.getUniqueEventName(EVENT_NAME, PARENT, List.of()));

        verify(this.eventDoc).setTitle(EVENT_NAME);
        verify(this.eventDoc).setParentReference(PARENT_REF);
    }

    @Test
    void getUniqueEventNameWhenDocumentExists() throws Exception
    {
        when(this.eventDoc.isNew()).thenReturn(false);

        assertRenamed(this.importer.getUniqueEventName(EVENT_NAME, PARENT, List.of()));
    }

    @Test
    void getUniqueEventNameWhenSameNameInImport() throws Exception
    {
        assertRenamed(
            this.importer.getUniqueEventName(EVENT_NAME, PARENT, List.of(new XWikiDocument(EVENT_REF))));
    }

    @Test
    void importCalendarEventKeepsModifiedTitleAsPlainText() throws Exception
    {
        DocumentReference eventClassRef = new DocumentReference("xwiki", "MoccaCalendar", "EventClass");
        DocumentReference recurrenceClassRef = new DocumentReference("xwiki", "MoccaCalendar", "RecurrenceClass");
        DocumentReference modificationClassRef = new DocumentReference("xwiki", "MoccaCalendar", "ModificationClass");
        when(this.documentReferenceResolver.resolve(EventConstants.MOCCA_CALENDAR_EVENT_CLASS_NAME))
            .thenReturn(eventClassRef);
        when(this.documentReferenceResolver.resolve(EventConstants.MOCCA_CALENDAR_EVENT_RECURRENCY_CLASS_NAME))
            .thenReturn(recurrenceClassRef);
        when(this.documentReferenceResolver.resolve(EventConstants.MOCCA_CALENDAR_EVENT_MODIFICATION_CLASS_NAME))
            .thenReturn(modificationClassRef);
        when(this.eventDoc.newXObject(eventClassRef, this.context)).thenReturn(mock(BaseObject.class));
        when(this.eventDoc.newXObject(recurrenceClassRef, this.context)).thenReturn(mock(BaseObject.class));
        BaseObject modificationObj = mock(BaseObject.class);
        when(this.eventDoc.newXObject(modificationClassRef, this.context)).thenReturn(modificationObj);

        String modifiedTitle = "{{groovy}}println 1{{/groovy}} <b>$x</b>";
        RecurrentEventModification modification = mock(RecurrentEventModification.class);
        when(modification.getModifiedTitle()).thenReturn(" " + modifiedTitle + " ");
        CalendarEvent event = mock(CalendarEvent.class);
        when(event.getStart()).thenReturn(new Date());
        when(event.getEnd()).thenReturn(new Date());
        when(event.isRecurrent()).thenReturn(1);
        when(event.getRecurrenceFreq()).thenReturn("WEEKLY");
        when(event.getModificationList()).thenReturn(List.of(modification));

        this.importer.importCalendarEvent(this.eventDoc, event);

        // The title of an event instance is plain text: it's stored as imported and not converted to wiki syntax.
        verify(modificationObj).set(EventConstants.PROPERTY_TITLE_NAME, modifiedTitle, this.context);
        verify(this.htmlConverter, never()).fromHTML(contains("groovy"), anyString());
    }

    private void assertRenamed(XWikiDocument eventDoc)
    {
        DocumentReference eventRef = eventDoc.getDocumentReference();
        assertNotEquals(EVENT_REF, eventRef);
        // The renamed event stays a new child space of the calendar space.
        assertEquals(PARENT_REF.getLastSpaceReference(), eventRef.getLastSpaceReference().getParent());
        assertEquals(EVENT_NAME, eventDoc.getTitle());
    }
}
