# Análisis del proceso de desarrollo

Cómo repartimos e integramos el trabajo, y qué cambiaríamos. Las cifras son del 18/12/2026 sobre `develop` (`8a3fb82`),
antes de las PR de cierre (#42 en adelante).

Se pueden comprobar en [Issues](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/issues?q=is%3Aissue),
[Pull requests](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/pulls?q=is%3Apr),
[Contributors](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/graphs/contributors),
[Network](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/network) y
[Actions](https://github.com/dm2-ethazi/Reto3-Protocol-Coffi/actions).

## Conclusión

La división por apartados funcionó: cada persona avanzó en su parte con pocos bloqueos. Fallamos en la integración:
PR demasiado grandes, ninguna revisión escrita y la mitad de los commits en la última semana.

## Reparto previsto y real

Había 18 tareas iniciales, seis por persona. Commits sin fusiones que tocan cada carpeta:

| Área | Responsable previsto | Jairo | Carlos | Iván |
|---|---|---|---|---|
| `backend/` | Compartido | 15 | 10 | 19 |
| `sql/` | Jairo | 15 | 0 | 0 |
| `desktop/` | Carlos | 34 | 21 | 0 |
| `android/` | Jairo | 16 | 0 | 0 |
| `unity/` | Iván | 1 | 0 | 40 |
| `docs/` | Iván | 18 | 3 | 0 |

- **SQL, Android y Unity** siguieron el plan. El coste es que cada una la conoce sobre todo una persona.
- **El backend** fue realmente compartido: API, PostgreSQL y BaseX pasaron por los tres.
- **El escritorio** lo empezó Carlos y lo terminó Jairo. **La documentación** también cambió de manos.

El número de commits no mide el esfuerzo: un commit puede ser un ajuste de texto o un módulo entero.

## Ritmo

| Semana | Commits | Qué pasó |
|---|---|---|
| 24–30 nov. | 36 | Estructura, CI, API base y esquema SQL |
| 1–7 dic. | 40 | BaseX, importador, ANR1, consultas y primeros clientes |
| 8–14 dic. | 8 | Parón |
| 15–18 dic. | 82 | Escritorio, Android, cuentas y correcciones |

El 49 % del trabajo entró en los últimos días. Los clientes llegaron tarde a la integración y los fallos de uso (giro
del móvil, vídeo en grande, vuelta a la ficha) aparecieron al final.

## Integración

De las 14 PR fusionadas:

- **5 las fusionó otra persona** (#19, #23, #24, #25 y #29). Las otras 9, quien las abrió.
- **Ninguna tiene una revisión registrada** en GitHub. Si hubo revisión de palabra, no queda prueba.
- **El tamaño es muy desigual:** de 4 líneas (#22) a más de 12 800 (#25). Una PR así no se puede revisar bien.
- **El tiempo hasta fusionar** fue de 25 segundos a 19 minutos. Es poco para leer miles de líneas.

Las ramas `main` y `develop` estaban protegidas solo por los hooks locales, que se pueden saltar. La #32 quedó abierta
aunque su contenido ya había entrado por otro camino.

## Integración continua

| Workflow | Correctas | Fallidas | Canceladas |
|---|---|---|---|
| `CI` | 70 | 14 | 4 |
| `Desktop CI` | 22 | 2 | 0 |

De los 14 fallos de `CI`, 12 ocurrieron al subir una rama y 2 dentro de una PR.

## Hitos

| Fecha | Hito |
|---|---|
| 24 nov. | Repositorio, CI y hooks |
| 26 nov. | API base y esquema objeto-relacional (#19 a #21) |
| 1 dic. | BaseX, importador y ANR1 (#24, #25) |
| 2 dic. | Q1–Q6 y comprobación de coherencia (#29) |
| 18 dic. | Escritorio y Android terminados, administrador protegido (#33 a #35) |

## Lo que no cumplimos de nuestras normas

- **106 de 166 commits no citan su tarea.** El hook `commit-msg` lo comprueba, pero hay que activarlo en cada clon.
- **El historial se reescribió una vez** para limpiar mensajes. Obligó a todo el equipo a volver a sincronizar.
- **Se versionaron archivos generados** (`.pyc`, cobertura y un log) y un token de lectura de Unity. Se han retirado, y
  el token se sustituye en el servidor porque sigue en el historial.

## Tres mejoras

1. **PR de menos de 400 líneas**, una por tarea, para que se puedan leer enteras.
2. **Una aprobación obligatoria de otra persona**, exigida por GitHub y en menos de 24 horas.
3. **Integrar cada semana el recorrido completo**, del importador a un cliente, aunque la pantalla esté a medias.
