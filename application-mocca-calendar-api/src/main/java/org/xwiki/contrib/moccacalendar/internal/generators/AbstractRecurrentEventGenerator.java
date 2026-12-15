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
package org.xwiki.contrib.moccacalendar.internal.generators;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.inject.Inject;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.joda.time.DateTime;
import org.slf4j.Logger;
import org.xwiki.contrib.moccacalendar.EventInstance;
import org.xwiki.contrib.moccacalendar.RecurrentEventGenerator;
import org.xwiki.contrib.moccacalendar.internal.EventConstants;
import org.xwiki.contrib.moccacalendar.internal.Utils;

import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

/**
 * Base class to create recurrent events if the frequency is sufficient regular allow this.
 * Concrete subclasses must implement the {@link #incrementCalendarByOnePeriod(Calendar, int...)} method.
 *
 * @version $Id: $
 * @since 2.7
 */
public abstract class AbstractRecurrentEventGenerator implements RecurrentEventGenerator
{

    /**
     * a limit for the maximum of generated instance.
     * this is mainly used to avoid crashes due to a runaway generator.
     */
    protected static final int MAX_INSTANCES = 1000;

    /**
     * A limit for how many event instances to generate to reach the requested calendar view. Used to avoid excessive
     * computation of unrealistic calendar views (e.g. viewing events starting in year 2300) 100.000 daily events ~= 273
     * years
     */
    protected static final int MAX_SKIPPED_INSTANCES = 100_000;

    @Inject
    protected Logger logger;

    /**
     * increment the calendar by the period of the event.
     * E.g. in case of weekly events increment it by one week.
     * @param cal the calendar to increment; should never be null
     */
    protected abstract void incrementCalendarByOnePeriod(Calendar cal, int... pos);
    
    /**
     * generate a list of event instances for the given date range
     * by incrementing the calendar from the start date until it has covered
     * the complete date range.
     * @see {@link RecurrentEventGenerator#generate(XWikiDocument, Date, Date)}
     */
    @Override
    public List<EventInstance> generate(final XWikiDocument event, final Date dateFrom, final Date dateTo)
    {
        BaseObject eventData = event
            .getXObject(event.resolveClassReference(EventConstants.MOCCA_CALENDAR_EVENT_CLASS_NAME));
        BaseObject eventRecData = event
            .getXObject(event.resolveClassReference(EventConstants.MOCCA_CALENDAR_EVENT_RECURRENCY_CLASS_NAME));
    
        Date startDate = eventData.getDateValue(EventConstants.PROPERTY_STARTDATE_NAME);
        Date endDate = eventData.getDateValue(EventConstants.PROPERTY_ENDDATE_NAME);
        final boolean allDay = eventData.getIntValue(EventConstants.PROPERTY_ALLDAY_NAME) == 1;
        if (allDay) {
            // we need to cut out the start time:
            Calendar cal = Calendar.getInstance();
            cal.setTime(startDate);
            cal.set(Calendar.MILLISECOND, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.HOUR_OF_DAY, 0);
            startDate = cal.getTime();
        }
        if (endDate == null) {
            endDate = Utils.guessEndDate(startDate, allDay);
        }
        final long duration = endDate.getTime() - startDate.getTime();
    
        Date firstInstance = eventRecData.getDateValue(EventConstants.PROPERTY_FIRSTINSTANCE_NAME);
        Date lastInstance = eventRecData.getDateValue(EventConstants.PROPERTY_LASTINSTANCE_NAME);
    
        Date actualDateFrom = dateFrom;
        if (firstInstance != null && firstInstance.after(dateFrom)) {
            actualDateFrom = firstInstance;
        }
        Date actualDateTo = dateTo;
        // FIXME: this is likely not to be correct
        if (lastInstance != null && lastInstance.before(dateTo)) {
            actualDateTo = lastInstance;
        }
    
        if (dateTo.before(actualDateFrom)) {
            return Collections.emptyList();
        }
    
        return createEventInstances(event, startDate, duration, actualDateFrom, actualDateTo);
    }

    /**
     * Implementation helper for {@link #jumpToFirstEventAfterDate(Calendar, long, Date)} for events repeating
     * every {@code amount} {@code field}s.
     *
     * @param cal the calendar, set to the start of the first instance of the event
     * @param field the {@link Calendar} field of the period of the event, e.g. {@link Calendar#WEEK_OF_YEAR}
     * @param amount the number of {@code field} units in the period of the event
     * @param duration the duration of an instance in milliseconds
     * @param dateFrom the date at or after which the instance should end
     */
    protected static void jumpByWholePeriods(Calendar cal, int field, int amount, long duration, Date dateFrom)
    {
        long periods = countPeriodsToFirstEventAfterDate(cal, field, amount, duration, dateFrom);
        cal.setTime(getInstanceStart(cal, field, amount, periods).getTime());
    }

