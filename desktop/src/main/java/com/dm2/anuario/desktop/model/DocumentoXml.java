package com.dm2.anuario.desktop.model;

import com.dm2.anuario.desktop.api.Json;
import com.fasterxml.jackson.databind.JsonNode;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Documento de BaseX que completa la ficha (§4.4 y §6.2): los seis campos que no viven en
 * PostgreSQL y la marca de los que se han editado a mano.
 *
 * <p>{@code GET /sources/xml/characters/{slug}} devuelve el documento de la capa XML. La ficha
 * ({@code GET /characters/{slug}}) no trae esos campos, así que sin esta lectura saldrían vacíos.
 * Se acepta el XML y también su vista JSON, porque el contrato deja la representación al backend.</p>
 */
public final class DocumentoXml {

    /** Los seis campos que el contrato deja escribir por la ruta XML. */
    public static final List<String> CAMPOS =
            List.of("nacimiento", "muerte", "familia", "puestos", "titulos", "resena");

    /** Inicializa el documento vacío. */
    private DocumentoXml() {
    }

    /** Los seis campos documentales y los que llevan marca de edición. */
    public record Documento(String nacimiento, String muerte, List<String> familia,
                            List<String> puestos, List<String> titulos, String resena,
                            Set<String> editados) {

        /** Aplica los datos documentales a un personaje. */
        public void aplicarA(Character character) {
            character.nacimiento = nacimiento;
            character.muerte = muerte;
            character.familia = new ArrayList<>(familia);
            character.puestos = new ArrayList<>(puestos);
            character.titulos = new ArrayList<>(titulos);
            character.resena = resena;
            if (!editados.isEmpty()) {
                Set<String> marks = new LinkedHashSet<>(character.camposEditados);
                marks.addAll(editados);
                character.camposEditados = new ArrayList<>(marks);
            }
        }
    }

    /** Comprueba si faltan todos los campos documentales. */
    public static Documento vacio() {
        return new Documento(null, null, List.of(), List.of(), List.of(), null, Set.of());
    }

    /** Elige el lector adecuado según el tipo y el contenido de la respuesta. */
    public static Documento parse(String body, String contentType) {
        if (body == null || body.isBlank()) {
            return vacio();
        }
        String trimmed = body.trim();
        boolean json = (contentType != null && contentType.toLowerCase().contains("json"))
                || trimmed.startsWith("{") || trimmed.startsWith("[");
        return json ? fromJson(trimmed) : fromXml(body);
    }

    // --- Vista JSON ---------------------------------------------------------------------

    /** Lee los campos del documento representado como JSON. */
    private static Documento fromJson(String body) {
        JsonNode root;
        try {
            root = Json.mapper().readTree(body);
        } catch (Exception exception) {
            return vacio();
        }
        if (root == null || root.isNull()) {
            return vacio();
        }
        for (String name : new String[] {"documento", "documental", "xml"}) {
            JsonNode value = root.get(name);
            if (value != null && value.isTextual() && value.asText().trim().startsWith("<")) {
                Documento parsed = fromXml(value.asText());
                return new Documento(parsed.nacimiento(), parsed.muerte(), parsed.familia(),
                        parsed.puestos(), parsed.titulos(), parsed.resena(),
                        marks(root, parsed.editados()));
            }
            if (value != null && value.isObject()) {
                return new Documento(text(value, "nacimiento"), text(value, "muerte"),
                        list(value, "familia"), list(value, "puestos"), list(value, "titulos"),
                        text(value, "resena"), marks(root, Set.of()));
            }
        }
        return new Documento(text(root, "nacimiento"), text(root, "muerte"),
                list(root, "familia"), list(root, "puestos"), list(root, "titulos"),
                text(root, "resena"), marks(root, Set.of()));
    }

    /** Combina las marcas explícitas con las encontradas en los campos. */
    private static Set<String> marks(JsonNode node, Set<String> base) {
        Set<String> marked = new LinkedHashSet<>(base);
        collectMarks(node, marked);
        return marked;
    }

