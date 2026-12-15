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
import java.util.Date;
import java.util.List;

import javax.inject.Named;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.joda.time.DateTime;
import org.xwiki.component.annotation.Component;
import org.xwiki.contrib.moccacalendar.EventInstance;

import com.xpn.xwiki.doc.XWikiDocument;

/**
 * A generator for monthly events that take place on a specific day.
 *
 * @version $Id: $
 * @since 2.16
 */
@Component
@Singleton
@Named("monthlySpecific")
public class MonthlySpecificEventGenerator extends AbstractRecurrentEventGenerator
{
    /**
     * Increment the calendar by one month, to a specific day.
     */
    protected void incrementCalendarByOnePeriod(Calendar cal, int... occurrence)
    {
        int originalDayOfWeek = cal.get(Calendar.DAY_OF_WEEK);

        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.add(Calendar.MONTH, 1);
        int nextMonth = cal.get(Calendar.MONTH);

        int weekdayCount = 0;
        int lastOccurrenceDay = 1;
        while (cal.get(Calendar.MONTH) == nextMonth) {
            if (cal.get(Calendar.DAY_OF_WEEK) == originalDayOfWeek) {
                lastOccurrenceDay = cal.get(Calendar.DAY_OF_MONTH);
                weekdayCount++;
                if (weekdayCount == occurrence[0]) {
                    return;
                }
            }
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }

        cal.add(Calendar.DAY_OF_MONTH, -1);
        cal.set(Calendar.DAY_OF_MONTH, lastOccurrenceDay);
    }

    @Override
    protected void jumpToFirstEventAfterDate(Calendar cal, final long duration, final Date dateFrom, int... pos)
    {
        int occurrence = getOccurrence(cal);
        Calendar start = (Calendar) cal.clone();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(dateFrom.getTime() - duration);
        int months = (target.get(Calendar.YEAR) - cal.get(Calendar.YEAR)) * 12 + target.get(Calendar.MONTH)
            - cal.get(Calendar.MONTH) - 1;
        if (months > 0) {
            // Go to the same day of the week in the month before the target: the instances of that month are all
            // before the target, and incrementing from there finds the occurrence of the following month.
            int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
            cal.set(Calendar.DAY_OF_MONTH, 1);
            cal.add(Calendar.MONTH, months);
            while (cal.get(Calendar.DAY_OF_WEEK) != dayOfWeek) {
                cal.add(Calendar.DAY_OF_MONTH, 1);
            }
        }
        // The first increment reaches the target's month; if its occurrence is still before the target, the next
        // month's always comes after it.
        for (int extra = 1; extra <= 2 && cal.getTimeInMillis() + duration < dateFrom.getTime(); extra++) {
            incrementCalendarByOnePeriod(cal, occurrence);
            resetTimeOfDay(cal, start);
        }
    }

    @Override
    protected List<EventInstance> createEventInstances(final XWikiDocument event, final Date startDate,
        final long duration, final Date dateFrom, final Date dateTo)
    {
        Calendar cal = Calendar.getInstance();
        cal.setTime(startDate);
        Calendar start = (Calendar) cal.clone();
        int occurrence = getOccurrence(cal);
        try {
            jumpToFirstEventAfterDate(cal, duration, dateFrom, occurrence);
        } catch (Exception e) {
            logger.warn("Error while computing first recurrent event occurrence for [{}]. Cause: [{}]", event,
                ExceptionUtils.getRootCauseMessage(e));
            return List.of();
        }
        List<EventInstance> eventInstances = new ArrayList<>();
        while (cal.getTime().compareTo(dateTo) <= 0) {
            EventInstance instance = new EventInstance();
            instance.setStartDate(new DateTime(cal.getTimeInMillis()));
            instance.setEndDate(new DateTime(cal.getTimeInMillis() + duration));

            eventInstances.add(instance);

            if (eventInstances.size() >= MAX_INSTANCES) {
                break;
            }

            incrementCalendarByOnePeriod(cal, occurrence);
            resetTimeOfDay(cal, start);
        }

        return eventInstances;
    }

    /**
     * Calculates the occurrence index of the day of the week for the date set in calendar.
     *
     * @param cal the {@link Calendar} instance representing the target date
     * @return the number of times the day of the week set in calendar occurred in the month
     */
    private int getOccurrence(Calendar cal)
    {
        int originalDayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        int originalDay = cal.get(Calendar.DAY_OF_MONTH);
        int originalMonth = cal.get(Calendar.MONTH);

        Calendar temp = (Calendar) cal.clone();
        temp.set(Calendar.DAY_OF_MONTH, 1);
        int occurrence = 0;
        while (temp.get(Calendar.MONTH) == originalMonth && temp.get(Calendar.DAY_OF_MONTH) <= originalDay) {
            if (temp.get(Calendar.DAY_OF_WEEK) == originalDayOfWeek) {
                occurrence++;
            }
            temp.add(Calendar.DAY_OF_MONTH, 1);
        }
        return occurrence;
    }
}
