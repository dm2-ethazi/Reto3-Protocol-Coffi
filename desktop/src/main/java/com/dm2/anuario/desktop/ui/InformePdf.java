package com.dm2.anuario.desktop.ui;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import net.sf.jasperreports.engine.export.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Informe del anuario en PDF con JasperReports.
 *
 * <p>La plantilla vive en {@code /reports/informe.jrxml} y se compila una sola vez; cada descarga la
 * rellena con las filas de la búsqueda activa. Si la plantilla no se puede compilar o rellenar, el
 * error llega a la pantalla como cualquier otro fallo.</p>
 */
final class InformePdf {

    /**
     * Una fila del informe, ya con los textos del idioma activo. Es una clase con métodos
     * {@code get…} porque la plantilla lee las propiedades por reflexión.
     */
    public static final class Fila {

        private final String nombre;
        private final String casa;
        private final String rol;
        private final String especie;
        private final String actualizado;

        public Fila(String nombre, String casa, String rol, String especie, String actualizado) {
            this.nombre = nombre;
            this.casa = casa;
            this.rol = rol;
            this.especie = especie;
            this.actualizado = actualizado;
        }

        /** Nombre que se muestra en la tabla. */
        public String getNombre() {
            return nombre;
        }

        /** Casa traducida, o su aviso de «sin casa». */
        public String getCasa() {
            return casa;
        }

        /** Rol traducido, o «sin rol». */
        public String getRol() {
            return rol;
        }

        /** Especie tal como llega del origen. */
        public String getEspecie() {
            return especie;
        }

        /** Fecha corta de la última actualización. */
        public String getActualizado() {
            return actualizado;
        }
    }

    /** Plantilla compilada: compilarla cuesta y no cambia entre descargas. */
    private static JasperReport template;

    /** Utilidad estática: no se instancia. */
    private InformePdf() {
    }

    /** Construye el PDF con los textos y las filas recibidos; devuelve los bytes del archivo. */
    static byte[] build(List<Fila> rows, Map<String, String> texts) {
        try {
            JasperPrint print = JasperFillManager.fillReport(template(), parameters(texts),
                    new JRBeanCollectionDataSource(rows));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(new SimpleExporterInput(print));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(output));
            exporter.exportReport();
            return output.toByteArray();
        } catch (JRException exception) {
            throw new IllegalStateException("No se puede generar el informe", exception);
        }
    }

    /** Parámetros de la plantilla, todos en el idioma activo. */
    private static Map<String, Object> parameters(Map<String, String> texts) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("TITULO", texts.getOrDefault("title", ""));
        parameters.put("SUBTITULO", texts.getOrDefault("subtitle", ""));
        parameters.put("FILTROS", texts.getOrDefault("filters", ""));
        parameters.put("TOTAL", texts.getOrDefault("total", ""));
        parameters.put("PIE", texts.getOrDefault("footer", ""));
        parameters.put("COL_NOMBRE", texts.getOrDefault("colNombre", ""));
        parameters.put("COL_CASA", texts.getOrDefault("colCasa", ""));
        parameters.put("COL_ROL", texts.getOrDefault("colRol", ""));
        parameters.put("COL_ESPECIE", texts.getOrDefault("colEspecie", ""));
        parameters.put("COL_ACTUALIZADO", texts.getOrDefault("colActualizado", ""));
        return parameters;
    }

    /** Plantilla compilada, compilándola la primera vez. */
    private static synchronized JasperReport template() throws JRException {
        if (template == null) {
            InputStream source = InformePdf.class.getResourceAsStream("/reports/informe.jrxml");
            if (source == null) {
                throw new JRException("No se encuentra la plantilla del informe");
            }
            template = JasperCompileManager.compileReport(source);
        }
        return template;
    }
}
