"""Limpieza de fechas y lugares de PotterDB al formato uniforme."""

from app.core.fechas import formatear_fecha


def test_fecha_exacta_a_iso() -> None:
    assert formatear_fecha("31 July 1980") == "1980-07-31"


def test_fecha_exacta_con_lugar_y_edad() -> None:
    assert (
        formatear_fecha("27 July 1997 (aged at least 38), South England, Great Britain")
        == "1997-07-27 · South England, Great Britain (al menos 38 años)"
    )


def test_rango_completo_a_iso() -> None:
    assert (
        formatear_fecha(
            "Between 1 September 1883 and 31 August 1884, Mould-on-the-Wold, England, "
            "Great Britain (presumably)"
        )
        == "1883-09-01/1884-08-31 · Mould-on-the-Wold, England, Great Britain"
    )


def test_rango_de_meses_a_iso() -> None:
    assert (
        formatear_fecha("Between September 1942 and June 1943, Hogwarts Castle")
        == "1942-09/1943-06 · Hogwarts Castle"
    )


def test_rango_de_dias_del_mismo_mes() -> None:
    assert formatear_fecha("Between 16 and 31 August 1881") == "1881-08-16/1881-08-31"


def test_fechas_vagas_en_espanol() -> None:
    assert formatear_fecha("Before 1980") == "antes de 1980"
    assert formatear_fecha("1980 or earlier") == "antes de 1980"
    assert formatear_fecha("Pre-1980") == "antes de 1980"
    assert formatear_fecha("15th century") == "siglo XV"
    assert formatear_fecha("Middle Ages") == "Edad Media"
    assert formatear_fecha("1980s") == "años 1980"


def test_solo_anio_y_anio_aproximado() -> None:
    assert formatear_fecha("1391, England") == "1391 · England"
    assert formatear_fecha("1501 or 1507, Norfolk, England") == "1501 o 1507 · Norfolk, England"


def test_estacion_con_edad_y_lugar() -> None:
    assert (
        formatear_fecha("Late Summer 1899 (aged 14), Godric's Hollow, West Country, England")
        == "finales de verano de 1899 · Godric's Hollow, West Country, England (14 años)"
    )


def test_vacio_o_desconocido_es_none() -> None:
    assert formatear_fecha(None) is None
    assert formatear_fecha("") is None
    assert formatear_fecha("null") is None
