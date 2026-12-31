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
package com.xwiki.calendar.test.ui;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.test.docker.junit5.TestReference;
import org.xwiki.test.docker.junit5.UITest;
import org.xwiki.test.docker.junit5.WikisSource;
import org.xwiki.test.ui.TestUtils;

import com.xwiki.calendar.test.po.CalendarElement;
import com.xwiki.calendar.test.po.CalendarPage;
import com.xwiki.calendar.test.po.EventDates;
import com.xwiki.calendar.test.po.EventEditModal;
import com.xwiki.calendar.test.po.EventPage;
import com.xwiki.calendar.test.po.EventViewModal;
import com.xwiki.calendar.test.po.MoccaCalendarHomePage;
import com.xwiki.calendar.test.po.UpcomingEventsElement;

import static com.xwiki.calendar.test.po.CalendarElement.View.AGENDA;
import static com.xwiki.calendar.test.po.CalendarElement.View.MONTH;
import static com.xwiki.calendar.test.po.CalendarElement.View.WEEK;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsInRelativeOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI tests for the calendar macros.
 * <p>
 * The tests run in order. {@code eventFilters} creates the calendars, events and pages that the other tests use, on
 * purpose, so they can't be run without it. {@code addCalendarObject} doesn't use them, and can be run alone.
 * <p>
 * The pages created by the tests are in a space named after the test class, emptied before and after the tests.
 *
 * @version $Id$
 */
@UITest
class CalendarMacroIT
{
    private static final String CALENDAR_A = "Calendar A";

    private static final String CALENDAR_B = "Calendar B";

    private static final String EVENT_A = "Event A";

    private static final String EVENT_B = "Event B";

    private static final String EVENT_C = "Event C";

    private static final String MACRO_CALENDAR = "Macro calendar";

    private static final String MACRO_EVENT = "Macro event";

    private static final String READER_EVENT = "Reader event";

    private static final String REFUSED_EVENT = "Refused event";

    private static final String PAST_EVENT = "Past event";

    private static final String ONGOING_EVENT = "Ongoing event";

    private static final String SUBWIKI_CALENDAR = "Subwiki Calendar";

    private static final String SUBWIKI_EVENT = "Subwiki event";

    private static final String MAIN_WIKI = "xwiki";

    private static final String SCRIPT_RESULT = "The answer is 42.";

    private static final String CALENDAR_FIELD = "Calendar";

    private static final String DESCRIPTION_FIELD = "Description";

    private DocumentReference calendarAReference;

    private DocumentReference calendarBReference;

    /**
     * A page displaying the events of the calendars A and B, using the "space" filter.
     */
    private DocumentReference spacePageReference;

    private SpaceReference testSpace;

    @BeforeAll
    void beforeAll(TestUtils setup, TestInfo testInfo)
    {
        setup.loginAsSuperAdmin();
        this.testSpace =
            new SpaceReference(testInfo.getTestClass().get().getSimpleName(), new WikiReference(MAIN_WIKI));
        setup.deleteSpace(this.testSpace.getName());
        CalendarElement.forgetSelectedView();
    }

    @AfterAll
    void afterAll(TestUtils setup)
    {
        setup.loginAsSuperAdmin();
        setup.deleteSpace(this.testSpace.getName());
    }

