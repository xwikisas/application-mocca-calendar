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

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.joda.time.DateTime;
import org.xwiki.contrib.moccacalendar.EventInstance;

import com.xpn.xwiki.doc.XWikiDocument;

/**
 * Base class for events repeating every fixed number of days, weeks, months or years. Each instance is counted from
 * the start of the event instead of from the previous instance, so that neither a day of the month clamped in a
 * shorter month (e.g. January 31 + 1 month = February 28) nor a time of day moved by a DST change carries over to the
 * next instances.
 *
 * @version $Id: $
 * @since 2.22.1
 */
public abstract class AbstractFixedPeriodEventGenerator extends AbstractRecurrentEventGenerator
{
    private final int field;

    private final int amount;

    /**
     * @param field the {@link Calendar} field of the period of the events, e.g. {@link Calendar#MONTH}
     * @param amount the number of {@code field} units in the period of the events
     */
    protected AbstractFixedPeriodEventGenerator(int field, int amount)
    {
        this.field = field;
        this.amount = amount;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Not used to generate the instances: incrementing from one instance to the next would carry over a day of the
     * month clamped in a shorter month (e.g. January 31, February 28, March 28), so
     * {@link #createEventInstances(XWikiDocument, Date, long, Date, Date)} counts each instance from the start of the
     * event instead.
     */
    @Override
    protected void incrementCalendarByOnePeriod(Calendar cal, int... pos)
    {
        cal.add(this.field, this.amount);
    }

    @Override
    protected List<EventInstance> createEventInstances(final XWikiDocument event, final Date startDate,
        final long duration, final Date dateFrom, final Date dateTo)
    {
        try {
            return computeEventInstances(event, startDate, duration, dateFrom, dateTo);
        } catch (ArithmeticException e) {
            // Instances too far from the start of the event, e.g. a view near the end of time.
            logger.warn("Error while computing the recurrent event instances for [{}]. Cause: [{}]", event,
                ExceptionUtils.getRootCauseMessage(e));
            return List.of();
        }
    }

    private List<EventInstance> computeEventInstances(final XWikiDocument event, final Date startDate,
        final long duration, final Date dateFrom, final Date dateTo)
    {
        Calendar start = Calendar.getInstance();
        start.setTime(startDate);
        List<EventInstance> eventInstances = new ArrayList<>();
        long periods = countPeriodsToFirstEventAfterDate(start, this.field, this.amount, duration, dateFrom);
        Calendar cal = getInstanceStart(start, this.field, this.amount, periods);
        while (cal.getTime().compareTo(dateTo) <= 0) {
            EventInstance instance = new EventInstance();
            instance.setStartDate(new DateTime(cal.getTimeInMillis()));
            instance.setEndDate(new DateTime(cal.getTimeInMillis() + duration));

            eventInstances.add(instance);

            if (eventInstances.size() >= MAX_INSTANCES) {
                logger.info("maximal number of events generated for [{}]; stopping", event);
                break;
            }

            cal = getInstanceStart(start, this.field, this.amount, ++periods);
        }

        return eventInstances;
    }
}
