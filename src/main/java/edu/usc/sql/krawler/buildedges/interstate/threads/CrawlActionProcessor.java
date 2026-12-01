package edu.usc.sql.krawler.buildedges.interstate.threads;

import edu.usc.sql.krawler.buildedges.interstate.CrawlActionMutationResult;
import edu.usc.sql.krawler.buildedges.CrawlAction;
import edu.usc.sql.krawler.buildedges.interstate.utils.CrawlExceptions;
import edu.usc.sql.krawler.buildgraphs.CrawlTraceToState;
import edu.usc.sql.krawler.buildgraphs.UIState;
import edu.usc.sql.krawler.buildnodes.ExtractNodesJavaScript;
import edu.usc.sql.krawler.buildnodes.GetPageEntryElement;
import edu.usc.sql.krawler.interaction.KeyStrokeExecutor;
import edu.usc.sql.krawler.core.*;
import edu.usc.sql.krawler.utilities.CheckIfExteralLink;
import edu.usc.sql.krawler.utilities.Utils;
import edu.usc.sql.krawler.utilities.Pair;
import edu.usc.sql.krawler.webproxy.GetTestSubjects;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class CrawlActionProcessor  implements Runnable {


    public CrawlAction actionToCrawl;
    //public CrawlActionMutationResult crawlActionMutationResult;
    CrawlActionProcessorPool pool;


    public CrawlActionProcessor(CrawlAction actionsToCrawl, CrawlActionProcessorPool pool) {
        this.actionToCrawl = actionsToCrawl;
        //this.crawlActionMutationResult = null;
        this.pool = pool;
    }

    @Override
    public void run() {
        String subjectName = actionToCrawl.getSubjectName();
        List<Pair<String, String>> crawlTrace = actionToCrawl.getCrawlTrace();
        String elementXpath = actionToCrawl.getElementXpath();
        String action = actionToCrawl.getAction();

        System.out.println(/*element.getXpath()*/elementXpath + "---" + action);
//        GetTestSubjects gs = new GetTestSubjects(subjectName, Config.getProxyPort(), false);//
        GetTestSubjects gs = new GetTestSubjects(subjectName, pool.getProxyPort(), false);
        try {
            WebDriver refDriver = gs.getRefDriver();
            Utils.waitForPageLoad(refDriver, 20);

            try {
                CrawlTraceToState.crawlToState(refDriver, crawlTrace);
            } catch (Exception e) {
                System.err.println("Failed to replay crawl trace before action: " + elementXpath);
                e.printStackTrace();
                return;
            }

            ExtractNodesJavaScript extractNodes = new ExtractNodesJavaScript(refDriver);
            extractNodes.process();
            Set<String> stateBeforeAction = extractNodes.getNodesXpaths();
            String urlBeforeExecutingPhi = refDriver.getCurrentUrl();

            WebElement element = refDriver.findElement(By.xpath(elementXpath));
            if (CrawlExceptions.isNotToExecuteAction(element, action, pool.getUrl())) {
                System.out.println("Skipping external or new-tab action: " + elementXpath + "---" + action);
                return;
            }

            try {
                KeyStrokeExecutor.sendKey(action, element);
            } catch (Exception e) {
                System.err.println("Failed to execute keyboard action: " + elementXpath + "---" + action);
                e.printStackTrace();
                return;
            }

            Utils.waitForResourceLoad(5);
            String urlAfterExecutingPhi = refDriver.getCurrentUrl();
            boolean pageUrlChanged = !UIState.normalizePageUrl(urlBeforeExecutingPhi)
                    .equals(UIState.normalizePageUrl(urlAfterExecutingPhi));

            if (pageUrlChanged) {
                if (!isWithinStartingHost(urlAfterExecutingPhi)) {
                    System.out.println("Skipping navigation outside the starting host: " + urlAfterExecutingPhi);
                    return;
                }
                Utils.waitForPageLoad(refDriver, 20);
                urlAfterExecutingPhi = refDriver.getCurrentUrl();
                if (!isWithinStartingHost(urlAfterExecutingPhi)) {
                    System.out.println("Skipping redirect outside the starting host: " + urlAfterExecutingPhi);
                    return;
                }
            } else if (Utils.isPageUnloaded(refDriver)) {
                System.out.println("Page unloaded without changing URL; skipping action result.");
                return;
            }

            GetPageEntryElement getEntry = new GetPageEntryElement(refDriver);
            getEntry.process();

            ExtractNodesJavaScript extractNodesAfterAction = new ExtractNodesJavaScript(refDriver);
            extractNodesAfterAction.process();
            Set<String> resultingStateAfterAction = extractNodesAfterAction.getNodesXpaths();
            UIState stateBefore = new UIState(stateBeforeAction, urlBeforeExecutingPhi);
            UIState resultingState = new UIState(resultingStateAfterAction, urlAfterExecutingPhi);

            if (stateBefore.equals(resultingState)) {
                System.out.println("Keyboard action did not produce a new UI state.");
                return;
            }

            resultingState.setParentStateID(actionToCrawl.getOriginStateOfCrawl().getStateID());
            resultingState.setStateID(Results.getUniqueUniversalStateID(resultingState));
            resultingState.setV_entry_xpath(getEntry.getV_entry_xpath());
            resultingState.setV_entry_successor_xpath(getEntry.getV_entry_successor_xpath());

            List<Pair<String, String>> crawlTraceNew = new ArrayList<>(crawlTrace);
            crawlTraceNew.add(new Pair<>(elementXpath, action));
            resultingState.setCrawlTrace(crawlTraceNew);

            CrawlActionMutationResult result = new CrawlActionMutationResult(
                    subjectName,
                    crawlTrace,
                    elementXpath,
                    action,
                    resultingState
            );
            result.setOriginStateOfCrawl(actionToCrawl.getOriginStateOfCrawl());
            pool.addToCrawlActionMutationResult(result);
            Results.adddd(elementXpath + "---" + action + "---> -------different");
        } finally {
            gs.shutdownWebDriver();
        }
    }

    private boolean isWithinStartingHost(String targetUrl) {
        return (targetUrl.startsWith("http://") || targetUrl.startsWith("https://"))
                && !CheckIfExteralLink.isExternal(pool.getUrl(), targetUrl);
    }



}
