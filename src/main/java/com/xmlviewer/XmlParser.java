package com.xmlviewer;

import org.w3c.dom.*;
import org.xml.sax.InputSource;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.io.File;
import java.io.StringReader;
import java.util.LinkedHashMap;

/**
 * Parses an XML file into a Swing DefaultTreeModel.
 *
 * Each tree node's user object is a NodeInfo record describing the
 * XML node's type, tag name, attributes, and text content.
 */
public class XmlParser {

    /**
     * Describes the type of an XML node represented in the tree.
     */
    public enum NodeType {
        ELEMENT, TEXT, COMMENT, CDATA
    }

    /**
     * Immutable value object attached as the user object on each
     * DefaultMutableTreeNode in the tree model.
     */
    public static final class NodeInfo {
        public final NodeType type;
        /** Tag name for ELEMENT nodes; empty string otherwise. */
        public final String tagName;
        /** Ordered map of attribute name → value for ELEMENT nodes. */
        public final LinkedHashMap<String, String> attributes;
        /** Trimmed text content for TEXT / CDATA / COMMENT nodes. */
        public final String textContent;

        public NodeInfo(NodeType type,
                        String tagName,
                        LinkedHashMap<String, String> attributes,
                        String textContent) {
            this.type        = type;
            this.tagName     = tagName;
            this.attributes  = attributes;
            this.textContent = textContent;
        }

        @Override
        public String toString() {
            // DefaultMutableTreeNode uses toString() as the default label,
            // but XmlTreeCellRenderer overrides that — this is a fallback.
            return switch (type) {
                case ELEMENT -> "<" + tagName + ">";
                case TEXT    -> textContent;
                case COMMENT -> "<!-- " + textContent + " -->";
                case CDATA   -> "<![CDATA[" + textContent + "]]>";
            };
        }
    }

    /**
     * Parses the given XML file and returns a DefaultTreeModel whose root
     * corresponds to the document's root element.
     *
     * @param file the XML file to parse
     * @return a fully-populated DefaultTreeModel
     * @throws Exception if the file cannot be read or is not well-formed XML
     */
    public DefaultTreeModel parse(File file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setValidating(false);
        // Prevent any external resource loading (schemas, DTDs, external entities)
        for (String feature : new String[]{
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                "http://apache.org/xml/features/disallow-doctype-decl"}) {
            try { factory.setFeature(feature, false); } catch (Exception ignored) {}
        }
        factory.setExpandEntityReferences(false);

        DocumentBuilder builder = factory.newDocumentBuilder();
        // Suppress SAX error output to stderr
        builder.setErrorHandler(null);
        // Return empty content for any external URI (schemas, DTDs) instead of fetching
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));

        Document doc = builder.parse(file);
        doc.getDocumentElement().normalize();

        DefaultMutableTreeNode root = buildNode(doc.getDocumentElement());
        return new DefaultTreeModel(root);
    }

    /**
     * Recursively converts a DOM node into a DefaultMutableTreeNode.
     * Pure-whitespace text nodes are silently skipped.
     */
    private DefaultMutableTreeNode buildNode(Node domNode) {
        DefaultMutableTreeNode treeNode = new DefaultMutableTreeNode(toNodeInfo(domNode));

        NodeList children = domNode.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            int type = child.getNodeType();

            if (type == Node.TEXT_NODE) {
                String text = child.getNodeValue();
                if (text == null || text.trim().isEmpty()) {
                    // Skip whitespace-only text nodes — they are formatting artefacts
                    continue;
                }
                treeNode.add(new DefaultMutableTreeNode(
                        new NodeInfo(NodeType.TEXT, "", new LinkedHashMap<>(), text.trim())));

            } else if (type == Node.CDATA_SECTION_NODE) {
                String text = child.getNodeValue();
                if (text != null && !text.trim().isEmpty()) {
                    treeNode.add(new DefaultMutableTreeNode(
                            new NodeInfo(NodeType.CDATA, "", new LinkedHashMap<>(), text.trim())));
                }

            } else if (type == Node.COMMENT_NODE) {
                String text = child.getNodeValue();
                if (text != null && !text.trim().isEmpty()) {
                    treeNode.add(new DefaultMutableTreeNode(
                            new NodeInfo(NodeType.COMMENT, "", new LinkedHashMap<>(), text.trim())));
                }

            } else if (type == Node.ELEMENT_NODE) {
                treeNode.add(buildNode(child));
            }
            // Processing instructions and other node types are ignored
        }

        return treeNode;
    }

    /**
     * Converts a DOM node into a NodeInfo value object.
     * Only handles ELEMENT nodes fully; others get minimal info.
     */
    private NodeInfo toNodeInfo(Node domNode) {
        int type = domNode.getNodeType();

        if (type == Node.ELEMENT_NODE) {
            LinkedHashMap<String, String> attrs = new LinkedHashMap<>();
            NamedNodeMap domAttrs = domNode.getAttributes();
            if (domAttrs != null) {
                for (int i = 0; i < domAttrs.getLength(); i++) {
                    Node attr = domAttrs.item(i);
                    attrs.put(attr.getNodeName(), attr.getNodeValue());
                }
            }
            // Use local name when namespace-aware, fall back to node name
            String tag = domNode.getLocalName() != null
                    ? domNode.getLocalName()
                    : domNode.getNodeName();
            return new NodeInfo(NodeType.ELEMENT, tag, attrs, "");
        }

        // Fallback for nodes passed directly (should not happen via buildNode)
        return new NodeInfo(NodeType.TEXT, "", new LinkedHashMap<>(),
                domNode.getNodeValue() != null ? domNode.getNodeValue().trim() : "");
    }
}
