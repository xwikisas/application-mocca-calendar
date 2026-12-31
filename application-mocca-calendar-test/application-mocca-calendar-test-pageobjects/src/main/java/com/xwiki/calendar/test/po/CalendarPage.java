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
package com.xwiki.calendar.test.po;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openqa.selenium.By;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.model.reference.SpaceReference;
import org.xwiki.test.ui.po.ViewPage;

/**
 * A page displaying a calendar, either a calendar page or a page using the calendar macro.
 *
 * @version $Id$
 * @since 2.23.1
 */
public class CalendarPage extends ViewPage
{
    private static final By ADD_CALENDAR_OBJECT = By.cssSelector(".add-calendar-object-container a");

    private static final String EVENT_FIELD_PREFIX = "MoccaCalendar.MoccaCalendarEventClass_0_";

    private static final String TEMPLATE = "template";

    private static final String TITLE = "title";

    private static final DocumentReference UPDATE_SERVICE =
        new DocumentReference("xwiki", List.of("MoccaCalendar", "Code"), "UpdateService");

    private static final DateTimeFormatter UPDATE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /**
     * Opens the given page.
     *
     * @param reference the reference of a page displaying a calendar
     * @return the page
     */
    public static CalendarPage gotoPage(EntityReference reference)
    {
        getUtil().gotoPage(reference);
        return new CalendarPage();
    }

    /**
     * Opens the given page and shows the current day (or the week, month containing it) in its calendar.
     *
     * @param reference the reference of a page displaying a calendar
     * @param view the calendar view to show
     * @return the calendar displayed in the page
     */
    public static CalendarElement gotoToday(EntityReference reference, CalendarElement.View view)
    {
        return gotoPage(reference).getCalendar().showToday(view);
    }

    /**
     * Creates (or replaces) a wiki page, e.g. to use the calendar macros with some parameters, without using the
     * editor, and opens it.
     *
     * @param reference the reference of the page
     * @param title the title of the page
     * @param content the content of the page, in XWiki 2.1 syntax
     * @return the saved page
     */
    public static CalendarPage create(EntityReference reference, String title, String content)
    {
        getUtil().createPage(reference, content, title);
        return gotoPage(reference);
    }

    /**
     * Create a calendar.
     *
     * @param reference the reference of the calendar page, which must not exist
     * @param title the title of the calendar
     * @return the calendar page
     */
    public static CalendarPage createCalendar(EntityReference reference, String title)
    {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(TEMPLATE, "MoccaCalendar.MoccaCalendarTemplate");
        parameters.put(TITLE, title);
        getUtil().gotoPage(reference, "save", parameters);
        return gotoPage(reference);
    }

    /**
     * Create an event.
     *
     * @param calendarReference the reference of the calendar page
     * @param title the title of the event, which is also the name of its page
     * @param startDate the start date, in the {@code yyyy/MM/dd HH:mm} format, see {@link EventDates}
     * @param endDate the end date, in the same format
     */
    public static void createEvent(DocumentReference calendarReference, String title, String startDate,
        String endDate)
    {
        createEvent(calendarReference, title, startDate, endDate, null);
    }

    /**
     * Create an event.
     *
     * @param calendarReference the reference of the calendar page
     * @param title the title of the event, which is also the name of its page
     * @param startDate the start date, in the {@code yyyy/MM/dd HH:mm} format, see {@link EventDates}
     * @param endDate the end date, in the same format
     * @param description the description of the event, or {@code null} for none
     */
    public static void createEvent(DocumentReference calendarReference, String title, String startDate,
        String endDate, String description)
    {
        // Like the event dialog does.
        DocumentReference eventReference =
            new DocumentReference("WebHome", new SpaceReference(title, calendarReference.getLastSpaceReference()));
        Map<String, String> parameters = new HashMap<>();
        parameters.put(TEMPLATE, "MoccaCalendar.MoccaCalendarEventTemplate");
        parameters.put(TITLE, title);
        parameters.put(EVENT_FIELD_PREFIX + TITLE, title);
        parameters.put(EVENT_FIELD_PREFIX + "startDate", startDate);
        parameters.put(EVENT_FIELD_PREFIX + "endDate", endDate);
        if (description != null) {
            parameters.put(EVENT_FIELD_PREFIX + "description", description);
        }
        getUtil().gotoPage(eventReference, "save", parameters);
    }

    /**
     * Asks the server to move an event, like dragging the event in a calendar does, but whether or not the calendar lets
     * the current user drag it: e.g. to check that the server refuses what the calendar doesn't offer. Nothing tells
     * whether the event was moved: check the event afterwards.
     *
     * @param eventReference the reference of the event page
     * @param start the new start of the event
     * @param end the new end of the event
     */
    public static void requestEventMove(DocumentReference eventReference, LocalDateTime start, LocalDateTime end)
    {
        String parameters = String.format("page=%s&isResize=0&delta=0&startDate=%s&endDate=%s&allDay=",
            URLEncoder.encode(getUtil().serializeReference(eventReference), StandardCharsets.UTF_8),
            start.format(UPDATE_DATE), end.format(UPDATE_DATE));
        // From the browser, to use the session of the user.
        getUtil().getDriver().executeAsyncScript("const done = arguments[arguments.length - 1];"
            + "fetch(arguments[0], {method: 'POST', body: new URLSearchParams({form_token: arguments[1]})})"
            + "  .then(() => done(), () => done());",
            getUtil().getURL(UPDATE_SERVICE, "get", parameters), getUtil().getSecretToken());
    }

    /**
     * @return the calendar displayed in the page
     */
    public CalendarElement getCalendar()
    {
        return new CalendarElement();
    }

    /**
     * @param label the label of a calendar property, as displayed in the page (e.g. "Display the event author")
     * @return the value displayed for the given property
     */
    public String getPropertyValue(String label)
    {
        return EventPage.getFieldValue(getDriver().findElement(By.id("xwikicontent")), label);
    }

    /**
     * @return {@code true} if the page offers to turn the calendar macro into a dedicated calendar page
     */
    public boolean canAddCalendarObject()
    {
        return getDriver().hasElementWithoutWaiting(ADD_CALENDAR_OBJECT);
    }

    /**
     * Turns the page using the calendar macro into a dedicated calendar page.
     *
     * @return the reloaded page
     */
    public CalendarPage clickAddCalendarObject()
    {
        getDriver().addPageNotYetReloadedMarker();
        getDriver().findElement(ADD_CALENDAR_OBJECT).click();
        getDriver().waitUntilPageIsReloaded();
        return new CalendarPage();
    }
}
