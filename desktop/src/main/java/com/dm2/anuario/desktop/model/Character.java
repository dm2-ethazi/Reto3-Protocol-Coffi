package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Ficha de personaje tal como la sirve {@code GET /characters/{slug}} (contrato §3 y §5.1).
 *
 * <p>El modelo es tolerante: acepta los nombres snake_case del contrato y también la forma
 * anidada de {@code varita} y {@code ubicacion}. Los campos documentales (nacimiento, muerte,
 * familia, puestos, títulos y reseña) llegan del documento de BaseX dentro de la ficha y se
 * muestran en modo lectura; solo la reseña se edita, y por la ruta XML.</p>
 */
public final class Character {

    /** Roles canónicos del anuario: profesorado, alumnado y todo lo demás. */
    public static final List<String> ROLES = List.of("profesorado", "alumnado", "otros");

    /** Identificador estable de la ficha: clave de la URL y del documento XML. */
    public String slug = "";

    /** Nombre canónico que se muestra en tablas y cabeceras. */
    public String nombre = "";

    /** Nombre original cuando el canónico es una traducción. */
    public String nombreOriginal;

    /** Especie (humano, fantasma, elfo doméstico…). */
    public String especie;

    /** Género tal como lo publica el origen. */
    public String genero;

    /** Casa de Hogwarts; la interfaz la traduce con {@code I18n.house}. */
    public String casa;

    /** Rol canónico del anuario: {@code profesorado}, {@code alumnado} u {@code otros}. */
    public String rol;

    /** Descripción libre de la ficha. */
    public String descripcion;

    /** Patronus, si se conoce. */
    public String patronus;

    /** {@code true} vivo, {@code false} fallecido, {@code null} sin dato. */
    public Boolean vivo;

    /** Alias y apodos; llegan como array o como texto separado por «|». */
    public List<String> alias = new ArrayList<>();

    /** Madera de la varita. */
    public String varitaMadera;

    /** Núcleo de la varita. */
    public String varitaNucleo;

    /** Longitud de la varita en centímetros. */
    public Double varitaCm;

    /** Varitas ya formateadas para la ficha; una línea por varita. */
    public List<String> varitas = new ArrayList<>();

    /** Latitud del lugar asociado. */
    public Double latitud;

    /** Longitud del lugar asociado. */
    public Double longitud;

    /** Nombre del lugar asociado. */
    public String nombreLugar;

    /** {@code true} si el lugar asociado es muggle. */
    public Boolean muggle;

    /** Referencia del retrato en el almacén de medios. */
    public String retratoRef;

    /** Referencia del vídeo en el almacén de medios. */
    public String videoRef;

    /** Duración del vídeo en segundos. */
    public Integer videoDuracionS;

    /** Identificador del personaje en PotterDB. */
    public String potterdbId;

    /** Identificador de la importación que creó la fila. */
    public String importId;

    /** Huella de la fila de origen, para detectar cambios en la reimportación. */
    public String rowHash;

    /** Marca de tiempo de la última actualización en el servidor. */
    public String actualizadoEn;

    /** Marca de la lápida: con valor, la ficha está borrada. */
    public String borradoEn;

    /** Campos editados a mano; una reimportación no debe pisarlos (§4.2.2). */
    public List<String> camposEditados = new ArrayList<>();

    /** Fecha de nacimiento del documento. */
    public String nacimiento;

    /** Fecha de muerte del documento. */
    public String muerte;

    /** Lugar de nacimiento, si la API lo manda aparte. */
    public String lugarNacimiento;

    /** {@code true} si el personaje es inmortal; {@code null} si no se sabe. */
    public Boolean inmortal;

    /** Familiares del documento. */
    public List<String> familia = new ArrayList<>();

    /** Puestos ocupados según el documento. */
    public List<String> puestos = new ArrayList<>();

    /** Títulos del documento. */
    public List<String> titulos = new ArrayList<>();

    /** Reseña del documento: el único campo documental editable, y por la ruta XML. */
    public String resena;

    /** ¿Ese campo lo ha editado una persona? Entonces una reimportación no debe pisarlo (§4.2.2). */
    public boolean editado(String campo) {
        return camposEditados.contains(campo);
    }

    /** Hay punto en el mapa solo si llegaron latitud y longitud a la vez. */
    public boolean tieneUbicacion() {
        return latitud != null && longitud != null;
    }

    /** Texto de la varita para la ficha (madera · núcleo · longitud), sin huecos ni separadores de más. */
    public String varitaTexto() {
        List<String> partes = new ArrayList<>();
        if (varitaMadera != null && !varitaMadera.isBlank()) {
            partes.add(varitaMadera);
        }
        if (varitaNucleo != null && !varitaNucleo.isBlank()) {
            partes.add(varitaNucleo);
        }
        if (varitaCm != null) {
            partes.add(varitaCm + " cm");
        }
        String texto = String.join(" · ", partes);
        if (!texto.isBlank()) {
            return texto;
        }
        return varitas == null || varitas.isEmpty() ? "" : varitas.get(0);
    }

