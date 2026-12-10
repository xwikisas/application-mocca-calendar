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

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link Utils}.
 *
 * @version $Id$
 */
class UtilsTest
{
    private static final String TEXT_CLASS = "class=\"moccacal-description-text\"";

    @Test
    void getDescriptionPreviewWithEmptyDescription()
    {
        assertPreview("", false, null);
        assertPreview("", false, "");
    }

    @Test
    void getDescriptionPreviewWithSingleParagraph()
    {
        assertPreview("<p " + TEXT_CLASS + ">Some <strong>text</strong></p>", false,
            "<p>Some <strong>text</strong></p>");
    }

    @Test
    void getDescriptionPreviewKeepsFirstTextBlockOnly()
    {
        assertPreview("<ul " + TEXT_CLASS + "><li>one</li></ul>", true,
            "<h2>Title</h2><ul><li>one</li></ul><p>other</p>");
    }

    @Test
    void getDescriptionPreviewKeepsImagesInDocumentOrder()
    {
        assertPreview("<p><img src=\"1\"></p><p " + TEXT_CLASS + ">text <img src=\"2\"></p>", true,
            "<p><img src=\"1\"></p><p>text <img src=\"2\"><img src=\"3\"></p>");
    }

    @Test
    void getDescriptionPreviewKeepsImagesAfterTextBlock()
    {
        assertPreview("<p " + TEXT_CLASS + ">text</p><p><img src=\"1\"><img src=\"2\"></p>", false,
            "<p>text</p><figure><img src=\"1\"></figure><p><img src=\"2\"></p>");
    }

    @Test
    void getDescriptionPreviewLeavesOutImagesOverLimit()
    {
        assertPreview("<p><img src=\"1\"><img src=\"2\"></p><p " + TEXT_CLASS + ">text </p>",
            true,
            "<p><img src=\"1\"><img src=\"2\"></p><p>text <img src=\"3\"></p><p><img src=\"4\"></p>");
    }

    @Test
    void getDescriptionPreviewWithEmptyParagraphAfterTextBlock()
    {
        assertPreview("<p " + TEXT_CLASS + ">text</p>", false, "<p>text</p><p></p>");
    }

    @Test
    void getDescriptionPreviewWithTextOutsideBlocks()
    {
        assertPreview("<p " + TEXT_CLASS + ">Some <em>text</em></p>", false, "Some <em>text</em>");
        assertPreview("<p " + TEXT_CLASS + ">first</p>", true, "first<div>second</div>");
    }

    @Test
    void getDescriptionPreviewWithImageOutsideBlocks()
    {
        assertPreview("<p><img src=\"1\"></p><p " + TEXT_CLASS + ">text</p>", false,
            "<img src=\"1\">\n<p>text</p>");
    }

    @Test
    void getDescriptionPreviewWithOnlyImages()
    {
        assertPreview("<p><img src=\"1\"><img src=\"2\"></p>", false,
            "<p><img src=\"1\"></p><figure><img src=\"2\"></figure>");
    }

    @Test
    void getDescriptionPreviewLeavesOutImagesOfOtherBlocks()
    {
        assertPreview("<p " + TEXT_CLASS + ">text</p>", true,
            "<p>text</p><div><img src=\"1\"></div>");
    }

    @Test
    void getDescriptionPreviewWithFigureCaption()
    {
        assertPreview("<p><img src=\"1\"></p>", true,
            "<figure><img src=\"1\"><figcaption>Caption</figcaption></figure>");
    }

    @Test
    void getDescriptionPreviewKeepsExistingClasses()
    {
        assertPreview("<p class=\"intro moccacal-description-text\">text</p>", false, "<p class=\"intro\">text</p>");
    }

    @Test
    void getDescriptionPreviewIgnoresEmptyBlocks()
    {
        // Empty lines are rendered as empty blocks, and the WYSIWYG editor can leave empty paragraphs at the end.
        assertPreview("<p " + TEXT_CLASS + ">text</p>", false,
            "<p>text</p><div class=\"wikimodel-emptyline\"></div><p><br></p><p>&nbsp;</p><div> </div>");
    }

    @Test
    void getDescriptionPreviewSkipsBlocksWithOnlyNonBreakingSpaces()
    {
        assertPreview("<p " + TEXT_CLASS + ">text</p>", false, "<p>&nbsp; &nbsp;</p><ul><li>&nbsp;</li></ul><p>text</p>");
    }

    @Test
    void getDescriptionPreviewLeavesOutEmbeddedContent()
    {
        assertPreview("<p " + TEXT_CLASS + ">text</p>", true, "<p>text</p><p><iframe src=\"video\"></iframe></p>");
        assertPreview("<p><img src=\"1\"></p>", true,
            "<figure><video src=\"video\"></video></figure><p><img src=\"1\"></p>");
    }

    @Test
    void getDescriptionPreviewKeepsEscaping()
    {
        assertPreview("<p " + TEXT_CLASS + ">1 &lt; 2 &amp; &lt;script&gt;alert(1)&lt;/script&gt; {{/html}}</p>"
            // The quote is enough to keep the attribute value in the attribute.
            + "<p><img src=\"image?a=1&amp;b=2\" alt=\"&quot;><script>\"></p>", false,
            "<p>1 &lt; 2 &amp; &lt;script&gt;alert(1)&lt;/script&gt; {{/html}}</p>"
            + "<p><img src=\"image?a=1&amp;b=2\" alt=\"&quot;&gt;&lt;script&gt;\"></p>");
    }

    private void assertPreview(String expectedHtml, boolean expectedTruncated, String descriptionHtml)
    {
        Map<String, Object> preview = Utils.getDescriptionPreview(descriptionHtml);
        assertEquals(expectedHtml, preview.get("html"));
        assertEquals(expectedTruncated, preview.get("truncated"));
    }
}
