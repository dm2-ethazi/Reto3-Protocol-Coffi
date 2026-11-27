# BaseX 11 para el anuario (contrato §3.3 y §4.4, issue #12).
# Imagen oficial y un arranque que fija la contraseña desde el entorno, para no
# depender de la contraseña por defecto de la imagen ni versionar ningún secreto.
FROM basex/basexhttp:11.9

COPY --chmod=0755 arranque.sh /usr/local/bin/arranque-anuario.sh

ENTRYPOINT ["/usr/local/bin/arranque-anuario.sh"]
