package io.github.stephenjoy98.common.changelog

import org.junit.Assert.assertEquals
import org.junit.Test

/** Reading a GitHub release's notes. */
class UpdateNotesTest {
    @Test
    fun `headings, bullets and paragraphs, without what isn't for people`() = assertEquals(
        listOf(
            NoteLine.Paragraph("Beta build: the newest changes before they go into a stable release."),
            NoteLine.Heading("0.1.1"),
            NoteLine.Heading("Changed"),
            NoteLine.Bullet("**Text boxes** have a background now, on every page."),
            NoteLine.Bullet("Another."),
        ),
        noteLines(
            "Beta build: the newest changes\nbefore they go into a stable release.\n\n## 0.1.1\n### Changed\n\n- **Text boxes** have a background\n" +
                "  now, on every page.\n- Another.\n\n---\n![Before](a.png)\n<!-- build: 123 -->",
        ),
    )

    @Test
    fun `bold is bold, links and code are words`() {
        val t = noteText("**Tilt it**: see [the notes](https://example.com) for `snowCap`")
        assertEquals("Tilt it: see the notes for snowCap", t.text)
        assertEquals(1, t.spanStyles.size)
        assertEquals("Tilt it", t.text.substring(t.spanStyles[0].start, t.spanStyles[0].end))
    }

    @Test
    fun `a lone mark makes nothing bold`() = assertEquals(0, noteText("2 ** 3").spanStyles.size)
}