    /** Recorre el documento para recoger los campos marcados. */
    private static void collectMarks(JsonNode node, Set<String> marked) {
        if (node == null || node.isNull()) {
            return;
        }
        JsonNode values = node.get("campos_editados");
        if (values != null && values.isArray()) {
            for (JsonNode item : values) {
                if (item != null && item.isTextual() && !item.asText().isBlank()) {
                    marked.add(item.asText().trim());
                }
            }
        }
        for (String name : new String[] {"documento", "documental"}) {
            collectMarks(node.get(name), marked);
        }
    }

    /** Lee el texto de un campo JSON. */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isValueNode()) {
            String text = value.asText();
            return text == null || text.isBlank() ? null : text.trim();
        }
        return null;
    }

    /** Lee una lista de valores JSON. */
    private static List<String> list(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return new ArrayList<>();
        }
        if (value.isArray()) {
            List<String> values = new ArrayList<>();
            for (JsonNode item : value) {
                if (item != null && !item.isNull() && !item.asText().isBlank()) {
                    values.add(item.asText().trim());
                }
            }
            return values;
        }
        return split(value.asText());
    }

    // --- Vista XML ----------------------------------------------------------------------

    /** Lee los campos documentales de la fuente XML. */
    private static Documento fromXml(String body) {
        Document document;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setNamespaceAware(true);
            factory.setExpandEntityReferences(false);
            document = factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            return vacio();
        }
        Element root = document.getDocumentElement();
        if (root == null) {
            return vacio();
        }
        return new Documento(text(root, "nacimiento"), text(root, "muerte"),
                list(root, "familia"), list(root, "puestos"), list(root, "titulos"),
                text(root, "resena"), marks(root));
    }

    /** Recupera el texto del primer elemento XML pertinente. */
    private static String text(Element root, String field) {
        List<Element> found = elements(root, field);
        if (found.isEmpty()) {
            return null;
        }
        String text = found.get(0).getTextContent();
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** Recupera los valores de una lista XML. */
    private static List<String> list(Element root, String field) {
        List<String> values = new ArrayList<>();
        for (Element element : elements(root, field)) {
            NodeList children = element.getChildNodes();
            boolean hasElements = false;
            for (int index = 0; index < children.getLength(); index++) {
                if (children.item(index) instanceof Element) {
                    hasElements = true;
                    break;
                }
            }
            if (!hasElements) {
                values.addAll(split(element.getTextContent()));
                continue;
            }
            for (int index = 0; index < children.getLength(); index++) {
                Node child = children.item(index);
                if (child instanceof Element) {
                    String text = child.getTextContent();
                    if (text != null && !text.isBlank()) {
                        values.add(text.trim());
                    }
                }
            }
        }
        return values;
    }

    /** El control del XSD deja un {@code <campo nombre="familia" editado="true"/>} por campo. */
    private static Set<String> marks(Element root) {
        Set<String> marked = new LinkedHashSet<>();
        for (Element campo : elements(root, "campo")) {
            if (!"true".equalsIgnoreCase(campo.getAttribute("editado"))) {
                continue;
            }
            String nombre = campo.getAttribute("nombre");
            if (nombre != null && !nombre.isBlank()) {
                marked.add(nombre.trim());
            }
        }
        return marked;
    }

    /** Busca elementos XML compatibles con el nombre documental. */
    private static List<Element> elements(Element root, String name) {
        List<Element> found = new ArrayList<>();
        NodeList nodes = root.getElementsByTagNameNS("*", name);
        if (nodes.getLength() == 0) {
            nodes = root.getElementsByTagName(name);
        }
        for (int index = 0; index < nodes.getLength(); index++) {
            if (nodes.item(index) instanceof Element element) {
                found.add(element);
            }
        }
        return found;
    }

    /** Divide el texto en valores individuales. */
    private static List<String> split(String text) {
        List<String> values = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return values;
        }
        for (String part : text.split("\\s*\\|\\s*|\\s*,\\s*")) {
            if (!part.isBlank()) {
                values.add(part.trim());
            }
        }
        return values;
    }
}
