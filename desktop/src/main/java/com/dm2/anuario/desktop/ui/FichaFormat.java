package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Da formato a los datos de la ficha: fechas en formato español, listas, varitas y lugares.
 * Si un dato trae un formato desconocido se muestra tal cual, sin romper la ficha.
 */
final class FichaFormat {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.ROOT);

    private static final Pattern NUMERIC = Pattern.compile("^[+-]?\\d+(?:\\.0+)?$");
    private static final Pattern ISO = Pattern.compile("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)");
    private static final Pattern DMY = Pattern.compile("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4})(?!\\d)");
    private static final Pattern COMPACT = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})(?!\\d)");
    private static final Pattern DAY_MONTH_YEAR = Pattern.compile(
            "^(\\d{1,2})\\s+(?:de\\s+)?([\\p{L}.]+)(?:\\s+de\\s+|\\s*,\\s*|\\s+)(\\d{4})(?!\\d)");
    private static final Pattern MONTH_DAY_YEAR = Pattern.compile(
            "^([\\p{L}.]+)\\s+(\\d{1,2})(?:\\s*,\\s*|\\s+)(\\d{4})(?!\\d)");
    private static final Pattern MONTH_YEAR_PATTERN = Pattern.compile(
            "^([\\p{L}.]+)(?:\\s*,\\s*|\\s+)(\\d{4})(?!\\d)");
    private static final Pattern YEAR = Pattern.compile("^(\\d{4})(?!\\d)");
    private static final Pattern LENGTH = Pattern.compile(
            "^(\\d+(?:[.,]\\d+)?)\\s*(cm|cent[ií]metros?)\\s*$", Pattern.CASE_INSENSITIVE);

    private static final Map<String, Integer> MONTHS = months();

    /** Utilidad estática para presentar los campos de la ficha. */
    private FichaFormat() {
    }

    /** Nacimiento en formato español; si hay lugar, va detrás de una coma. */
    static String birth(Character character) {
        String raw = character.nacimiento == null ? "" : character.nacimiento.trim();
        String place = cleanPlace(character.lugarNacimiento);
        if (!place.isEmpty() && isGenericPlace(place)) {
            place = "";
        }
        String date = "";
        if (!raw.isEmpty() && !isUnknownText(raw)) {
            Parsed parsed = parseDate(raw);
            if (parsed != null) {
                date = parsed.display();
                if (place.isEmpty() && !parsed.rest().isBlank() && !isGenericPlace(parsed.rest())) {
                    place = cleanPlace(parsed.rest());
                }
            } else {
                date = raw;
            }
        }
        if (date.isEmpty() && place.isEmpty()) {
            return "";
        }
        if (date.isEmpty()) {
            return place;
        }
        if (place.isEmpty()) {
            return date;
        }
        return date + ", " + place;
    }

    /** Muerte: «Inmortal», la fecha convertida o el aviso de fecha desconocida. */
    static String death(Character character, I18n i18n) {
        if (isImmortal(character)) {
            return i18n.t("ficha.immortal");
        }
        String raw = character.muerte == null ? "" : character.muerte.trim();
        if (raw.isEmpty() || isUnknownText(raw)) {
            return i18n.t("ficha.deathUnknown");
        }
        Parsed parsed = parseDate(raw);
        if (parsed != null) {
            return parsed.rest().isBlank() ? parsed.display() : parsed.display() + ", " + parsed.rest();
        }
        return raw;
    }

    /** Fecha de actualización en hora local y formato español, sin T ni Z. */
    static String updated(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.trim();
        try {
            return DATE_TIME.format(OffsetDateTime.parse(text).atZoneSameInstant(ZoneId.systemDefault()));
        } catch (DateTimeParseException ignored) {
            // se prueba el siguiente formato
        }
        try {
            return DATE_TIME.format(Instant.parse(text).atZone(ZoneId.systemDefault()));
        } catch (DateTimeParseException ignored) {
            // se prueba el siguiente formato
        }
        try {
            return DATE_TIME.format(LocalDateTime.parse(text));
        } catch (DateTimeParseException ignored) {
            // se prueba el siguiente formato
        }
        try {
            return DATE.format(LocalDate.parse(text));
        } catch (DateTimeParseException ignored) {
            // se prueba el siguiente formato
        }
        if (NUMERIC.matcher(text).matches()) {
            String digits = text.replaceFirst("^\\+", "");
            int dot = digits.indexOf('.');
            if (dot >= 0) {
                digits = digits.substring(0, dot);
            }
            if (digits.length() == 9 || digits.length() == 10
                    || digits.length() == 12 || digits.length() == 13) {
                try {
                    Instant instant = digits.length() <= 10
                            ? Instant.ofEpochSecond(Long.parseLong(digits))
                            : Instant.ofEpochMilli(Long.parseLong(digits));
                    return DATE_TIME.format(instant.atZone(ZoneId.systemDefault()));
                } catch (RuntimeException ignored) {
                    // un número que no es una fecha se descarta
                }
            }
        }
        return "";
    }

    /** Ubicación real con sus coordenadas; nunca muestra la palabra muggle. */
    static String location(Character character) {
        String place = cleanPlace(character.nombreLugar);
        if (place.isEmpty() || isGenericPlace(place)) {
            return "";
        }
        if (character.tieneUbicacion()) {
            return place + " (" + String.format(Locale.ROOT, "%.4f, %.4f",
                    character.latitud, character.longitud) + ")";
        }
        return place;
    }

    /** Una línea por varita; si el modelo no trae la lista, usa la varita antigua. */
    static List<String> wands(Character character, I18n i18n) {
        List<String> lines = new ArrayList<>();
        List<String> raw = new ArrayList<>();
        if (character.varitas != null) {
            for (String line : character.varitas) {
                if (line != null && !line.isBlank()) {
                    raw.add(line.trim());
                }
            }
        }
        if (raw.isEmpty()) {
            String legacy = character.varitaTexto();
            if (legacy != null && !legacy.isBlank()) {
                raw.add(legacy.trim());
            }
        }
        for (String line : raw) {
            lines.addAll(wandLines(line, i18n));
        }
        return lines;
    }

    /** Etiqueta madera, núcleo y longitud en líneas de lista; el texto libre se deja tal cual. */
    private static List<String> wandLines(String line, I18n i18n) {
        List<String> result = new ArrayList<>();
        String[] split = line.split("\\s*[·•|]\\s*");
        List<String> parts = new ArrayList<>();
        for (String part : split) {
            if (part != null && !part.isBlank()) {
                parts.add(part.trim());
            }
        }
        if (parts.size() < 2 || parts.size() > 3) {
            if (parts.size() == 1 && LENGTH.matcher(parts.get(0)).matches()) {
                result.add(i18n.t("ficha.wandLength") + ": " + lengthValue(parts.get(0)));
            } else {
                result.add(line);
            }
            return result;
        }
        int lengthIndex = -1;
        for (int i = 0; i < parts.size(); i++) {
            if (LENGTH.matcher(parts.get(i)).matches()) {
                lengthIndex = i;
                break;
            }
        }
        int named = 0;
        for (int i = 0; i < parts.size(); i++) {
            if (i == lengthIndex) {
                result.add(i18n.t("ficha.wandLength") + ": " + lengthValue(parts.get(i)));
            } else if (named == 0) {
                result.add(i18n.t("ficha.wandWood") + ": " + parts.get(i));
                named++;
            } else {
                result.add(i18n.t("ficha.wandCore") + ": " + parts.get(i));
                named++;
            }
        }
        return result;
    }

    /** Obtiene el valor numérico de un fragmento de longitud. */
    private static String lengthValue(String part) {
        Matcher matcher = LENGTH.matcher(part);
        if (!matcher.matches()) {
            return part;
        }
        String number = matcher.group(1).replaceFirst("[.,]0+$", "");
        return number + " " + matcher.group(2);
    }

    /** Nombre de lugar limpio, o vacío si es genérico («muggle», «desconocido»…). */
    static String placeName(String value) {
        String place = cleanPlace(value);
        return place.isEmpty() || isGenericPlace(place) ? "" : place;
    }

    /** Limpia el texto de un lugar antes de mostrarlo. */
    private static String cleanPlace(String value) {
        String text = value == null ? "" : value.trim();
        while (!text.isEmpty() && ",;:-–—·".indexOf(text.charAt(0)) >= 0) {
            text = text.substring(1).trim();
        }
        return text;
    }

    /** Detecta lugares que no identifican una ubicación concreta. */
    private static boolean isGenericPlace(String place) {
        String normalized = normalize(place).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (normalized.isEmpty()) {
            return true;
        }
        if (normalized.matches(".*\\b(muggle|muggles|moldu|babbano|muggel)\\b.*")) {
            return true;
        }
        if (normalized.contains("маггл") || normalized.contains("麻瓜") || normalized.contains("マグル")) {
            return true;
        }
        return Set.of("unknown", "desconocido", "desconocida", "desconegut", "desconeguda",
                "ezezaguna", "inconnu", "inconnue", "unbekannt", "sconosciuto", "sconosciuta",
                "desconhecido", "desconhecida", "none", "n a", "na", "sin nombre",
                "sin nombre de lugar", "no place name").contains(normalized);
    }

    /** Identifica personajes sin fecha de muerte aplicable. */
    private static boolean isImmortal(Character character) {
        if (Boolean.TRUE.equals(character.inmortal)) {
            return true;
        }
        String raw = character.muerte;
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String text = normalize(raw);
        return text.contains("immortal") || text.contains("inmortal") || text.contains("immortel")
                || text.contains("unsterblich") || text.contains("immortale") || text.contains("imortal")
                || text.contains("hilezkor") || text.contains("бессмерт") || text.contains("不死")
                || text.contains("永生") || text.contains("不朽") || text.contains("长生");
    }

    /** Detecta valores de texto sin información útil. */
    private static boolean isUnknownText(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String text = normalize(raw).trim();
        return text.contains("unknown") || text.startsWith("desconoc") || text.startsWith("desconec")
                || text.startsWith("desconeg") || text.startsWith("ezezagun") || text.contains("inconnu")
                || text.contains("unbekannt") || text.contains("sconosciut") || text.startsWith("desconhec")
                || text.contains("неизвест") || text.equals("未知") || text.equals("不明")
                || text.equals("n a") || text.equals("na");
    }

    /** Interpreta las variantes de fecha admitidas. */
    private static Parsed parseDate(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (NUMERIC.matcher(text).matches()) {
            String numeric = numericDate(text);
            return numeric == null ? null : new Parsed(numeric, "");
        }
        Parsed first = parseLeadingDate(text);
        return first == null ? null : interval(first);
    }

    /**
     * Un intervalo ISO («1881-08-16/1881-08-31») se muestra como «16/08/1881 – 31/08/1881»: la
     * segunda fecha no se trata como si fuera el lugar.
     */
    private static Parsed interval(Parsed first) {
        String rest = first.rest().trim();
        if (!rest.startsWith("/")) {
            return first;
        }
        Parsed second = parseLeadingDate(rest.substring(1).trim());
        if (second == null) {
            return first;
        }
        return new Parsed(first.display() + " – " + second.display(), second.rest());
    }

    /** Lee una fecha escrita exclusivamente con números. */
    private static String numericDate(String raw) {
        String digits = raw.replaceFirst("^\\+", "");
        int dot = digits.indexOf('.');
        if (dot >= 0) {
            digits = digits.substring(0, dot);
        }
        if (!digits.matches("\\d+")) {
            return null;
        }
        if (digits.length() <= 4) {
            return digits;
        }
        if (digits.length() == 8) {
            return dateValue(Integer.parseInt(digits.substring(0, 4)),
                    Integer.parseInt(digits.substring(4, 6)),
                    Integer.parseInt(digits.substring(6, 8)));
        }
        if (digits.length() == 9 || digits.length() == 10
                || digits.length() == 12 || digits.length() == 13) {
            try {
                Instant instant = digits.length() <= 10
                        ? Instant.ofEpochSecond(Long.parseLong(digits))
                        : Instant.ofEpochMilli(Long.parseLong(digits));
                LocalDate date = instant.atZone(ZoneOffset.UTC).toLocalDate();
                if (date.getYear() < 1000 || date.getYear() > 3000) {
                    return null;
                }
                return DATE.format(date);
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    /** Extrae la fecha inicial de un texto con información adicional. */
    private static Parsed parseLeadingDate(String text) {
        Matcher matcher = ISO.matcher(text);
        if (matcher.lookingAt()) {
            String date = dateValue(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)));
            if (date != null) {
                return new Parsed(date, rest(text, matcher.end()));
            }
        }
        matcher = DMY.matcher(text);
        if (matcher.lookingAt()) {
            int first = Integer.parseInt(matcher.group(1));
            int second = Integer.parseInt(matcher.group(2));
            int day = first;
            int month = second;
            if (month > 12 && day <= 12) {
                day = second;
                month = first;
            }
            String date = dateValue(Integer.parseInt(matcher.group(3)), month, day);
            if (date != null) {
                return new Parsed(date, rest(text, matcher.end()));
            }
        }
        matcher = DAY_MONTH_YEAR.matcher(text);
        if (matcher.lookingAt()) {
            Integer month = monthNumber(matcher.group(2));
            if (month != null) {
                String date = dateValue(Integer.parseInt(matcher.group(3)), month,
                        Integer.parseInt(matcher.group(1)));
                if (date != null) {
                    return new Parsed(date, rest(text, matcher.end()));
                }
            }
        }
        matcher = MONTH_DAY_YEAR.matcher(text);
        if (matcher.lookingAt()) {
            Integer month = monthNumber(matcher.group(1));
            if (month != null) {
                String date = dateValue(Integer.parseInt(matcher.group(3)), month,
                        Integer.parseInt(matcher.group(2)));
                if (date != null) {
                    return new Parsed(date, rest(text, matcher.end()));
                }
            }
        }
        matcher = COMPACT.matcher(text);
        if (matcher.lookingAt()) {
            String date = dateValue(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)));
            if (date != null) {
                return new Parsed(date, rest(text, matcher.end()));
            }
        }
        matcher = MONTH_YEAR_PATTERN.matcher(text);
        if (matcher.lookingAt()) {
            Integer month = monthNumber(matcher.group(1));
            if (month != null) {
                return new Parsed(String.format(Locale.ROOT, "%02d/%s", month, matcher.group(2)),
                        rest(text, matcher.end()));
            }
        }
        matcher = YEAR.matcher(text);
        if (matcher.lookingAt()) {
            return new Parsed(matcher.group(1), rest(text, matcher.end()));
        }
        return null;
    }

    /** Construye una fecha cuando sus componentes son válidos. */
    private static String dateValue(int year, int month, int day) {
        try {
            return DATE.format(LocalDate.of(year, month, day));
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    /** Devuelve el texto que acompaña a la fecha. */
    private static String rest(String text, int start) {
        String rest = text.substring(start).trim();
        while (!rest.isEmpty() && ",;:-–—·".indexOf(rest.charAt(0)) >= 0) {
            rest = rest.substring(1).trim();
        }
        return rest;
    }

    /** Resuelve el número de mes a partir de su nombre. */
    private static Integer monthNumber(String token) {
        if (token == null) {
            return null;
        }
        return MONTHS.get(normalize(token).replace(".", "").trim());
    }

    /** Normaliza el texto para compararlo sin distinguir acentos. */
    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
    }

    /** Prepara la tabla de nombres de los meses. */
    private static Map<String, Integer> months() {
        Map<String, Integer> map = new HashMap<>();
        addMonths(map, 1, "january", "jan", "enero", "ene");
        addMonths(map, 2, "february", "feb", "febrero", "feb");
        addMonths(map, 3, "march", "mar", "marzo", "mar");
        addMonths(map, 4, "april", "apr", "abril", "abr");
        addMonths(map, 5, "may", "mayo");
        addMonths(map, 6, "june", "jun", "junio", "jun");
        addMonths(map, 7, "july", "jul", "julio", "jul");
        addMonths(map, 8, "august", "aug", "agosto", "ago");
        addMonths(map, 9, "september", "sep", "sept", "septiembre", "setiembre");
        addMonths(map, 10, "october", "oct", "octubre", "oct");
        addMonths(map, 11, "november", "nov", "noviembre", "nov");
        addMonths(map, 12, "december", "dec", "diciembre", "dic");
        return map;
    }

    /** Asocia las variantes del nombre con el número del mes. */
    private static void addMonths(Map<String, Integer> map, int month, String... names) {
        for (String name : names) {
            map.put(name, month);
        }
    }

    /** Resultado de separar una fecha de su texto complementario. */
    private record Parsed(String display, String rest) {
    }
}
