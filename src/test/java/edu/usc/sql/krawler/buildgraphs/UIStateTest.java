package edu.usc.sql.krawler.buildgraphs;

import edu.usc.sql.krawler.core.Results;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class UIStateTest {

    @Test
    void sameControlsOnDifferentPagesAreDifferentStates() {
        UIState firstPage = new UIState(
                Collections.singleton("/html/body/button"),
                "https://example.com/first"
        );
        UIState secondPage = new UIState(
                Collections.singleton("/html/body/button"),
                "https://example.com/second"
        );

        assertNotEquals(firstPage, secondPage);
    }

    @Test
    void repeatedPageAndControlsReuseStateId() {
        Results.resetForNewCrawl();
        UIState first = new UIState(
                Collections.singleton("/html/body/button"),
                "https://example.com/first/../home"
        );
        UIState repeated = new UIState(
                Collections.singleton("/html/body/button"),
                "https://example.com/home"
        );
        UIState differentPage = new UIState(
                Collections.singleton("/html/body/button"),
                "https://example.com/other"
        );

        assertEquals(0, Results.getUniqueUniversalStateID(first));
        assertEquals(0, Results.getUniqueUniversalStateID(repeated));
        assertEquals(1, Results.getUniqueUniversalStateID(differentPage));
    }

    @Test
    void nodeNamesAreScopedToTheirPageUrl() {
        Results.resetForNewCrawl();
        String xpath = "/html/body/a";
        Results.recordNodeName("https://example.com/first", xpath, "First page link");
        Results.recordNodeName("https://example.com/second", xpath, "Second page link");

        assertEquals("First page link", Results.getNodeName("https://example.com/first", xpath));
        assertEquals("Second page link", Results.getNodeName("https://example.com/second", xpath));
    }
}