    @Test
    @Order(1)
    void eventFilters(TestReference testReference)
    {
        SpaceReference space = testReference.getLastSpaceReference();
        this.calendarAReference = new DocumentReference("WebHome", new SpaceReference(CALENDAR_A, space));
        this.calendarBReference = new DocumentReference("WebHome", new SpaceReference(CALENDAR_B, space));

        CalendarPage.createCalendar(this.calendarAReference, CALENDAR_A);
        CalendarPage.createCalendar(this.calendarBReference, CALENDAR_B);
        // Tomorrow, because the upcoming events macro doesn't list the finished events.
        CalendarPage.createEvent(this.calendarAReference, EVENT_A, EventDates.at(1, "10:00"),
            EventDates.at(1, "11:00"));
        CalendarPage.createEvent(this.calendarBReference, EVENT_B, EventDates.at(1, "14:00"),
            EventDates.at(1, "15:00"));

        // The "page" filter, used by the calendar pages.
        assertEquals(List.of(EVENT_A), CalendarPage.gotoToday(this.calendarAReference, MONTH).getEventTitles());
        assertEquals(List.of(EVENT_B), CalendarPage.gotoToday(this.calendarBReference, MONTH).getEventTitles());

        // The "space" filter.
        this.spacePageReference = testReference;
        CalendarPage spacePage =
            CalendarPage.create(testReference, "Space calendar", "{{moccacalendar filter=\"space\"/}}");
        // Only a calendar macro using the "page" filter can be turned into a calendar.
        assertFalse(spacePage.canAddCalendarObject());
        CalendarElement spaceCalendar = spacePage.getCalendar().showToday(MONTH);
        assertThat(spaceCalendar.getEventTitles(), containsInAnyOrder(EVENT_A, EVENT_B));

        EventEditModal eventModal = spaceCalendar.clickCreateEvent();
        assertThat(eventModal.getCalendarOptions(), hasItems(CALENDAR_A, CALENDAR_B));
        eventModal.selectCalendar(this.calendarBReference).setTitle(EVENT_C).setStartDate(EventDates.at(1, "16:00"))
            .setEndDate(EventDates.at(1, "17:00")).save();
        assertThat(spaceCalendar.getEventTitles(), containsInAnyOrder(EVENT_A, EVENT_B, EVENT_C));
        assertThat(CalendarPage.gotoToday(this.calendarBReference, MONTH).getEventTitles(),
            containsInAnyOrder(EVENT_B, EVENT_C));

        // The "wiki" filter, used by the home page.
        CalendarElement wikiCalendar = MoccaCalendarHomePage.gotoPage().getCalendar().showToday(MONTH);
        assertThat(wikiCalendar.getEventTitles(), hasItems(EVENT_A, EVENT_B, EVENT_C));
    }

    @Test
    @Order(2)
    void addCalendarObject(TestReference testReference)
    {
        CalendarPage calendarPage = CalendarPage.create(testReference, MACRO_CALENDAR, "{{moccacalendar/}}");
        assertTrue(calendarPage.canAddCalendarObject());

        calendarPage = calendarPage.clickAddCalendarObject();
        assertFalse(calendarPage.canAddCalendarObject());
        CalendarElement calendar = calendarPage.getCalendar().showToday(MONTH);
        calendar.createEvent(MACRO_EVENT, EventDates.at(1, "18:00"), EventDates.at(1, "19:00"));
        EventViewModal viewModal = calendar.clickEvent(MACRO_EVENT);
        assertEquals(MACRO_CALENDAR, viewModal.getFieldValue("Calendar"));
        viewModal.cancel();
        assertTrue(MoccaCalendarHomePage.gotoPage().hasCalendar(MACRO_CALENDAR));
    }

    @Test
    @Order(3)
    void upcomingEventsMacro(TestReference testReference)
    {
        DocumentReference calendarReference = new DocumentReference("WebHome",
            new SpaceReference("Past Calendar", testReference.getLastSpaceReference()));
        CalendarPage.createCalendar(calendarReference, "Past Calendar");
        CalendarPage.createEvent(calendarReference, PAST_EVENT, EventDates.at(-1, "10:00"), EventDates.at(-1, "11:00"));
        CalendarPage.createEvent(calendarReference, ONGOING_EVENT, EventDates.at(-1, "10:00"),
            EventDates.at(1, "10:00"));

        CalendarPage.create(testReference, "Upcoming events", "{{moccacalendar.upcomingEvents limit=\"50\"/}}");
        UpcomingEventsElement upcomingEvents = UpcomingEventsElement.inContent();
        assertThat(upcomingEvents.getEventTitles(), containsInRelativeOrder(EVENT_A, EVENT_B, EVENT_C));
        assertThat(upcomingEvents.getEventTitles(), hasItem(ONGOING_EVENT));
        assertThat(upcomingEvents.getEventTitles(), not(hasItem(PAST_EVENT)));
        assertEquals("10:00 - 11:00", upcomingEvents.getSchedule(EVENT_A));

        EventPage eventPage = upcomingEvents.clickEvent(EVENT_A);
        assertEquals(EVENT_A, eventPage.getDocumentTitle());

        CalendarPage.create(testReference, "Upcoming events", "{{moccacalendar.upcomingEvents limit=\"1\"/}}");
        assertEquals(1, UpcomingEventsElement.inContent().getEventTitles().size());
    }

