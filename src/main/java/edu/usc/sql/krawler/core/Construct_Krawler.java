package edu.usc.sql.krawler.core;


import edu.usc.sql.krawler.buildedges.CrawlAction;
import edu.usc.sql.krawler.buildedges.SimpleBuildDirectional;
import edu.usc.sql.krawler.buildedges.interstate.CrawlActionMutationResult;
import edu.usc.sql.krawler.buildedges.interstate.threads.CrawlActionProcessorPool;
import edu.usc.sql.krawler.buildedges.intrastate.CrawlActionNonMutationResult;
import edu.usc.sql.krawler.buildedges.intrastate.threads.CrawlActionEdgeProcessorPool;
import edu.usc.sql.krawler.buildgraphs.GetCrawlActionsForUIState;
import edu.usc.sql.krawler.buildgraphs.UIState;
import edu.usc.sql.krawler.buildnodes.ExtractNodesJavaScript;
import edu.usc.sql.krawler.buildnodes.GetPageEntryElement;
import edu.usc.sql.krawler.graphs.UIGraph;
import edu.usc.sql.krawler.graphs.UIGraphEdge;
import edu.usc.sql.krawler.graphs.UIGraphNode;
import edu.usc.sql.krawler.graphs.UIGraphState;
import edu.usc.sql.krawler.utilities.Utils;
import edu.usc.sql.krawler.utilities.Pair;
import edu.usc.sql.krawler.webproxy.GetTestSubjects;
import lombok.NoArgsConstructor;
import org.openqa.selenium.WebDriver;

import java.util.*;

@NoArgsConstructor
public class Construct_Krawler {

  private static final int MAX_UI_STATES = 100;

  String subjectName;
  WebDriver refDriver;
  String url;
  int proxyPort;
  boolean injection;
  GetTestSubjects gs;
  String screenModalityType = "";
  int viewPort_x = 0;
  int viewPort_y = 0;
  int zoomPercentage = 0;

  //String[] keysToCrawl;
  Set<String> keysToCrawl;
  int numberOfConcurrentWebdrivers;

  public Construct_Krawler(GetTestSubjects gs, /*RunnerTracker coct,*/ String screenModalityType, int viewPort_x,
                           int viewPort_y, int zoomPercentage, Set<String> keysToCrawl, int numberOfConcurrentWebdrivers) {
    this.subjectName = gs.getSubjectName();
    this.refDriver = gs.getRefDriver();
    this.url = gs.getUrl();
    this.proxyPort = gs.getProxyPort();
    this.injection = gs.isInjection();
    this.gs = gs;
    this.screenModalityType = screenModalityType;
    this.viewPort_x = viewPort_x;
    this.viewPort_y = viewPort_y;
    this.zoomPercentage = zoomPercentage;

    this.keysToCrawl = keysToCrawl;
    this.numberOfConcurrentWebdrivers = numberOfConcurrentWebdrivers;
  }

  public Set<String> getInitialUIState(){
    ExtractNodesJavaScript extractNodes = new ExtractNodesJavaScript(refDriver);
    extractNodes.process();
    Set<String> nodesXpaths = extractNodes.getNodesXpaths();


//    Set<String> nodesXpaths2 = new HashSet<>();
//    for(String s : nodesXpaths){
//      if(s.equals("/html[1]/body[1]/main[1]/nav[2]/div[1]/button[1]")){
//        nodesXpaths2.add(s);
//      }
//    }
//    nodesXpaths = nodesXpaths2;



    System.out.println(nodesXpaths.size());

    return nodesXpaths;
  }

  public Set<CrawlAction> getCrawlActionsForState(UIState state){
    Set<CrawlAction> actions = new HashSet<>();
    for (String xpath : state.getNodesXpaths()) {
      for (String key : keysToCrawl) {
        if (!key.equalsIgnoreCase("ENTER") && !key.equalsIgnoreCase("SPACE")) {
          continue;
        }
        CrawlAction action = new CrawlAction(
                subjectName,
                0,
                state.getCrawlTrace(),
                xpath,
                key.toUpperCase(Locale.ROOT)
        );
        action.setOriginStateOfCrawl(state);
        actions.add(action);
      }
    }
    return actions;
  }

