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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.xwiki.contrib.moccacalendar.EventInstance;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.stability.Unstable;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xpn.xwiki.objects.BaseObject;

/**
 * Some internal helper methods that did not fit in elsewhere. Do not expect
 * these helpers or the complete class to form a stable API; they might go away sooner or later.
 *
 * @version $Id: $
 * @since 2.7
 */
@Unstable
public final class Utils
{

    /*
     * the hard wired guess of the duration of an event where the end date is missing.
     */
    private static final int EVENT_DURATION_MIN = 30;

    private static final String PARAGRAPH = "p";

    private static final List<String> PREVIEW_TEXT_BLOCKS = List.of(PARAGRAPH, "ul", "ol");

    private static final List<String> PREVIEW_IMAGE_BLOCKS = List.of(PARAGRAPH, "figure");

    private static final String IMAGE = "img";

    private static final int PREVIEW_MAX_IMAGES = 2;

    /**
     * The embedded content other than images, which can't be shown in the preview.
     */
    private static final String EMBEDDED_CONTENT = "iframe, video, audio, object, embed, svg, canvas";

    /**
     * Marks the kept paragraph or list in the preview, so that the line limit of the preview applies to it.
     */
    private static final String PREVIEW_TEXT_CLASS = "moccacal-description-text";

    private Utils()
    {
        // no instances, please
    }

    /**
     * Return the end date for the given object.
     * This uses default values to determine the names of the start and end date properties.
     *
     * @param eventData the object describing the data.
     *            should have a 'startDate' and optional 'allDay' and  'endDate' property.
     * @return the end date of the event
     * @see EventConstants
     * @see Utils#fetchOrGuessEndDate(BaseObject, String, String, String)
     */
    public static Date fetchOrGuessEndDate(BaseObject eventData)
    {
        return fetchOrGuessEndDate(eventData, EventConstants.PROPERTY_STARTDATE_NAME,
            EventConstants.PROPERTY_ENDDATE_NAME, EventConstants.PROPERTY_ALLDAY_NAME);
    }

    /**
     * Return the end date of the event (or event modification).
     * This either gets the date from the &quot;endDate&quot; property
     * or calculates it from the &quot;startDate&quot; property
     *
     * @param eventData the object describing the event
     * @param startDateName the name of the start date property
     * @param endDateName the name of the start date property
     * @param allDayName the name of the all day flag, can be null
     * @return the stored or guessed end date
     * @see Utils#guessEndDate(Date, boolean)
     */
    public static Date fetchOrGuessEndDate(BaseObject eventData, String startDateName, String endDateName,
        String allDayName)
    {
        Date endDate = eventData.getDateValue(endDateName);
        if (endDate == null) {
            final boolean allDay = (allDayName != null) && (eventData.getIntValue(allDayName) == 1);
            final Date startDate = eventData.getDateValue(startDateName);
            endDate = guessEndDate(startDate, allDay);
        }

        return endDate;
    }

    /**
     * Guess the end date of an event, given a start date.
     *
     * @param startDate the start date of the event.
     * @param allDay flag, if the event lasts all day.
     * @return the end date of the event
     */
    public static Date guessEndDate(Date startDate, boolean allDay)
    {
        Date endDate;
        if (allDay) {
            // if we have an all day event, then the hours and minutes, etc. are irrelevant.
            // assume the event lasts one day by setting the (inclusive) end date to the
            // start date
            endDate = new Date(startDate.getTime());
        } else {
            // FIXME: hardwired default event duration of 30 minutes.
            endDate = new Date(startDate.getTime() + EVENT_DURATION_MIN * 60 * 1000L);
        }
        return endDate;
    }

    /**
     * fill the description of the event instance from the value in the given base object.
     * The base object should either be a MoccaCalendarEvent or a MoccaCalendarEventModification.
     *
     * @param eventData the xwiki object to get the information from
     * @param descriptionPropertyName then name of the property storing the description
     * @param context the current context
     * @param event the event instance whose description will be set
     */
    public static void fillDescription(BaseObject eventData, String descriptionPropertyName, XWikiContext context,
        EventInstance event)
    {
        XWikiDocument eventDoc = eventData.getOwnerDocument();
        String idString = eventDoc.getSyntax().toIdString();
        String description = eventData.getStringValue(descriptionPropertyName);
        // Execute the description in a restricted context, with the rights of the user who last saved the object data
        // (the effective metadata author), since that user is not necessarily the one who wrote the description.
        // Clone the document to avoid changing the cached instance.
        XWikiDocument secureDoc = eventDoc.clone();
        secureDoc.getAuthors().setContentAuthor(eventDoc.getAuthors().getEffectiveMetadataAuthor());
        event.setDescription(eventDoc.getRenderedContent(description, idString, Syntax.PLAIN_1_0.toIdString(), true,
            secureDoc, context));
        event.setDescriptionHtml(eventDoc.getRenderedContent(description, idString, Syntax.HTML_5_0.toIdString(),
            true, secureDoc, context));
    }