    @Test
    @Order(4)
    void upcomingEventsPanel(TestUtils setup, TestReference testReference)
    {
        setup.addObject(new DocumentReference("WebPreferences", testReference.getLastSpaceReference()),
            "XWiki.XWikiPreferences", "rightPanels", "MoccaCalendar.Code.UpcomingEventsPanel", "showRightPanels", "1");

        for (String title : List.of("Event D", "Event E")) {
            CalendarPage.createEvent(this.calendarBReference, title, EventDates.at(1, "20:00"),
                EventDates.at(1, "21:00"));
        }

        CalendarPage.create(testReference, "Upcoming events panel", "Some content.");
        UpcomingEventsElement panel = UpcomingEventsElement.inPanel();
        assertEquals("Upcoming Events", panel.getPanelHeader());
        assertEquals(5, panel.getEventTitles().size());
    }

    @Test
    @Order(5)
    void calendarWithoutEditRight(TestUtils setup)
    {
        String userName = "CalendarReader";
        setup.createUser(userName, userName, null);
        setup.setRightsOnSpace(this.calendarAReference.getLastSpaceReference(), "", "XWiki." + userName, "edit,delete",
            false);
        setup.login(userName, userName);

        try {
            CalendarElement calendarA = CalendarPage.gotoToday(this.calendarAReference, MONTH);
            assertFalse(calendarA.canCreateEvents());
            assertFalse(calendarA.canMoveEvent(EVENT_A));
            EventViewModal viewModal = calendarA.clickEvent(EVENT_A);
            assertFalse(viewModal.canEdit());
            assertFalse(viewModal.canDelete());
            assertTrue(viewModal.canView());
            viewModal.cancel();

            // The server also refuses what the calendar doesn't offer.
            CalendarPage.createEvent(this.calendarAReference, REFUSED_EVENT, EventDates.at(1, "18:00"),
                EventDates.at(1, "19:00"));
            DocumentReference eventAReference = new DocumentReference("WebHome",
                new SpaceReference(EVENT_A, this.calendarAReference.getLastSpaceReference()));
            CalendarPage.requestEventMove(eventAReference, EventDates.date(2).atTime(10, 0),
                EventDates.date(2).atTime(11, 0));
            calendarA = CalendarPage.gotoToday(this.calendarAReference, MONTH);
            assertThat(calendarA.getEventTitles(), not(hasItem(REFUSED_EVENT)));
            viewModal = calendarA.clickEvent(EVENT_A);
            assertEquals(EventDates.at(1, "10:00"), viewModal.getFieldValue("Start date"));
            viewModal.cancel();

            // Only the calendars the user can edit are offered.
            EventEditModal eventModal = CalendarPage.gotoPage(this.spacePageReference).getCalendar().clickCreateEvent();
            assertThat(eventModal.getCalendarOptions(), hasItem(CALENDAR_B));
            assertThat(eventModal.getCalendarOptions(), not(hasItem(CALENDAR_A)));
            eventModal.cancel();

            CalendarElement calendarB = CalendarPage.gotoToday(this.calendarBReference, MONTH);
            calendarB.createEvent(READER_EVENT, EventDates.at(1, "22:00"), EventDates.at(1, "23:00"));
            assertThat(calendarB.getEventTitles(), hasItem(READER_EVENT));
            calendarB.clickEvent(EVENT_B).clickEdit().setDescription("Edited by the reader").save();
            // This request works here, so it was refused above because of the rights.
            DocumentReference eventBReference = new DocumentReference("WebHome",
                new SpaceReference(EVENT_B, this.calendarBReference.getLastSpaceReference()));
            CalendarPage.requestEventMove(eventBReference, EventDates.date(1).atTime(14, 30),
                EventDates.date(1).atTime(15, 30));
            viewModal = CalendarPage.gotoToday(this.calendarBReference, MONTH).clickEvent(EVENT_B);
            assertEquals("Edited by the reader", viewModal.getFieldValue(DESCRIPTION_FIELD));
            assertEquals(EventDates.at(1, "14:30"), viewModal.getFieldValue("Start date"));
            viewModal.cancel();
        } finally {
            setup.loginAsSuperAdmin();
        }
    }