    /**
     * Convierte la ficha JSON en el modelo del escritorio. Es tolerante a propósito: acepta los
     * nombres snake_case del contrato y su versión camelCase, la varita y la ubicación anidadas o
     * planas, y los campos documentales dentro de {@code documento} o al mismo nivel.
     */
    public static Character from(JsonNode node) {
        Character c = new Character();
        if (node == null || !node.isObject()) {
            return c;
        }
        c.slug = text(node, "slug");
        c.nombre = text(node, "nombre", "name");
        c.nombreOriginal = text(node, "nombre_original", "nombreOriginal");
        c.especie = text(node, "especie", "species");
        c.genero = text(node, "genero", "gender");
        c.casa = text(node, "casa", "house");
        c.rol = text(node, "rol", "role");
        c.descripcion = text(node, "descripcion", "description");
        c.patronus = text(node, "patronus");
        c.vivo = bool(node, "vivo", "alive");
        c.alias = strings(node.get("alias"));
        c.retratoRef = text(node, "retrato_ref", "retratoRef");
        c.videoRef = text(node, "video_ref", "videoRef");
        c.videoDuracionS = integer(node, "video_duracion_s", "videoDuracionS");
        c.potterdbId = text(node, "potterdb_id", "potterdbId");
        c.importId = text(node, "import_id", "importId");
        c.rowHash = text(node, "row_hash", "rowHash");
        c.actualizadoEn = text(node, "actualizado_en", "actualizadoEn");
        c.borradoEn = text(node, "borrado_en", "borradoEn");
        c.camposEditados = editados(node.get("campos_editados"));

        // Varita (una o varias) y ubicación: el servidor las manda anidadas o aplanadas.
        readWands(node, c);

        JsonNode ubicacion = node.get("ubicacion");
        if (ubicacion != null && ubicacion.isObject()) {
            c.latitud = decimal(ubicacion, "latitud", "lat");
            c.longitud = decimal(ubicacion, "longitud", "lon", "lng");
            c.nombreLugar = text(ubicacion, "nombre_lugar", "lugar");
            c.muggle = bool(ubicacion, "muggle");
        } else {
            c.latitud = decimal(node, "latitud");
            c.longitud = decimal(node, "longitud");
            c.nombreLugar = text(node, "nombre_lugar", "lugar_muggle");
            c.muggle = bool(node, "lugar_muggle", "muggle");
        }

        // Lo documental viene de BaseX: puede llegar en un subobjeto o mezclado con el resto.
        JsonNode documental = firstObject(node, "documento", "documental", "xml");
        JsonNode origenDocumental = documental != null ? documental : node;
        c.nacimiento = text(origenDocumental, "nacimiento", "born");
        c.muerte = text(origenDocumental, "muerte", "died");
        c.lugarNacimiento = text(origenDocumental, "lugar_nacimiento", "lugarNacimiento",
                "birthplace", "birth_place", "place_of_birth");
        if (c.lugarNacimiento == null) {
            c.lugarNacimiento = text(node, "lugar_nacimiento", "lugarNacimiento",
                    "birthplace", "birth_place", "place_of_birth");
        }
        c.inmortal = bool(origenDocumental, "inmortal", "immortal");
        if (c.inmortal == null) {
            c.inmortal = bool(node, "inmortal", "immortal");
        }
        c.familia = strings(origenDocumental.get("familia"));
        c.puestos = strings(origenDocumental.get("puestos"));
        c.titulos = strings(origenDocumental.get("titulos"));
        c.resena = text(origenDocumental, "resena", "review");
        return c;
    }

    /** Cuerpo de alta y modificación: solo los campos que posee PostgreSQL. */
    public ObjectNode toWriteJson(boolean includeSlug) {
        ObjectNode node = com.dm2.anuario.desktop.api.Json.mapper().createObjectNode();
        if (includeSlug) {
            node.put("slug", slug);
        }
        node.put("nombre", nombre);
        putIfPresent(node, "casa", casa);
        putIfPresent(node, "rol", rol);
        putIfPresent(node, "especie", especie);
        putIfPresent(node, "genero", genero);
        putIfPresent(node, "patronus", patronus);
        putIfPresent(node, "descripcion", descripcion);

        ArrayNode aliasNode = node.putArray("alias");
        for (String value : alias) {
            if (value != null && !value.isBlank()) {
                aliasNode.add(value.trim());
            }
        }

        if (notBlank(varitaMadera) || notBlank(varitaNucleo) || varitaCm != null) {
            ObjectNode varita = node.putObject("varita");
            putIfPresent(varita, "madera", varitaMadera);
            putIfPresent(varita, "nucleo", varitaNucleo);
            if (varitaCm != null) {
                varita.put("cm", varitaCm);
            }
        }

        if (tieneUbicacion()) {
            ObjectNode ubicacion = node.putObject("ubicacion");
            ubicacion.put("latitud", latitud);
            ubicacion.put("longitud", longitud);
            ubicacion.put("nombre_lugar", nombreLugar == null ? "" : nombreLugar);
            ubicacion.put("muggle", Boolean.TRUE.equals(muggle));
        }
        return node;
    }

