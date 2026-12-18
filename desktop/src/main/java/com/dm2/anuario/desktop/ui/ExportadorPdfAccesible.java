package com.dm2.anuario.desktop.ui;

import com.lowagie.text.pdf.PdfName;
import com.lowagie.text.pdf.PdfObject;
import com.lowagie.text.pdf.PdfString;
import net.sf.jasperreports.engine.export.JRPdfExporter;
import net.sf.jasperreports.export.pdf.PdfProducer;
import net.sf.jasperreports.export.pdf.PdfStructure;
import net.sf.jasperreports.export.pdf.PdfStructureEntry;
import net.sf.jasperreports.export.pdf.classic.ClassicPdfProducer;
import net.sf.jasperreports.export.pdf.classic.ClassicPdfStructure;
import net.sf.jasperreports.export.pdf.classic.ClassicStructureEntry;

/** Exporta las etiquetas del PDF en Unicode, incluidos los textos alternativos de las imágenes. */
final class ExportadorPdfAccesible extends JRPdfExporter {

    /** Conserva el productor clásico de Jasper y cambia la codificación de sus etiquetas. */
    @Override
    protected PdfProducer createPdfProducer() {
        return new ClassicPdfProducer(createPdfProducerContext()) {
            private final PdfStructure structure = new UnicodeStructure(this);

            /** Devuelve la estructura que escribe el texto alternativo en Unicode. */
            @Override
            public PdfStructure getPdfStructure() {
                return structure;
            }
        };
    }

    /** Estructura clásica con atributos de texto que admiten todos los idiomas. */
    private static final class UnicodeStructure extends ClassicPdfStructure {

        /** Vincula la estructura a la misma instancia del productor que escribe el documento. */
        private UnicodeStructure(ClassicPdfProducer producer) {
            super(producer);
        }

        /** Mantiene el elemento de Jasper y cambia únicamente la escritura de sus atributos. */
        @Override
        protected ClassicStructureEntry createElement(PdfStructureEntry parent, String role) {
            var entry = super.createElement(parent, role);
            return new ClassicStructureEntry(this, entry.getElement()) {
                /** Guarda la cadena con UTF-16BE y marca de orden de bytes conforme al PDF. */
                @Override
                public void putString(String key, String value) {
                    getElement().put(new PdfName(key), new PdfString(value, PdfObject.TEXT_UNICODE));
                }
            };
        }
    }
}