    @Test
    @Order(6)
    void macroParameters(TestUtils setup, TestReference testReference)
    {
        CalendarElement.forgetSelectedView();
        String calendarA =
            setup.serializeReference(this.calendarAReference.removeParent(this.calendarAReference.getWikiReference()));
        CalendarPage page = CalendarPage.create(testReference, "Calendar A, by week", String.format(
            "{{moccacalendar calendarDoc=\"%s\" defaultView=\"agendaWeek\" firstDay=\"1\"/}}", calendarA));
        CalendarElement calendar = page.getCalendar();
        assertEquals(WEEK, calendar.getCurrentView());

        // Monday instead of Sunday, the default.
        calendar.showToday(MONTH);
        assertEquals("Mon", calendar.getWeekDayNames().get(0));

        assertEquals(List.of(EVENT_A), calendar.getEventTitles());
        String title = "Delegated event";
        calendar.createEvent(title, EventDates.at(1, "19:00"), EventDates.at(1, "20:00"));
        EventViewModal viewModal = calendar.clickEvent(title);
        assertEquals(CALENDAR_A, viewModal.getFieldValue(CALENDAR_FIELD));
        viewModal.cancel();
        assertThat(CalendarPage.gotoToday(this.calendarAReference, MONTH).getEventTitles(), hasItem(title));

        CalendarElement.forgetSelectedView();
    }

    @Test
    @Order(7)
    void calendarWithoutViewRight(TestUtils setup, TestReference testReference)
    {
        String userName = "CalendarOutsider";
        setup.createUser(userName, userName, null);
        setup.setRightsOnSpace(this.calendarAReference.getLastSpaceReference(), "",
            "XWiki." + userName + ",XWiki.XWikiGuest", "view", false);
        DocumentReference upcomingEventsPage = new DocumentReference("Upcoming", testReference.getLastSpaceReference());
        CalendarPage.create(upcomingEventsPage, "Upcoming events", "{{moccacalendar.upcomingEvents limit=\"50\"/}}");

        try {
            setup.login(userName, userName);
            assertEventsOfCalendarAAreHidden(upcomingEventsPage);
            setup.forceGuestUser();
            assertEventsOfCalendarAAreHidden(upcomingEventsPage);
        } finally {
            setup.loginAsSuperAdmin();
        }
    }

    @Test
    @Order(8)
    void scriptInDescription()
    {
        String title = "Scripted event";
        // Not with the dialog, whose WYSIWYG editor would escape the script. Inline, so that the preview keeps it.
        CalendarPage.createEvent(this.calendarBReference, title, EventDates.at(1, "12:00"), EventDates.at(1, "13:00"),
            "Result: {{velocity}}#set ($answer = 6 * 7)The answer is $answer.{{/velocity}}");

        // An error is displayed instead of the result, even though the author is allowed to run scripts.
        CalendarElement calendar = CalendarPage.gotoToday(this.calendarBReference, MONTH);
        EventViewModal viewModal = calendar.clickEvent(title);
        assertScriptIsNotExecuted(viewModal.getFieldValue(DESCRIPTION_FIELD));
        assertScriptIsNotExecuted(viewModal.clickView().getFieldValue(DESCRIPTION_FIELD));
        calendar = CalendarPage.gotoToday(this.calendarBReference, AGENDA);
        assertScriptIsNotExecuted(calendar.getAgendaEventText(title));
    }