    /**
     * Cuerpo de una modificación parcial: solo los campos que difieren de {@code antes}. El
     * servidor marca como editado todo campo que recibe, así que mandar de más protegería datos
     * de la fuente que nadie ha tocado. Un campo vaciado viaja como {@code null}.
     */
    public ObjectNode changesFrom(Character antes) {
        ObjectNode before = antes.toWriteJson(false);
        ObjectNode after = toWriteJson(false);
        ObjectNode changes = after.objectNode();
        after.fields().forEachRemaining(field -> {
            if (!field.getValue().equals(before.get(field.getKey()))) {
                changes.set(field.getKey(), field.getValue());
            }
        });
        before.fieldNames().forEachRemaining(name -> {
            if (!after.has(name)) {
                changes.putNull(name);
            }
        });
        return changes;
    }

    /** Añade el campo solo si trae texto: mandar vacío podría borrar un dato sin querer. */
    private static void putIfPresent(ObjectNode node, String field, String value) {
        if (value != null && !value.isBlank()) {
            node.put(field, value.trim());
        }
    }

    /** Atajo legible para las comprobaciones de «tiene texto». */
    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    /** Primer subobjeto encontrado entre los nombres dados; {@code null} si no hay ninguno. */
    private static JsonNode firstObject(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && value.isObject()) {
                return value;
            }
        }
        return null;
    }

    /**
     * Primer texto no vacío entre los alias del campo ({@code casa}/{@code house}, …): el contrato
     * y las distintas capas usan nombres diferentes para la misma columna.
     */
    private static String text(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && !value.isNull() && value.isValueNode()) {
                String text = value.asText();
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        return null;
    }

    /** Booleano tolerante: acepta el tipo JSON y también «true»/«false» en texto. */
    private static Boolean bool(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && value.isBoolean()) {
                return value.asBoolean();
            }
            if (value != null && value.isTextual()) {
                String text = value.asText();
                if ("true".equalsIgnoreCase(text)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(text)) {
                    return Boolean.FALSE;
                }
            }
        }
        return null;
    }

    /** Entero tolerante: número JSON o texto numérico; {@code null} si ninguno sirve. */
    private static Integer integer(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && value.isNumber()) {
                return value.asInt();
            }
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                try {
                    return Integer.valueOf(value.asText().trim());
                } catch (NumberFormatException ignored) {
                    // se prueba el siguiente nombre
                }
            }
        }
        return null;
    }

    /** Decimal tolerante: admite la coma decimal porque el CSV y el XML no siempre usan punto. */
    private static Double decimal(JsonNode node, String... names) {
        for (String name : names) {
            JsonNode value = node.get(name);
            if (value != null && value.isNumber()) {
                return value.asDouble();
            }
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                try {
                    return Double.valueOf(value.asText().trim().replace(',', '.'));
                } catch (NumberFormatException ignored) {
                    // se prueba el siguiente nombre
                }
            }
        }
        return null;
    }

    /**
     * Campos editados: el servidor manda objetos {campo, autor, actualizado_en}; también se
     * acepta una lista de textos, que es como llegan en el CSV.
     */
    private static List<String> editados(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return values;
        }
        for (JsonNode item : node) {
            if (item == null || item.isNull()) {
                continue;
            }
            String text = item.isObject() ? text(item, "campo", "field") : item.asText();
            if (text != null && !text.isBlank()) {
                values.add(text.trim());
            }
        }
        return values;
    }

    /**
     * Lista de textos desde un array JSON o desde un texto separado por «|» o «;», que es como
     * llegan alias, familia, puestos y títulos cuando vienen del documento.
     */
    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node == null || node.isNull()) {
            return values;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                if (item != null && !item.isNull()) {
                    String text = item.asText();
                    if (!text.isBlank()) {
                        values.add(text.trim());
                    }
                }
            }
            return values;
        }
        String text = node.asText();
        if (text == null || text.isBlank()) {
            return values;
        }
        for (String part : text.split("\\s*\\|\\s*|\\s*;\\s*|\\r?\\n")) {
            if (!part.isBlank()) {
                values.add(part.trim());
            }
        }
        return values;
    }

    /** Lee una varita suelta o una lista de varitas (objetos o textos). */
    private static void readWands(JsonNode node, Character c) {
        List<String> lines = new ArrayList<>();
        JsonNode source = wandSource(node);
        if (source != null) {
            if (source.isArray()) {
                boolean legacy = false;
                for (JsonNode item : source) {
                    if (item == null || item.isNull()) {
                        continue;
                    }
                    if (item.isObject()) {
                        String line = wandLine(item);
                        if (!line.isBlank()) {
                            lines.add(line);
                            if (!legacy) {
                                applyWand(item, c);
                                legacy = true;
                            }
                        }
                    } else if (item.isValueNode()) {
                        String line = item.asText();
                        if (line != null && !line.isBlank()) {
                            lines.add(line.trim());
                        }
                    }
                }
            } else if (source.isObject()) {
                String line = wandLine(source);
                if (!line.isBlank()) {
                    lines.add(line);
                    applyWand(source, c);
                }
            } else if (source.isValueNode()) {
                String line = source.asText();
                if (line != null && !line.isBlank()) {
                    lines.add(line.trim());
                }
            }
        }
        if (lines.isEmpty()) {
            c.varitaMadera = text(node, "varita_madera");
            c.varitaNucleo = text(node, "varita_nucleo");
            c.varitaCm = decimal(node, "varita_longitud_cm", "varita_cm");
            String legacy = c.varitaTexto();
            if (!legacy.isBlank()) {
                lines.add(legacy);
            }
        }
        c.varitas = lines;
    }

    /** Primer campo con varitas: la lista nueva, la de la fuente o la varita antigua. */
    private static JsonNode wandSource(JsonNode node) {
        for (String name : new String[] {"varitas", "wands", "varita"}) {
            JsonNode value = node.get(name);
            if (hasWandData(value)) {
                return value;
            }
        }
        return null;
    }

    /** Comprueba si la varita contiene datos que se puedan mostrar. */
    private static boolean hasWandData(JsonNode value) {
        if (value == null || value.isNull()) {
            return false;
        }
        if (value.isArray() || value.isObject()) {
            return value.size() > 0;
        }
        return value.isValueNode() && !value.asText().isBlank();
    }

    /** Copia los atributos de la varita al personaje. */
    private static void applyWand(JsonNode node, Character c) {
        c.varitaMadera = text(node, "madera", "wood");
        c.varitaNucleo = text(node, "nucleo", "core");
        c.varitaCm = decimal(node, "longitud_cm", "cm", "length");
    }

    /** Prepara una línea de texto con la descripción de la varita. */
    private static String wandLine(JsonNode node) {
        List<String> parts = new ArrayList<>();
        String madera = text(node, "madera", "wood");
        String nucleo = text(node, "nucleo", "core");
        Double cm = decimal(node, "longitud_cm", "cm", "length");
        if (notBlank(madera)) {
            parts.add(madera);
        }
        if (notBlank(nucleo)) {
            parts.add(nucleo);
        }
        if (cm != null) {
            parts.add(cm + " cm");
        }
        return String.join(" · ", parts);
    }

    /** Copia para el editor: evita que Cancelar deje el modelo de la tabla a medias. */
    public Character copy() {
        Character c = new Character();
        c.slug = slug;
        c.nombre = nombre;
        c.nombreOriginal = nombreOriginal;
        c.especie = especie;
        c.genero = genero;
        c.casa = casa;
        c.rol = rol;
        c.descripcion = descripcion;
        c.patronus = patronus;
        c.vivo = vivo;
        c.alias = new ArrayList<>(alias);
        c.varitaMadera = varitaMadera;
        c.varitaNucleo = varitaNucleo;
        c.varitaCm = varitaCm;
        c.varitas = new ArrayList<>(varitas);
        c.latitud = latitud;
        c.longitud = longitud;
        c.nombreLugar = nombreLugar;
        c.muggle = muggle;
        c.retratoRef = retratoRef;
        c.videoRef = videoRef;
        c.videoDuracionS = videoDuracionS;
        c.potterdbId = potterdbId;
        c.importId = importId;
        c.rowHash = rowHash;
        c.actualizadoEn = actualizadoEn;
        c.borradoEn = borradoEn;
        c.camposEditados = new ArrayList<>(camposEditados);
        c.nacimiento = nacimiento;
        c.muerte = muerte;
        c.lugarNacimiento = lugarNacimiento;
        c.inmortal = inmortal;
        c.familia = new ArrayList<>(familia);
        c.puestos = new ArrayList<>(puestos);
        c.titulos = new ArrayList<>(titulos);
        c.resena = resena;
        return c;
    }

    /** Conversión segura desde la celda de una tabla: si el objeto no es una ficha, devuelve una vacía. */
    public static Character fromUnknown(Object value) {
        return value instanceof Character c ? c : new Character();
    }

}