    /**
     * Count the periods between the start of an event repeating every {@code amount} {@code field}s and the start of
     * its first instance ending at or after {@code dateFrom}.
     *
     * @param start the start of the first instance of the event
     * @param field the {@link Calendar} field of the period of the event, e.g. {@link Calendar#MONTH}
     * @param amount the number of {@code field} units in the period of the event
     * @param duration the duration of an instance in milliseconds
     * @param dateFrom the date at or after which the instance should end
     * @return the number of periods to add to {@code start}
     */
    protected static long countPeriodsToFirstEventAfterDate(Calendar start, int field, int amount, long duration,
        Date dateFrom)
    {
        Calendar target = (Calendar) start.clone();
        target.setTimeInMillis(dateFrom.getTime() - duration);
        // The whole periods between the start and the target, minus one so that neither a clamped day of the month nor
        // a DST change can make it go past the first instance. The loop then only needs a few increments.
        long periods = Math.max(unitsBetween(start, target, field) / amount - 1, 0);
        while (getInstanceStart(start, field, amount, periods).before(target)) {
            periods++;
        }
        return periods;
    }

    /**
     * Compute an instance of an event by adding whole periods to its start, instead of incrementing the previous
     * instance, so that neither a day of the month clamped in a shorter month (e.g. January 31 + 1 month = February
     * 28) nor a time of day moved by a DST change carries over to the next instances.
     *
     * @param start the start of the first instance of the event
     * @param field the {@link Calendar} field of the period of the event, e.g. {@link Calendar#MONTH}
     * @param amount the number of {@code field} units in the period of the event
     * @param periods the number of periods to add to {@code start}
     * @return the start of the instance
     * @throws ArithmeticException if the instance is too far from the start
     */
    protected static Calendar getInstanceStart(Calendar start, int field, int amount, long periods)
    {
        Calendar cal = (Calendar) start.clone();
        cal.add(field, Math.toIntExact(periods * amount));
        resetTimeOfDay(cal, start);
        return cal;
    }

    private static long unitsBetween(Calendar start, Calendar end, int field)
    {
        long months = (end.get(Calendar.YEAR) - start.get(Calendar.YEAR)) * 12L + end.get(Calendar.MONTH)
            - start.get(Calendar.MONTH);
        long days = (end.getTimeInMillis() - start.getTimeInMillis()) / TimeUnit.DAYS.toMillis(1);
        switch (field) {
            case Calendar.YEAR:
                return months / 12;
            case Calendar.MONTH:
                return months;
            case Calendar.WEEK_OF_YEAR:
                return days / 7;
            default:
                return days;
        }
    }

    /**
     * Set the time of day of the calendar back to the one of the start of the event. Moving a calendar through the hour
     * skipped when DST starts shifts its time, and the shift would otherwise carry over to the next instances.
     *
     * @param cal the calendar to fix
     * @param start the start of the event
     */
    protected static void resetTimeOfDay(Calendar cal, Calendar start)
    {
        // Only the fields that changed: setting the same time again would move an instance in the hour repeated when
        // DST ends from its first occurrence (summer time) to its second one.
        for (int field : new int[] { Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND }) {
            if (cal.get(field) != start.get(field)) {
                cal.set(field, start.get(field));
            }
        }
    }

    // separate helper method to actually create the events
    // to keep checkstyle from complaining
    protected List<EventInstance> createEventInstances(final XWikiDocument event, final Date startDate,
        final long duration, final Date dateFrom, final Date dateTo)
    {
        Calendar cal = Calendar.getInstance();
    
        cal.setTime(startDate);
        Calendar start = (Calendar) cal.clone();

        try {
            jumpToFirstEventAfterDate(cal, duration, dateFrom);
        } catch (Exception e) {
            logger.warn("Error while computing first recurrent event occurrence for [{}]. Cause: [{}]", event,
                ExceptionUtils.getRootCauseMessage(e));
            return List.of();
        }

        List<EventInstance> eventInstances = new ArrayList<>();
        // FIXME: isn't it endDate instead of the start date that should be after dateFrom instead ?
        while (cal.getTime().compareTo(dateTo) <= 0) {
            EventInstance instance = new EventInstance();
            instance.setStartDate(new DateTime(cal.getTimeInMillis()));
            instance.setEndDate(new DateTime(cal.getTimeInMillis() + duration));
    
            eventInstances.add(instance);
    
            if (eventInstances.size() >= MAX_INSTANCES) {
                logger.info("maximal number of events generated for [{}]; stopping", event);
                break;
            }

            incrementCalendarByOnePeriod(cal);
            resetTimeOfDay(cal, start);
        }
    
        return eventInstances;
    }

    /**
     * Move the calendar from the start of the first instance of the recurrent event to the start of the first instance
     * ending at or after {@code dateFrom}. This implementation increments it one period at a time; subclasses should
     * override it to jump there directly.
     *
     * @param cal the calendar, set to the start of the first instance of the event
     * @param duration the duration of an instance in milliseconds
     * @param dateFrom the date at or after which the instance should end
     * @param pos optional generator-specific values passed on to
     *     {@link #incrementCalendarByOnePeriod(Calendar, int...)} (e.g. the occurrence of the weekday in the month for
     *     monthly specific events)
     * @throws Exception if something went wrong while jumping to the event (e.g. the recurrent event starting too
     *     far in the past.
     */
    protected void jumpToFirstEventAfterDate(Calendar cal, final long duration, final Date dateFrom, int... pos)
        throws Exception
    {
        Calendar start = (Calendar) cal.clone();
        int i = 0;
        // stupid, inefficient, but should work
        while (cal.getTimeInMillis() + duration < dateFrom.getTime()) {
            incrementCalendarByOnePeriod(cal);
            resetTimeOfDay(cal, start);
            i += 1;
            if (i > MAX_SKIPPED_INSTANCES) {
                throw new Exception("Event recurrence limit reached.");
            }
        }
    }
}