    @Test
    @Order(9)
    void moveEventToAnotherCalendar()
    {
        EventEditModal eventModal =
            CalendarPage.gotoToday(this.spacePageReference, MONTH).clickEvent(EVENT_C).clickEdit();
        eventModal.selectCalendar(this.calendarAReference).save();

        assertThat(CalendarPage.gotoToday(this.calendarBReference, MONTH).getEventTitles(), not(hasItem(EVENT_C)));
        EventPage eventPage = CalendarPage.gotoToday(this.calendarAReference, MONTH).clickEvent(EVENT_C).clickView();
        assertEquals("Back to calendar «" + CALENDAR_A + "»", eventPage.getBackToCalendarText());
        assertThat(eventPage.getMetaDataValue("space"), containsString(CALENDAR_A));
    }

    @ParameterizedTest
    @WikisSource(mainWiki = false, extensions = "com.xwiki.mocca-calendar:application-mocca-calendar-ui")
    @Order(10)
    void eventsOfOtherWikis(WikiReference subwiki, TestUtils setup, TestReference testReference)
    {
        DocumentReference subwikiCalendarReference =
            new DocumentReference(subwiki.getName(), List.of(SUBWIKI_CALENDAR), "WebHome");
        // TestUtils ignores the wiki of the references.
        setup.setCurrentWiki(subwiki.getName());
        try {
            CalendarPage.createCalendar(subwikiCalendarReference, SUBWIKI_CALENDAR);
            CalendarPage.createEvent(subwikiCalendarReference, SUBWIKI_EVENT, EventDates.at(1, "12:00"),
                EventDates.at(1, "13:00"));
        } finally {
            setup.setCurrentWiki(MAIN_WIKI);
        }

        // Even the "wiki" filter shows only the events of the current wiki.
        CalendarElement wikiCalendar = MoccaCalendarHomePage.gotoPage().getCalendar().showToday(MONTH);
        assertThat(wikiCalendar.getEventTitles(), hasItem(EVENT_A));
        assertThat(wikiCalendar.getEventTitles(), not(hasItem(SUBWIKI_EVENT)));

        CalendarElement wikisCalendar = CalendarPage.create(testReference, "Events of several wikis",
            "{{moccacalendar wikis=\"" + MAIN_WIKI + "," + subwiki.getName() + "\"/}}").getCalendar().showToday(MONTH);
        assertThat(wikisCalendar.getEventTitles(), hasItems(EVENT_A, SUBWIKI_EVENT));
        CalendarElement subwikiCalendar = CalendarPage.create(testReference, "Events of the sub wiki",
            "{{moccacalendar wikis=\"" + subwiki.getName() + "\"/}}").getCalendar().showToday(MONTH);
        assertThat(subwikiCalendar.getEventTitles(), hasItem(SUBWIKI_EVENT));
        assertThat(subwikiCalendar.getEventTitles(), not(hasItem(EVENT_A)));
    }

    private void assertEventsOfCalendarAAreHidden(DocumentReference upcomingEventsPage)
    {
        List<String> titles = MoccaCalendarHomePage.gotoPage().getCalendar().showToday(MONTH).getEventTitles();
        assertThat(titles, hasItem(EVENT_B));
        assertThat(titles, not(hasItem(EVENT_A)));

        titles = CalendarPage.gotoToday(this.spacePageReference, MONTH).getEventTitles();
        assertThat(titles, hasItem(EVENT_B));
        assertThat(titles, not(hasItem(EVENT_A)));

        CalendarPage.gotoPage(upcomingEventsPage);
        titles = UpcomingEventsElement.inContent().getEventTitles();
        assertThat(titles, hasItem(EVENT_B));
        assertThat(titles, not(hasItem(EVENT_A)));
    }

    private void assertScriptIsNotExecuted(String displayedDescription)
    {
        assertThat(displayedDescription, containsString("velocity"));
        assertThat(displayedDescription, not(containsString(SCRIPT_RESULT)));
    }
}