    /**
     * Shortens a rendered event description for a preview: keeps its first paragraph or list, whichever comes first,
     * and the first {@value #PREVIEW_MAX_IMAGES} images of the description, taken from that paragraph or list and from
     * the other paragraphs and figures. The kept content stays in the order of the description; everything else is
     * left out. Text and images that are not inside a block are handled as if they were in a paragraph, and blocks
     * without text (white space only), images or other embedded content are ignored (e.g. empty lines). The kept
     * paragraph or list is marked with the {@value #PREVIEW_TEXT_CLASS} class.
     *
     * @param descriptionHtml the description rendered as HTML
     * @return the preview HTML under the {@code html} key, and under the {@code truncated} key whether some content was
     *     left out
     * @since 2.23.0
     */
    public static Map<String, Object> getDescriptionPreview(String descriptionHtml)
    {
        Document html = Jsoup.parseBodyFragment(StringUtils.defaultString(descriptionHtml));
        html.outputSettings().prettyPrint(false);
        wrapInlineContent(html.body());

        StringBuilder preview = new StringBuilder();
        // The kept images of the paragraphs and figures, waiting to be added to the preview in their own paragraph.
        List<Element> pendingImages = new ArrayList<>();
        boolean textBlockFound = false;
        boolean truncated = false;
        int remainingImages = PREVIEW_MAX_IMAGES;
        for (Element block : html.body().children()) {
            if (isEmpty(block)) {
                continue;
            }
            if (!textBlockFound && PREVIEW_TEXT_BLOCKS.contains(block.tagName()) && hasVisibleText(block)) {
                textBlockFound = true;
                // The images found so far come before the first paragraph or list.
                appendImages(preview, pendingImages);
                int blockImages = removeImagesOverLimit(block, remainingImages);
                truncated |= blockImages > remainingImages;
                remainingImages -= Math.min(blockImages, remainingImages);
                preview.append(block.addClass(PREVIEW_TEXT_CLASS).outerHtml());
            } else {
                // Everything else is left out, except the images of paragraphs and figures.
                truncated |= hasContentOtherThanImages(block);
                if (PREVIEW_IMAGE_BLOCKS.contains(block.tagName())) {
                    int pendingBefore = pendingImages.size();
                    truncated |= collectImages(block, remainingImages, pendingImages);
                    remainingImages -= pendingImages.size() - pendingBefore;
                }
            }
            if (textBlockFound && remainingImages == 0 && truncated) {
                // Nothing else can be added to the preview.
                break;
            }
        }
        appendImages(preview, pendingImages);

        return Map.of("html", preview.toString(), "truncated", truncated);
    }

    /**
     * @param element an element of the description
     * @return whether the element has some text that is not white space (including non-breaking spaces)
     */
    private static boolean hasVisibleText(Element element)
    {
        return !StringUtils.isBlank(StringUtils.replaceChars(element.text(), '\u00A0', ' '));
    }

    /**
     * @param block a block of the description
     * @return whether the block shows nothing: no text, no image and no other embedded content (e.g. an empty line)
     */
    private static boolean isEmpty(Element block)
    {
        return !hasVisibleText(block) && block.selectFirst(IMAGE + ", " + EMBEDDED_CONTENT) == null;
    }

    /**
     * @param block a block of the description, other than the kept paragraph or list
     * @return whether the block has some content that can't be kept in the preview, i.e. anything but the images of
     *     paragraphs and figures
     */
    private static boolean hasContentOtherThanImages(Element block)
    {
        return !PREVIEW_IMAGE_BLOCKS.contains(block.tagName()) || hasVisibleText(block)
            || block.selectFirst(EMBEDDED_CONTENT) != null;
    }

    /**
     * Wraps the text and the inline elements that are directly in the given element (e.g. a description that is just
     * some text) in paragraphs, so that they are handled like the other blocks.
     *
     * @param element the element whose content to wrap
     */
    private static void wrapInlineContent(Element element)
    {
        Element paragraph = null;
        for (Node node : new ArrayList<>(element.childNodes())) {
            if (node instanceof TextNode || (node instanceof Element && !((Element) node).isBlock())) {
                if (paragraph == null) {
                    if (node instanceof TextNode && ((TextNode) node).isBlank()) {
                        // Leave the white space between blocks alone.
                        continue;
                    }
                    paragraph = new Element(PARAGRAPH);
                    node.before(paragraph);
                }
                paragraph.appendChild(node);
            } else if (node instanceof Element) {
                paragraph = null;
            }
        }
    }

    /**
     * Removes from the given block the images that come after the first ones, so that it keeps at most the given
     * number of images.
     *
     * @param block the block to remove the images from
     * @param limit the maximum number of images to keep
     * @return the number of images the block had before
     */
    private static int removeImagesOverLimit(Element block, int limit)
    {
        Elements images = block.select(IMAGE);
        if (images.size() > limit) {
            images.subList(limit, images.size()).forEach(Element::remove);
        }
        return images.size();
    }

    /**
     * Adds the first images of the given block to the kept images, without going over the given limit.
     *
     * @param block the block to take the images from
     * @param limit the maximum number of images to take
     * @param keptImages the list to add the taken images to
     * @return whether some images of the block were left out
     */
    private static boolean collectImages(Element block, int limit, List<Element> keptImages)
    {
        if (limit == 0) {
            // No need to look for all the images: the first one is enough to know that some are left out.
            return block.selectFirst(IMAGE) != null;
        }
        Elements images = block.select(IMAGE);
        keptImages.addAll(images.subList(0, Math.min(limit, images.size())));
        return images.size() > limit;
    }

    /**
     * Appends the given images to the preview, in their own paragraph, then forgets them.
     *
     * @param preview the preview being built
     * @param images the images to append; the list is emptied
     */
    private static void appendImages(StringBuilder preview, List<Element> images)
    {
        if (!images.isEmpty()) {
            preview.append("<p>").append(images.stream().map(Element::outerHtml).collect(Collectors.joining()))
                .append("</p>");
            images.clear();
        }
    }
}
