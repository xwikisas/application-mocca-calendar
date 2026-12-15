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

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.xwiki.contrib.moccacalendar.importJob.ImportJobRequest;
import org.xwiki.fullcalendar.FullCalendarManager;
import org.xwiki.fullcalendar.model.CalendarEvent;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.GuestUserReference;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceResolver;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ImportJob}.
 *
 * @version $Id$
 */
@ComponentTest
class ImportJobTest
{
    private static final String PARENT_CALENDAR = "Space.Calendar.WebHome";

    private static final String CALENDAR = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nEND:VCALENDAR";

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @InjectMockComponents
    private ImportJob importJob;

    @MockComponent
    private FullCalendarManager fullCalendarManager;

    @MockComponent
    private Provider<XWikiContext> wikiContextProvider;

    @MockComponent
    private CalendarEventImporter calendarEventImporter;

    @MockComponent
    @Named("document")
    private UserReferenceResolver<DocumentReference> userReferenceResolver;

    @Mock
    private XWikiContext xcontext;

    @Mock
    private XWiki xwiki;

    @BeforeEach
    void setUp()
    {
        when(this.wikiContextProvider.get()).thenReturn(this.xcontext);
        when(this.xcontext.getWiki()).thenReturn(this.xwiki);
    }

    @Test
    void runInternal() throws Exception
    {
        ImportJobRequest request = initialize("garbage before\r\n" + CALENDAR + "\r\ngarbage after");
        when(this.fullCalendarManager.getICalEventsFromFile(any(), any(), any(), any(Boolean.class))).thenReturn(
            List.of());

        this.importJob.runInternal();

        verify(this.fullCalendarManager).getICalEventsFromFile(CALENDAR.getBytes(StandardCharsets.UTF_8), null, null,
            true);
        // The imported content must not be kept in memory with the job status once processed.
        assertNull(request.getFile());
    }

    @Test
    void runInternalSavesEventsWithGuestMetadataAuthor() throws Exception
    {
        DocumentReference userDocRef = new DocumentReference("xwiki", "XWiki", "Alice");
        UserReference user = mock(UserReference.class);
        when(this.userReferenceResolver.resolve(userDocRef)).thenReturn(user);
        initialize(CALENDAR, userDocRef);

        String title = "#set($x = 1)$x";
        CalendarEvent event = mockImportedEvent(" " + title + " ");
        XWikiDocument eventDoc = mockEventDocument(title);

        this.importJob.runInternal();

        verify(this.calendarEventImporter).importCalendarEvent(eventDoc, event);
        verify(this.xwiki).saveDocument(eventDoc, this.xcontext);
        // The importing user creates the events, but their (imported) metadata isn't authored by anyone.
        assertEquals(user, eventDoc.getAuthors().getCreator());
        assertEquals(GuestUserReference.INSTANCE, eventDoc.getAuthors().getEffectiveMetadataAuthor());
    }

    @Test
    void runInternalImportsMultiLineSummaryAsSingleLineTitle() throws Exception
    {
        initialize(CALENDAR);
        CalendarEvent event = mockImportedEvent("\tFirst\nSecond\r\nThird\tFourth\u0085Fifth\u0000 ");
        String title = "First Second Third Fourth Fifth";
        XWikiDocument eventDoc = mockEventDocument(title);

        this.importJob.runInternal();

        verify(this.calendarEventImporter).importCalendarEvent(eventDoc, event);
        verify(this.xwiki).saveDocument(eventDoc, this.xcontext);
    }

    @Test
    void runInternalSkipsEventsWithoutTitle() throws Exception
    {
        initialize(CALENDAR);
        mockImportedEvent("\r\n");

        this.importJob.runInternal();

        verify(this.calendarEventImporter, never()).getUniqueEventName(any(), any(), any());
        verify(this.xwiki, never()).saveDocument(any(), any(XWikiContext.class));
    }

    @Test
    void runInternalWithInvalidFile() throws Exception
    {
        ImportJobRequest request = initialize("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n");

        assertThrows(RuntimeException.class, () -> this.importJob.runInternal());

        verify(this.fullCalendarManager, never()).getICalEventsFromFile(any(), any(), any(), any(Boolean.class));
        assertNull(request.getFile());
        assertEquals("Import .ics file job failed. Root cause is: "
            + "[IllegalArgumentException: The imported file is not a valid .ics file.]", this.logCapture.getMessage(0));
    }

    @Test
    void requestFileIsNotSerialized()
    {
        ImportJobRequest request = new ImportJobRequest(List.of("moccacalendar", "import", PARENT_CALENDAR),
            CALENDAR.getBytes(StandardCharsets.UTF_8), PARENT_CALENDAR, null);

        ImportJobRequest deserializedRequest = SerializationUtils.roundtrip(request);

        assertNotNull(request.getFile());
        assertNull(deserializedRequest.getFile());
        assertEquals(PARENT_CALENDAR, deserializedRequest.getParentRef());
        assertArrayEquals(request.getId().toArray(), deserializedRequest.getId().toArray());
    }

    private ImportJobRequest initialize(String content)
    {
        return initialize(content, null);
    }

    private ImportJobRequest initialize(String content, DocumentReference userReference)
    {
        ImportJobRequest request = new ImportJobRequest(List.of("moccacalendar", "import", PARENT_CALENDAR),
            content.getBytes(StandardCharsets.UTF_8), PARENT_CALENDAR, userReference);
        this.importJob.initialize(request);
        return request;
    }

    private CalendarEvent mockImportedEvent(String summary) throws Exception
    {
        CalendarEvent event = mock(CalendarEvent.class);
        when(event.getTitle()).thenReturn(summary);
        when(this.fullCalendarManager.getICalEventsFromFile(any(), any(), any(), any(Boolean.class))).thenReturn(
            List.of(event));
        return event;
    }

    private XWikiDocument mockEventDocument(String title) throws Exception
    {
        XWikiDocument eventDoc =
            new XWikiDocument(new DocumentReference("xwiki", List.of("Space", "Calendar", title), "WebHome"));
        when(this.calendarEventImporter.getUniqueEventName(title, PARENT_CALENDAR, List.of())).thenReturn(eventDoc);
        return eventDoc;
    }
}
