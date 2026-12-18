package com.dm2.anuario.desktop.log;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sanitizador obligatorio para que nunca salgan tokens, contraseñas ni cabeceras de autorización
 * en los ficheros de log, y para redondear coordenadas a dos decimales (§8.1).
 */
public final class FiltroSecretos {

    /** Sustituto fijo de cualquier secreto detectado en los registros. */
    public static final String REDACTED = "[REDACTED]";

    private static final Pattern AUTH_HEADER = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[A-Za-z][\\w-]*\\s+(?:\\[REDACTED\\]|[^\\s\"',;}\\]]+)|\\[REDACTED\\]|[^\\s,;}\\]]+)");

    private static final Pattern BEARER_VALUE = Pattern.compile("(?i)\\bBearer\\s+(?:\\[REDACTED\\]|[^\\s\"',;}\\]]*)");

    private static final Pattern BEARER_WORD = Pattern.compile("(?i)\\bBearer\\b\\s*");

    private static final Pattern QUERY_SECRET = Pattern.compile(
            "(?i)([?&](?:token|password|passwd|pwd|contrasena|contraseña|secret|authorization|auth|bearer|api_key|apikey|key)=)[^&\\s\"']+");

    private static final Pattern JSON_SECRET = Pattern.compile(
            "(?i)(\"(?:password|passwd|pwd|contrasena|contraseña|token|access_token|refresh_token|secret|authorization|api_key|apikey|postgres_password|basex_password)\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*\"");

    private static final Pattern KEY_VALUE_SECRET = Pattern.compile(
            "(?i)\\b(password|passwd|pwd|contrasena|contraseña|token|access_token|refresh_token|secret|authorization|api_key|apikey|postgres_password|basex_password)(\\s*[:=]\\s*)(?!\\[REDACTED\\])(?:\"(?:[^\"\\\\]|\\\\.)*\"|'[^']*'|[^\\s&,;}\\]]+)");

    private static final Pattern COORD_PAIR = Pattern.compile(
            "(?i)\\b(coord(?:enadas?)?\\s*[:=]\\s*)(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)");

    private static final Pattern COORD_SINGLE = Pattern.compile(
            "(?i)\\b(lat(?:itud)?|lon(?:gitud)?|lng)(\\s*[:=]\\s*)(-?\\d+(?:\\.\\d+)?)");

    private static final Set<String> SENSITIVE_QUERY_KEYS = Set.of(
            "token", "access_token", "refresh_token", "password", "passwd", "pwd",
            "contrasena", "contraseña", "secret", "authorization", "auth", "bearer",
            "api_key", "apikey", "key", "usuario", "user", "email", "credencial", "session"
    );

    /** Utilidad estática: no se instancia. */
    private FiltroSecretos() {
    }

    /**
     * Enmascara tokens conocidos, cabeceras {@code Authorization}/{@code Bearer}, contraseñas y
     * claves sensibles, y redondea a dos decimales las coordenadas etiquetadas.
     */
    public static String limpiar(String texto, Collection<String> tokens) {
        if (texto == null || texto.isEmpty()) {
            return texto;
        }
        String resultado = texto;
        if (tokens != null && !tokens.isEmpty()) {
            List<String> ordenados = new ArrayList<>();
            for (String token : tokens) {
                if (token != null && token.length() >= 3) {
                    ordenados.add(token);
                }
            }
            ordenados.sort(Comparator.comparingInt(String::length).reversed());
            for (String token : ordenados) {
                resultado = resultado.replace(token, REDACTED);
            }
        }
        resultado = AUTH_HEADER.matcher(resultado).replaceAll("$1" + REDACTED);
        resultado = BEARER_VALUE.matcher(resultado).replaceAll(REDACTED);
        resultado = BEARER_WORD.matcher(resultado).replaceAll(REDACTED);
        resultado = QUERY_SECRET.matcher(resultado).replaceAll("$1" + REDACTED);
        resultado = JSON_SECRET.matcher(resultado).replaceAll("$1\"" + REDACTED + "\"");
        resultado = KEY_VALUE_SECRET.matcher(resultado).replaceAll("$1$2" + REDACTED);
        resultado = redondearPares(resultado);
        resultado = redondearSimples(resultado);
        return resultado;
    }

    /**
     * Devuelve la ruta de una petición omitiendo la query completa cuando contiene parámetros
     * sensibles o coincide con el token actual.
     */
    public static String sanitizarRuta(URI uri, String tokenActual) {
        if (uri == null) {
            return "";
        }
        String path = uri.getRawPath();
        if (path == null || path.isBlank()) {
            path = "/";
        }
        String rawQuery = uri.getRawQuery();
        if (rawQuery == null || rawQuery.isBlank()) {
            return path;
        }
        for (String par : rawQuery.split("&")) {
            int eq = par.indexOf('=');
            String key = decodificar(eq >= 0 ? par.substring(0, eq) : par).toLowerCase(Locale.ROOT).trim();
            String val = eq >= 0 ? decodificar(par.substring(eq + 1)) : "";
            if (SENSITIVE_QUERY_KEYS.contains(key)) {
                return path;
            }
            if (tokenActual != null && tokenActual.length() >= 3 && val.contains(tokenActual)) {
                return path;
            }
        }
        return path + "?" + rawQuery;
    }

    /** Extrae solo el host de la URL base configurada, sin esquema, ruta ni credenciales. */
    public static String soloHost(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        String trimmed = baseUrl.trim();
        String conEsquema = trimmed.contains("://") ? trimmed : "http://" + trimmed;
        try {
            URI uri = URI.create(conEsquema);
            if (uri.getHost() != null && !uri.getHost().isBlank()) {
                return uri.getHost();
            }
        } catch (IllegalArgumentException ignored) {
            // Cae al recorte manual si la URL escrita en Ajustes aún está incompleta.
        }
        String sinEsquema = trimmed.contains("://") ? trimmed.substring(trimmed.indexOf("://") + 3) : trimmed;
        int arroba = sinEsquema.indexOf('@');
        if (arroba >= 0) {
            sinEsquema = sinEsquema.substring(arroba + 1);
        }
        int corte = sinEsquema.indexOf('/');
        if (corte >= 0) {
            sinEsquema = sinEsquema.substring(0, corte);
        }
        int puerto = sinEsquema.indexOf(':');
        return puerto >= 0 ? sinEsquema.substring(0, puerto) : sinEsquema;
    }

    /** Formatea una coordenada numérica con dos decimales usando punto decimal. */
    public static String formatearCoordenada(double valor) {
        return String.format(Locale.ROOT, "%.2f", valor);
    }

    /** Reduce la precisión de coordenadas escritas como pares. */
    private static String redondearPares(String texto) {
        Matcher matcher = COORD_PAIR.matcher(texto);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String replacement = matcher.group(1)
                    + redondearNumero(matcher.group(2))
                    + ","
                    + redondearNumero(matcher.group(3));
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** Reduce la precisión de coordenadas declaradas por separado. */
    private static String redondearSimples(String texto) {
        Matcher matcher = COORD_SINGLE.matcher(texto);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String replacement = matcher.group(1) + matcher.group(2) + redondearNumero(matcher.group(3));
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** Redondea una coordenada y conserva un valor ilegible. */
    private static String redondearNumero(String numero) {
        try {
            return formatearCoordenada(Double.parseDouble(numero));
        } catch (NumberFormatException ignored) {
            return numero;
        }
    }

    /** Decodifica un valor escapado y conserva el original si no es válido. */
    private static String decodificar(String valor) {
        try {
            return URLDecoder.decode(valor, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return valor;
        }
    }
}