  public Set<CrawlActionMutationResult> getCrawlActionResults(Set<CrawlAction> actions){
    Set<CrawlActionMutationResult> results = new HashSet<>();
    if (actions.isEmpty()) {
      return results;
    }
    CrawlActionProcessorPool cappool =
            new CrawlActionProcessorPool(actions, numberOfConcurrentWebdrivers, url, proxyPort);
    cappool.start();
    if (cappool.isFinishedProcessing()) {
      results.addAll(cappool.getCrawlActionMutationResults());
    }
    return results;
  }

  private Set<UIState> processCrawlActionResults(Set<CrawlActionMutationResult> results){
    Set<UIState> newlyDiscoveredStates = new LinkedHashSet<>();
    boolean stateLimitReached = false;

    for (CrawlActionMutationResult result : results) {
      UIState resultingState = result.getResultingState();
      boolean isNewState = !Results.isVisitedState(resultingState);
      if (isNewState && Results.getVisitedStates().size() >= MAX_UI_STATES) {
        stateLimitReached = true;
        continue;
      }

      Results.addToVisitedStates(resultingState);
      if (isNewState) {
        newlyDiscoveredStates.add(resultingState);
      }

      UIState originalState = result.getOriginStateOfCrawl();
      Pair<Pair<Pair<String, String>, Integer>, Pair<String, String>> transition =
              new Pair<>(
                      new Pair<>(
                              new Pair<>(result.getElementXpath(), result.getAction()),
                              resultingState.getStateID()
                      ),
                      new Pair<>(resultingState.getV_entry_xpath(), resultingState.getV_entry_successor_xpath())
              );
      originalState.addToNextStateTransitionList(transition);
    }

    if (stateLimitReached) {
      System.out.println("Reached the maximum of " + MAX_UI_STATES
              + " UI states; additional new states were not added.");
    }
    return newlyDiscoveredStates;
  }

