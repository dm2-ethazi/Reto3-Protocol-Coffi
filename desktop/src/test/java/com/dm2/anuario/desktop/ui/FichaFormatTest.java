package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de formateo de fechas, lugares, muertes y varitas en {@link FichaFormat}. */
final class FichaFormatTest {

    private final I18n i18n = new I18n("es");

    @Test
    void formatsBirthDatesAndPlacesAndFiltersGenericOnes() {
        Character c = new Character();
        c.nacimiento = "1980-07-31";
        c.lugarNacimiento = "Godric's Hollow";
        assertEquals("31/07/1980, Godric's Hollow", FichaFormat.birth(c));

        c.nacimiento = "31/07/1980";
        c.lugarNacimiento = "Unknown";
        assertEquals("31/07/1980", FichaFormat.birth(c));

        c.nacimiento = "July 31, 1980, Londres";
        c.lugarNacimiento = null;
        assertEquals("31/07/1980, Londres", FichaFormat.birth(c));

        c.nacimiento = "31 de julio de 1980";
        assertEquals("31/07/1980", FichaFormat.birth(c));

        c.nacimiento = "19800731";
        assertEquals("31/07/1980", FichaFormat.birth(c));

        c.nacimiento = "septiembre 1980";
        assertEquals("09/1980", FichaFormat.birth(c));

        c.nacimiento = "1980";
        assertEquals("1980", FichaFormat.birth(c));

        c.nacimiento = "0";
        c.lugarNacimiento = " , Hogwarts ";
        assertEquals("0, Hogwarts", FichaFormat.birth(c));

        c.nacimiento = "desconocido";
        c.lugarNacimiento = "Muggle world";
        assertEquals("", FichaFormat.birth(c));

        c.nacimiento = "primavera";
        c.lugarNacimiento = null;
        assertEquals("primavera", FichaFormat.birth(c));
    }

    @Test
    void formatsDeathImmortalAndUnknown() {
        Character c = new Character();
        c.inmortal = true;
        assertEquals(i18n.t("ficha.immortal"), FichaFormat.death(c, i18n));

        c.inmortal = false;
        c.muerte = "Inmortal desde 1327";
        assertEquals(i18n.t("ficha.immortal"), FichaFormat.death(c, i18n));

        c.muerte = "unknown";
        assertEquals(i18n.t("ficha.deathUnknown"), FichaFormat.death(c, i18n));

        c.muerte = "02/05/1998 - Gran Comedor";
        assertEquals("02/05/1998, Gran Comedor", FichaFormat.death(c, i18n));

        c.muerte = "Batalla final";
        assertEquals("Batalla final", FichaFormat.death(c, i18n));
    }

    @Test
    void formatsUpdatedTimestampsAcrossSupportedForms() {
        assertEquals("", FichaFormat.updated(null));
        assertEquals("", FichaFormat.updated("   "));

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm");
        String expected = fmt.format(Instant.parse("2026-03-20T10:15:00Z").atZone(ZoneId.systemDefault()));
        assertEquals(expected, FichaFormat.updated("2026-03-20T10:15:00Z"));
        assertEquals(expected, FichaFormat.updated("2026-03-20T10:15:00+00:00"));

        assertEquals("20/03/2026, 10:15", FichaFormat.updated("2026-03-20T10:15:00"));
        assertEquals("20/03/2026", FichaFormat.updated("2026-03-20"));

        String epochSec = String.valueOf(Instant.parse("2026-03-20T10:15:00Z").getEpochSecond());
        assertEquals(expected, FichaFormat.updated(epochSec));
        assertEquals(expected, FichaFormat.updated(epochSec + "000"));
        assertEquals("", FichaFormat.updated("no-es-fecha"));
    }

    @Test
    void formatsLocationAndWands() {
        Character c = new Character();
        c.nombreLugar = "Estación King's Cross";
        c.latitud = 51.5320;
        c.longitud = -0.1233;
        assertEquals("Estación King's Cross (51.5320, -0.1233)", FichaFormat.location(c));

        c.latitud = null;
        assertEquals("Estación King's Cross", FichaFormat.location(c));

        c.nombreLugar = "Sin nombre de lugar";
        assertEquals("", FichaFormat.location(c));

        c.varitas = List.of("Acebo · Fénix · 28,0 cm", "12 cm", "Varita antigua");
        List<String> wands = FichaFormat.wands(c, i18n);
        assertEquals(List.of(
                i18n.t("ficha.wandWood") + ": Acebo",
                i18n.t("ficha.wandCore") + ": Fénix",
                i18n.t("ficha.wandLength") + ": 28 cm",
                i18n.t("ficha.wandLength") + ": 12 cm",
                "Varita antigua"), wands);

        Character legacy = new Character();
        legacy.varitaMadera = "Tejo";
        legacy.varitaNucleo = "Fénix";
        legacy.varitaCm = 34.3;
        List<String> legacyWands = FichaFormat.wands(legacy, i18n);
        assertEquals(3, legacyWands.size());
    }

    /** Un intervalo ISO del XML se muestra entero y no se confunde con el lugar. */
    @Test
    void intervaloDeFechasNoSeTomaComoLugar() {
        Character c = new Character();
        c.nacimiento = "1881-08-16/1881-08-31";
        assertEquals("16/08/1881 – 31/08/1881", FichaFormat.birth(c));
        c.nacimiento = "1881-08-16/1881-08-31 · Mould-on-the-Wold";
        assertEquals("16/08/1881 – 31/08/1881, Mould-on-the-Wold", FichaFormat.birth(c));
    }
}
