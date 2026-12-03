package com.demosacco.utils;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathFactory;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

record XmlConfig (XPath xpath, Document document) {}

public class Constants
{
    public static final XmlConfig XML_CONFIG = readXmlConfigFile();
    public static final String UDERTOW_PORT = getUndertowPort();
    public static final String UNDERTOW_HOST = getUndertowHost();
    public static final String UNDERTOW_BASE_PATH_REST = getUndertowBasePathRest();
    public static final String DB_HOST = getDbHost();
    public static final String DB_PORT = getDbPort();
    public static final String DATABASE_NAME = getDatabaseName();
    public static final String DB_USERNAME = getDbUserName();
    public static final String DB_PASSWORD = getDbPassword();
    public static final String SMTP_SERVER = getSmtpServer();
    public static final String SMTP_SERVER_PORT = getSmtpServerPort();
    public static final String SMTP_SERVER_USERNAME = getSmtpServerUsername();
    public static final String SMTP_SERVER_PASSWORD = getSmtpServerPassword();
    

    public static XmlConfig readXmlConfigFile()
    {
        Path configPath = Paths.get("config/conf.xml");
        try
        {
            String xmlString = new String(Files.readAllBytes(configPath));
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            InputSource is = new InputSource(new StringReader(xmlString));
            Document doc = builder.parse(is);
            XPathFactory xPathFactory = XPathFactory.newInstance();
            XPath xPath = xPathFactory.newXPath();
            return new XmlConfig(xPath, doc);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return null;
    }

    public static String getDatabaseName()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//DB/DATABASE_NAME");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getDbUserName()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//DB/USERNAME");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getDbPassword()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//DB/PASSWORD");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getDbHost()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//DB/HOST");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getDbPort()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//DB/PORT");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getUndertowHost()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//UNDERTOW/HOST/@REST");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getUndertowPort()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//UNDERTOW/PORT/@REST");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getUndertowBasePathRest()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//UNDERTOW/BASE_PATH/@REST");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getSmtpServer()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//SMTP/DOMAIN");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getSmtpServerPort()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//SMTP/PORT");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getSmtpServerUsername()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//SMTP/EMAIL");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static String getSmtpServerPassword()
    {
        try
        {
            XmlConfig xmlConfig = XML_CONFIG;
            XPathExpression expr = xmlConfig.xpath().compile("//SMTP/APP_PASSWORD");
            NodeList nodeList = (NodeList) expr.evaluate(xmlConfig.document(), XPathConstants.NODESET);
            return nodeList.item(0).getTextContent();
        }
        catch(Exception e)
        {
            e.printStackTrace();
            return "";
        }
    }

}