  public void process() {
    Results.resetForNewCrawl();
    Utils.waitForResourceLoad(1);



    GetPageEntryElement getEntry = new GetPageEntryElement(refDriver);
    getEntry.process();



    Set<String> nodesXpaths = getInitialUIState();
    UIState initialUIState = new UIState(nodesXpaths, refDriver.getCurrentUrl());
    initialUIState.setParentStateID(-1);
    initialUIState.setStateID(Results.getUniqueUniversalStateID(initialUIState));
    initialUIState.setCrawlTrace(new ArrayList<>());

    initialUIState.setV_entry_xpath(getEntry.getV_entry_xpath());
    initialUIState.setV_entry_successor_xpath(getEntry.getV_entry_successor_xpath());
//    initialUIState.setV_entry_successor_successor_xpath(getEntry.getV_entry_successor_successor_xpath());
//    initialUIState.setV_entry_successor_successor_successor_xpath(getEntry.getV_entry_successor_successor_successor_xpath());



    Results.addToVisitedStates(initialUIState);




/*
    Hop hop0 = new Hop(0);
    hop0.setHopCrawlAction(getInitialDeeperCrawlActions(initialUIState));


    Hop hopCurrent = hop0;



      Hop hopi = hopCurrent;
      // crawl the hop0 actions to get the crawl action results (those that caused a UI mutation, not page unload or same UI)
      Set<CrawlActionMutationResult> hopiCrawlActionMutationResult = getCrawlActionResults(hopi);

      hopi.setHopCrawlActionMutationResult(hopiCrawlActionMutationResult);
      processCrawlActionResults(hopi);
*/









    Set<UIState> frontier = new LinkedHashSet<>();
    frontier.add(initialUIState);
    Set<Integer> expandedStateIds = new HashSet<>();

    while (!frontier.isEmpty()) {
      Set<CrawlAction> actions = new HashSet<>();
      for (UIState state : frontier) {
        if (expandedStateIds.add(state.getStateID())) {
          actions.addAll(getCrawlActionsForState(state));
        }
      }
      frontier = processCrawlActionResults(getCrawlActionResults(actions));
    }





//    Set<String> keysToCrawl = new HashSet<>();
//    keysToCrawl.add("TAB");
//    keysToCrawl.add("SHIFTTAB");
//    keysToCrawl.add("UP");
//    keysToCrawl.add("DOWN");
//    keysToCrawl.add("LEFT");
//    keysToCrawl.add("RIGHT");
//    keysToCrawl.add("SPACE");



    System.out.println("states");
    //Set<CrawlAction> actionsToCrawlForEdges = new HashSet<>();
    Set<UIState> states = Results.getVisitedStates();
    System.out.println(states.size());
    for(UIState s : states){
      System.out.println(s);
    }
    //System.exit(0);

    // Prompt the user for input
//    Scanner scanner = new Scanner(System.in);
//    System.out.print("getVisitedStates");
//    scanner.nextLine();


    Set<String> keysToCrawlForEdges = new HashSet<>(keysToCrawl);
    keysToCrawlForEdges.remove("TAB");
    keysToCrawlForEdges.remove("SHIFTTAB");
    keysToCrawlForEdges.remove("ENTER");

    ///////// VERSION 1
    for (UIState state : states) {
      Set<CrawlAction> actionsToCrawlForEdgesForUIState = new HashSet<>();


      Set<CrawlAction> ac = GetCrawlActionsForUIState.process(subjectName, state, keysToCrawlForEdges);
      actionsToCrawlForEdgesForUIState.addAll(ac);

//      actionsToCrawlForEdgesForUIState.addAll(
//              ac.stream()
//                      .limit(5)
//                      .collect(Collectors.toSet())
//      );


      System.out.println("actionsToCrawlForEdgesForUIState");
      System.out.println(actionsToCrawlForEdgesForUIState.size());
      for(CrawlAction caa: actionsToCrawlForEdgesForUIState){
        System.out.println(caa);
      }

      System.out.print("actionsToCrawlForEdgesForUIState");
//      scanner.nextLine();


/*
*/
      UIGraph uiState = new UIGraph();
      Set<UIGraphNode> nodes = new HashSet<>();
      Set<UIGraphEdge> edges = new HashSet<>();


      // first do directional (tab and shifttab)
      doDirectionCrawl("TAB", state, nodes, edges);
      doDirectionCrawl("SHIFTTAB", state, nodes, edges);




      // next do other keys
      Set<CrawlActionNonMutationResult> edgeCrawlActionNonMutationResult = new HashSet<>();
      CrawlActionEdgeProcessorPool cappool_edge = new CrawlActionEdgeProcessorPool(actionsToCrawlForEdgesForUIState, numberOfConcurrentWebdrivers, url, proxyPort);
      cappool_edge.start();
      if (cappool_edge.isFinishedProcessing()) {
        edgeCrawlActionNonMutationResult.addAll(cappool_edge.getCrawlActionNonMutationResults());
      }

      System.out.println("kfc" + edgeCrawlActionNonMutationResult.size());
      for(CrawlActionNonMutationResult canr : edgeCrawlActionNonMutationResult){
        System.out.println(canr);
      }
      System.out.print("edgeCrawlActionNonMutationResult");
//      scanner.nextLine();


      //System.exit(0);

      for(CrawlActionNonMutationResult canr : edgeCrawlActionNonMutationResult){
        String v_s_xpath = canr.getElementXpath();
        String v_t_xpath = canr.getResultingFocus();
        UIGraphNode v_s = new UIGraphNode(v_s_xpath);
        UIGraphNode v_t = new UIGraphNode(v_t_xpath);
        UIGraphEdge e = new UIGraphEdge(v_s, v_t, canr.getAction());

        nodes.add(v_s);
        nodes.add(v_t);
        edges.add(e);



      }
      uiState.setNodes(nodes);
      uiState.setEdges(edges);

      for(UIGraphEdge e: edges){
        System.out.println(e);
      }
      //System.exit(0);

      UIGraphState uiGraphState = new UIGraphState(uiState);
      uiGraphState.setParentUniversalStateID(state.getParentStateID());
      uiGraphState.setUniversalStateID(state.getStateID());
      uiGraphState.setPageUrl(state.getPageUrl());

      uiGraphState.setNextStateTransitionList(state.getNextStateTransitionList());

      UIGraphNode v_entry = new UIGraphNode(state.getV_entry_xpath());
      UIGraphNode v_entry_successor = new UIGraphNode(state.getV_entry_successor_xpath());
      uiGraphState.setV_entry(v_entry);
      uiGraphState.setV_entry_successor(v_entry_successor);

      Results.addToExploredDOMStateSet_size(uiGraphState);


/*
      UIGraphState uiGraphState = new UIGraphState(uiState);
      uiGraphState.setParentUniversalStateID(state.getParentStateID());
      uiGraphState.setUniversalStateID(state.getStateID());

      uiGraphState.setNextStateTransitionList(state.getNextStateTransitionList());

      UIGraphNode v_entry = new UIGraphNode(state.getV_entry_xpath());
      UIGraphNode v_entry_successor = new UIGraphNode(state.getV_entry_successor_xpath());
      uiGraphState.setV_entry(v_entry);
      uiGraphState.setV_entry_successor(v_entry_successor);

      Results.addToExploredDOMStateSet_size(uiGraphState);

 */

    } /////////// END VERSION 1


/*
    ///////// VERSION 2
    for (UIState state : states) {

      UIGraph uiState = new UIGraph();
      Set<UIGraphNode> nodes = new HashSet<>();
      Set<UIGraphEdge> edges = new HashSet<>();


      List<Pair<String, String>> crawlTrace = state.getCrawlTrace();
      int numOfIterations = state.getNodesXpaths().size() * 2;

      SimpleBuildDirectional sbd_tab = new SimpleBuildDirectional(subjectName, crawlTrace, "TAB", numOfIterations);
      sbd_tab.process();
      nodes.addAll(sbd_tab.getNodes());
      edges.addAll(sbd_tab.getEdges());

      SimpleBuildDirectional sbd_shifttab = new SimpleBuildDirectional(subjectName, crawlTrace, "SHIFTTAB", numOfIterations);
      sbd_shifttab.process();
      nodes.addAll(sbd_shifttab.getNodes());
      edges.addAll(sbd_shifttab.getEdges());





      uiState.setNodes(nodes);
      uiState.setEdges(edges);

      UIGraphState uiGraphState = new UIGraphState(uiState);
      uiGraphState.setParentUniversalStateID(state.getParentStateID());
      uiGraphState.setUniversalStateID(state.getStateID());

      uiGraphState.setNextStateTransitionList(state.getNextStateTransitionList());

      UIGraphNode v_entry = new UIGraphNode(state.getV_entry_xpath());
      UIGraphNode v_entry_successor = new UIGraphNode(state.getV_entry_successor_xpath());
      uiGraphState.setV_entry(v_entry);
      uiGraphState.setV_entry_successor(v_entry_successor);

      Results.addToExploredDOMStateSet_size(uiGraphState);

    } /////////// END VERSION 2
*/




  }

  public void doDirectionCrawl(String direction, UIState state, Set<UIGraphNode> nodes, Set<UIGraphEdge> edges){

    List<Pair<String, String>> crawlTrace = state.getCrawlTrace();
    int numOfIterations = state.getNodesXpaths().size() * 2;

    SimpleBuildDirectional sbd = new SimpleBuildDirectional(subjectName, crawlTrace, direction, numOfIterations, proxyPort);
    sbd.process();
    nodes.addAll(sbd.getNodes());
    edges.addAll(sbd.getEdges());



  }

}
