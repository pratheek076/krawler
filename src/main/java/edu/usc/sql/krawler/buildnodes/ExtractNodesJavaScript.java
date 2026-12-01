package edu.usc.sql.krawler.buildnodes;

import edu.usc.sql.krawler.utilities.Utils;
import edu.usc.sql.krawler.utilities.ReadInJSResource;
import edu.usc.sql.krawler.core.Results;
import lombok.Getter;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ExtractNodesJavaScript {

    WebDriver refDriver;


    @Getter
    Set<String> nodesXpaths;


    public ExtractNodesJavaScript(WebDriver refDriver) {
        this.refDriver = refDriver;
        this.nodesXpaths = new HashSet<>();
    }

    public void process(){


        ReadInJSResource obj = new ReadInJSResource();
        String script3 = obj.read(obj, "getNodesJavaScript.js");
        List<WebElement> cc = (ArrayList<WebElement>)((JavascriptExecutor) refDriver).executeScript(script3);

        List<WebElement> dd = filterVisibleElements(cc);

        obtainNodesInfo(refDriver, dd);


    }

    public void obtainNodesInfo(WebDriver refDriver, List<WebElement> webElements){

        for(WebElement we:webElements){
            try {
                String xpath = Utils.getAbsoluteXPath(refDriver, we);
                nodesXpaths.add(xpath);
                captureNodeName(refDriver, xpath, we);
            } catch (Exception e) {
                System.err.println("Failed to capture UI node XPath.");
                e.printStackTrace();
            }
        }
    }

    public static void captureNodeName(WebDriver driver, String xpath, WebElement element) {
        try {
            Results.recordNodeName(driver.getCurrentUrl(), xpath, getAccessibleName(driver, element));
        } catch (Exception e) {
            System.err.println("Failed to capture UI node name for XPath: " + xpath);
            e.printStackTrace();
        }
    }

    public static String getAccessibleName(WebDriver driver, WebElement element) {
        String script =
                "const e = arguments[0];" +
                "const clean = value => (value || '').replace(/\\s+/g, ' ').trim();" +
                "const labelledBy = (e.getAttribute('aria-labelledby') || '').split(/\\s+/)" +
                "  .map(id => document.getElementById(id))" +
                "  .filter(node => node !== null)" +
                "  .map(node => node.innerText || node.textContent || '').join(' ');" +
                "const labels = e.labels ? Array.from(e.labels)" +
                "  .map(label => label.innerText || label.textContent || '').join(' ') : '';" +
                "const tagName = e.tagName.toLowerCase();" +
                "const inputType = (e.type || '').toLowerCase();" +
                "const value = ['button', 'submit', 'reset'].indexOf(inputType) >= 0 ? e.value : '';" +
                "return clean(labelledBy) || clean(e.getAttribute('aria-label')) || clean(labels) ||" +
                " clean(e.getAttribute('alt')) || clean(value) ||" +
                " (tagName === 'body' || tagName === 'html' ? tagName : '') ||" +
                " clean(e.innerText) || clean(e.textContent) || clean(e.getAttribute('placeholder')) ||" +
                " clean(e.getAttribute('title')) || clean(e.getAttribute('role')) || tagName;";
        return (String) ((JavascriptExecutor) driver).executeScript(script, element);
    }


    public List<WebElement> filterVisibleElements(List<WebElement> webElements) {
        List<WebElement> filteredWebElements = new ArrayList<>();
        for(WebElement we : webElements){
            if(we.isDisplayed()){
                filteredWebElements.add(we);
            }
        }
        return filteredWebElements;
    }


}
