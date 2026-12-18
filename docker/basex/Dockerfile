# BaseX 11.9 para el anuario (contrato §3.3 y §4.4, issue #12).
# La imagen `basex/basexhttp` ya no existe en Docker Hub, así que se instala el
# ZIP oficial de BaseX 11.9 sobre una JRE 21. El arranque fija usuario y
# contraseña desde el entorno: no se versiona ningún secreto ni se usa la
# contraseña por defecto `admin/admin`.
FROM eclipse-temurin:21-jre

ARG BASEX_VERSION=11.9
ARG BASEX_ZIP=BaseX119.zip

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates unzip \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL "https://files.basex.org/releases/${BASEX_VERSION}/${BASEX_ZIP}" -o /tmp/basex.zip \
    && mkdir -p /srv/basex \
    && unzip -q /tmp/basex.zip -d /tmp/basex \
    && cp -a /tmp/basex/basex/. /srv/basex/ \
    && rm -rf /tmp/basex /tmp/basex.zip \
    && chmod +x /srv/basex/bin/basex /srv/basex/bin/basexhttp \
    && mkdir -p /srv/basex/data \
    && ln -s /srv/basex/bin/basex /usr/local/bin/basex \
    && ln -s /srv/basex/bin/basexhttp /usr/local/bin/basexhttp

ENV BASEX_HOME=/srv/basex \
    BASEX_JVM="-Dorg.basex.DBPATH=/srv/basex/data -Dorg.basex.WEBPATH=/srv/basex/webapp -Dorg.basex.HTTPPORT=8984" \
    PATH="/srv/basex/bin:$PATH"

VOLUME ["/srv/basex/data"]
EXPOSE 8984

COPY --chmod=0755 arranque.sh /usr/local/bin/arranque-anuario.sh

ENTRYPOINT ["/usr/local/bin/arranque-anuario.sh"]
